package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.agent.tool.AskUserTool;
import com.agentsquad.squad.converter.AgentConfigConverter;
import com.agentsquad.squad.converter.McpServerConfigConverter;
import com.agentsquad.squad.converter.ModelConfigConverter;
import com.agentsquad.squad.converter.ToolConfigConverter;
import com.agentsquad.squad.enums.*;
import com.agentsquad.squad.mapper.AgentBindingMapper;
import com.agentsquad.squad.mapper.AgentMapper;
import com.agentsquad.squad.mapper.AgentReleaseMapper;
import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.model.dto.AgentDelegationDTO;
import com.agentsquad.squad.model.dto.AgentPublishDTO;
import com.agentsquad.squad.model.dto.AgentSaveDTO;
import com.agentsquad.squad.model.dto.AgentReleaseBindingsDTO;
import com.agentsquad.squad.model.dto.AgentReleaseDraftDTO;
import com.agentsquad.squad.model.dto.AgentReleaseSubagentDTO;
import com.agentsquad.squad.model.po.AgentBindingPO;
import com.agentsquad.squad.model.po.AgentPO;
import com.agentsquad.squad.model.po.AgentReleasePO;
import com.agentsquad.squad.model.po.McpServerPO;
import com.agentsquad.squad.model.po.SkillPO;
import com.agentsquad.squad.model.po.ToolPO;
import com.agentsquad.squad.model.vo.*;
import com.agentsquad.squad.utils.*;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Agent 配置与 Master 发布定格管理
 * <p>
 * 单表维护 Master/Sub 配置与统一绑定关系；仅 Master 发布时冻结一份完整不可变的 JSONB 快照至 {@code sq_cfg_agent_release}。
 */
@Slf4j
@Service
public class AgentConfigService {
    private static final String CONFLICT = "Agent 已被其他操作修改，请刷新后重试";

    private static final int MAX_CODE_RETRIES = 5;

    @Resource
    private AgentMapper agents;

    @Resource
    private AgentBindingMapper bindings;

    @Resource
    private AgentReleaseMapper releases;

    @Resource
    private AgentConfigConverter converter;

    @Resource
    private ToolConfigConverter toolConverter;

    @Resource
    private McpServerConfigConverter mcpConverter;

    @Resource
    private ToolConfigService toolConfig;

    @Resource
    private McpServerConfigService mcpServers;

    @Resource
    private ModelConfigService modelConfigService;

    @Resource
    private KnowledgeService knowledgeService;

    @Resource
    private SkillService skillService;

    @Resource
    private TenantCapabilityGuard tenantCapabilityGuard;

    /**
     * 查询 Agent 列表
     */
    public List<AgentConfigVO> list(Long tenantId) {
        return agents.selectSummaries(null, TenantContextUtils.resolveQueryTenantId(tenantId)).stream()
                .map(converter::toView).toList();
    }

    /**
     * 查询 Agent 详情
     */
    public AgentDetailVO detail(long agentId) {
        AgentPO entity = requireAgent(agentId);
        AgentConfigVO summary = summary(agentId);
        AgentDetailVO detail = new AgentDetailVO();
        detail.setAgent(summary);
        detail.setLatestVersion(toCurrentConfigView(entity));
        detail.setVersions(List.of());
        if (entity.getAgentType() == AgentType.MASTER) {
            detail.setReleases(releases.selectSummaries(agentId).stream().map(converter::toView).toList());
        } else {
            detail.setUsages(agents.selectUsages(agentId).stream().map(converter::toView).toList());
        }
        return detail;
    }

    /**
     * 查询发布工作区（子 Agent 绑定按 Master 独立隔离读取）
     */
    public AgentReleaseWorkspaceVO releaseWorkspace(long agentId) {
        AgentPO master = requireAgent(agentId);
        requireMaster(master);
        AgentReleaseWorkspaceVO view = new AgentReleaseWorkspaceVO();
        view.setMaster(detail(agentId));
        List<AgentDetailVO> children = new ArrayList<>();
        for (AgentDelegationBO row : bindings.selectDelegations(agentId)) {
            AgentPO subEntity = requireAgent(row.getSubagentId());
            AgentDetailVO subDetail = new AgentDetailVO();
            subDetail.setAgent(summary(row.getSubagentId()));
            subDetail.setLatestVersion(toCurrentConfigView(subEntity, agentId));
            subDetail.setVersions(List.of());
            subDetail.setUsages(agents.selectUsages(row.getSubagentId()).stream().map(converter::toView).toList());
            children.add(subDetail);
        }
        view.setSubagents(children);
        return view;
    }

    /**
     * 保存发布关系（Master 隔离编排）
     * <p>
     * 仅校验与推进 Master 修订号；各子 Agent 的工具/技能/知识库绑定归属当前 Master 编排上下文，不篡改全局子 Agent 本身。
     */
    @Transactional
    public AgentReleaseWorkspaceVO saveReleaseDraft(long agentId, AgentReleaseDraftDTO request) {
        AgentPO master = requireAgent(agentId);
        requireMaster(master);
        TenantContextUtils.assertWritable(master.getTenantId());
        if (!Objects.equals(master.getRevision(), request.getMasterRevision())) {
            throw new BusinessException(ApiCode.CONFLICT, CONFLICT);
        }
        Map<Long, AgentDraftBindingsBO> drafts = new LinkedHashMap<>();
        Set<Long> seenSubagents = new HashSet<>();
        List<AgentDelegationDTO> delegations = new ArrayList<>();
        for (AgentReleaseSubagentDTO row : request.getSubagents()) {
            long childId = ConfigRules.parseId(row.getSubagentId(), "子Agent ID");
            if (!row.getSubagentId().equals(row.getDelegation().getSubagentId()) || !seenSubagents.add(childId)) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "子Agent重复或委派对象不一致");
            }
            AgentPO child = requireAgent(childId);
            if (child.getAgentType() != AgentType.SUB_AGENT
                    || !TenantContextUtils.canBindResource(master.getTenantId(), child.getTenantId())) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "子Agent类型或租户不匹配");
            }
            // 子 Agent 能力绑定归属 Master 租户上下文，允许企业 Master 在工作台给全局子 Agent 配本企业工具/知识库
            drafts.put(childId, validateBindings(master, bindingRequest(row.getBindings(), List.of()), childId));
            delegations.add(row.getDelegation());
        }
        drafts.put(agentId, validateBindings(master, bindingRequest(request.getMasterBindings(), delegations), agentId));

        long actorId = ConfigRules.actor();
        master.setLastUpdaterId(actorId);
        ConfigRules.requireChanged(agents.advanceRevision(master), CONFLICT);

        bindings.deleteByMasterAgentId(agentId);
        for (Map.Entry<Long, AgentDraftBindingsBO> entry : drafts.entrySet()) {
            insertBindings(master.getTenantId(), agentId, entry.getKey(), entry.getValue(), actorId);
        }
        return releaseWorkspace(agentId);
    }

    private AgentSaveDTO bindingRequest(AgentReleaseBindingsDTO source, List<AgentDelegationDTO> delegations) {
        AgentSaveDTO request = new AgentSaveDTO();
        request.setToolIds(source.getToolIds());
        request.setSkillIds(source.getSkillIds());
        request.setKnowledgeIds(source.getKnowledgeIds());
        request.setSubagents(delegations);
        return request;
    }

    private void requireMaster(AgentPO agent) {
        if (agent.getAgentType() != AgentType.MASTER) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请选择主Agent");
        }
    }

    /**
     * 新增 Agent
     */
    @Transactional
    public AgentDetailVO create(AgentSaveDTO request) {
        if (request.getAgentType() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "新增 Agent 必须指定类型");
        }
        long actorId = ConfigRules.actor();
        PromptMode promptMode = request.getPromptMode() == null ? PromptMode.STRUCTURED : request.getPromptMode();
        PromptSectionsBO sections = PromptSectionRules.normalize(converter.toSections(request.getPromptSections()));
        String systemPrompt = resolveSystemPrompt(promptMode, sections, request.getSystemPrompt());
        String description = trimToEmpty(request.getDescription());

        AgentPO agent = new AgentPO();
        agent.setAgentId(IdWorker.getId());
        agent.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        agent.setAgentName(request.getAgentName().trim());
        agent.setDisplayAlias(trimToEmpty(request.getDisplayAlias()));
        agent.setAgentType(request.getAgentType());
        agent.setStatus(ConfigStatus.ENABLED);
        agent.setDescription(description);
        agent.setPromptMode(promptMode);
        agent.setPromptSections(sections);
        agent.setSystemPrompt(systemPrompt);
        agent.setMaxIters(request.getMaxIters());
        agent.setModelId(resolveSelectedModelId(request.getModelId()));
        agent.setReadiness(evaluateReadiness(agent.getAgentType(), description, promptMode, sections, systemPrompt));
        agent.setRevision(0L);
        agent.setCreatorId(actorId);
        agent.setLastUpdaterId(actorId);

        insertWithGeneratedCode(agent);
        log.info("Agent已创建，agentId={}，code={}，type={}，readiness={}",
                agent.getAgentId(), agent.getAgentCode(), agent.getAgentType(), agent.getReadiness());
        return detail(agent.getAgentId());
    }

    /**
     * 保存 Agent 改动（按修订号乐观锁原地更新）
     */
    @Transactional
    public AgentDetailVO save(long agentId, AgentSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        AgentPO existing = requireAgent(agentId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        long actorId = ConfigRules.actor();
        PromptMode promptMode = request.getPromptMode() == null ? PromptMode.STRUCTURED : request.getPromptMode();
        PromptSectionsBO sections = PromptSectionRules.normalize(converter.toSections(request.getPromptSections()));
        String systemPrompt = resolveSystemPrompt(promptMode, sections, request.getSystemPrompt());
        String description = trimToEmpty(request.getDescription());

        ConfigReadiness readiness = evaluateReadiness(existing.getAgentType(), description, promptMode, sections, systemPrompt);
        Long modelId = resolveSelectedModelId(request.getModelId());

        AgentPO update = new AgentPO();
        update.setAgentId(agentId);
        update.setAgentName(request.getAgentName().trim());
        update.setDisplayAlias(trimToEmpty(request.getDisplayAlias()));
        update.setReadiness(readiness);
        update.setDescription(description);
        update.setPromptMode(promptMode);
        update.setPromptSections(sections);
        update.setSystemPrompt(systemPrompt);
        update.setMaxIters(request.getMaxIters());
        update.setModelId(modelId);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(actorId);
        ConfigRules.requireChanged(agents.updateConfig(update), CONFLICT);

        log.info("Agent配置已保存，agentId={}，readiness={}", agentId, readiness);
        return detail(agentId);
    }

    /**
     * 启用或停用 Agent
     */
    @Transactional
    public AgentConfigVO changeStatus(long agentId, ConfigStatus status, long revision) {
        AgentPO existing = requireAgent(agentId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (status == ConfigStatus.DISABLED) {
            if (existing.getAgentType() == AgentType.MASTER
                    && Boolean.TRUE.equals(existing.getIsActiveForTenant())) {
                throw new BusinessException(ApiCode.CONFLICT,
                        "该 Master 正作为当前企业生效智能体运行，请先切换其他生效 Master 后再停用");
            }
            if (existing.getAgentType() == AgentType.SUB_AGENT) {
                requireNoActiveUsage(agentId, "停用");
            }
        }
        AgentPO update = new AgentPO();
        update.setAgentId(agentId);
        update.setStatus(status);
        update.setRevision(revision);
        update.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(agents.updateStatus(update), CONFLICT);
        log.info("Agent状态已更新，agentId={}，status={}", agentId, status);
        return summary(agentId);
    }

    /**
     * 逻辑删除 Agent
     */
    @Transactional
    public void delete(long agentId, long revision) {
        AgentPO existing = requireAgent(agentId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (existing.getAgentType() == AgentType.MASTER
                && Boolean.TRUE.equals(existing.getIsActiveForTenant())) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "该 Master 正作为当前企业生效智能体运行，请先切换其他生效 Master 后再删除");
        }
        if (existing.getAgentType() == AgentType.SUB_AGENT) {
            requireNoAnyUsage(agentId);
        }
        AgentPO update = new AgentPO();
        update.setAgentId(agentId);
        update.setRevision(revision);
        update.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(agents.softDelete(update), CONFLICT);
        log.info("Agent已逻辑删除，agentId={}", agentId);
    }

    /**
     * 查询可绑定工具选项（非超管未传 tenantId 时强制收敛为当前企业及全局共享）
     */
    public List<ToolOptionVO> toolOptions(Long tenantId) {
        Long effectiveTenantId = resolveOptionTenantId(tenantId);
        return toolConfig.usableOptions().stream()
                .filter(option -> effectiveTenantId == null
                        || TenantContextUtils.canBindResource(effectiveTenantId, parseTenantId(option.getTenantId())))
                .toList();
    }

    /**
     * 查询可绑定知识库选项（非超管未传 tenantId 时强制收敛为当前企业及全局共享）
     */
    public List<KnowledgeOptionVO> knowledgeOptions(Long tenantId) {
        Long effectiveTenantId = resolveOptionTenantId(tenantId);
        return knowledgeService.list(effectiveTenantId).stream()
                .filter(item -> item.getStatus() == ConfigStatus.ENABLED
                        && item.getReadiness() == ConfigReadiness.READY)
                .filter(item -> effectiveTenantId == null
                        || TenantContextUtils.canBindResource(effectiveTenantId, parseTenantId(item.getTenantId())))
                .map(item -> {
                    KnowledgeOptionVO option = new KnowledgeOptionVO();
                    option.setKnowledgeId(item.getKnowledgeId());
                    option.setTenantId(item.getTenantId());
                    option.setKnowledgeCode(item.getKnowledgeCode());
                    option.setKnowledgeName(item.getKnowledgeName());
                    option.setDescription(item.getDescription());
                    option.setRevision(item.getRevision());
                    return option;
                })
                .toList();
    }

    /**
     * 查询可绑定技能选项（非超管未传 tenantId 时强制收敛为当前企业及全局共享）
     */
    public List<SkillOptionVO> skillOptions(Long tenantId) {
        Long effectiveTenantId = resolveOptionTenantId(tenantId);
        return skillService.list(effectiveTenantId).stream()
                .filter(item -> Boolean.TRUE.equals(item.getEnabled())
                        && item.getLatestReadiness() == ConfigReadiness.READY)
                .filter(item -> effectiveTenantId == null
                        || TenantContextUtils.canBindResource(effectiveTenantId, parseTenantId(item.getTenantId())))
                .map(item -> {
                    SkillOptionVO option = new SkillOptionVO();
                    option.setSkillId(item.getSkillId());
                    option.setTenantId(item.getTenantId());
                    option.setSkillCode(item.getSkillCode());
                    option.setPackageName(item.getPackageName());
                    option.setTitle(item.getTitle());
                    option.setDescription(item.getDescription());
                    option.setRevision(item.getRevision());
                    return option;
                })
                .toList();
    }

    /**
     * 查询可委派子 Agent 选项（非超管未传 tenantId 时强制收敛为当前企业及全局共享）
     */
    public List<SubagentOptionVO> subagentOptions(Long tenantId) {
        Long effectiveTenantId = resolveOptionTenantId(tenantId);
        return bindings.selectUsableSubagentOptions(effectiveTenantId).stream().map(converter::toView).toList();
    }

    private Long resolveOptionTenantId(Long requestedTenantId) {
        if (TenantContextUtils.isPlatformAdmin()) {
            return requestedTenantId;
        }
        return TenantContextUtils.currentTenantId();
    }

    private Long parseTenantId(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    /**
     * Master 发布预检
     */
    public AgentPublishPreviewVO publishPreview(long agentId) {
        AgentPublishPlanBO plan = buildPublishPlan(agentId);
        AgentPublishPreviewVO preview = new AgentPublishPreviewVO();
        preview.setAgentId(ConfigRules.text(plan.getMaster().getAgentId()));
        preview.setAgentName(plan.getMaster().getAgentName());
        preview.setRevision(plan.getMaster().getRevision());
        preview.setMasterVersionNo(plan.getMaster().getRevision().intValue() + 1);
        preview.setCurrentReleaseNo(plan.getCurrentReleaseNo());
        preview.setDependencyDigest(plan.getDependencyDigest());
        preview.setPublishable(plan.isPublishable());
        preview.setErrors(plan.getErrors());
        preview.setDependencies(plan.getDependencies());
        return preview;
    }

    /**
     * Master 确认发布并定格完整 JSONB 快照
     */
    @Transactional
    public AgentConfigVO publish(long agentId, AgentPublishDTO request) {
        String operationId = blankToNull(request.getPublishOperationId());
        if (operationId != null) {
            AgentReleasePO existed = releases.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                    .eq(AgentReleasePO::getMasterAgentId, agentId)
                    .eq(AgentReleasePO::getPublishOperationId, operationId));
            if (existed != null) {
                return summary(agentId);
            }
        }

        AgentPublishPlanBO plan = buildPublishPlan(agentId);
        if (!plan.isPublishable()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, String.join("；", plan.getErrors()));
        }
        if (!Objects.equals(plan.getMaster().getRevision(), request.getRevision())) {
            throw new BusinessException(ApiCode.CONFLICT, CONFLICT);
        }
        if (request.getDependencyDigest() != null && !request.getDependencyDigest().isBlank()
                && !Objects.equals(plan.getDependencyDigest(), request.getDependencyDigest().trim())) {
            throw new BusinessException(ApiCode.CONFLICT, "发布依赖配置已发生变化，请重新预检后再发布");
        }

        for (Long mcpId : plan.getMcpServerIds()) {
            mcpServers.lockEnabledReady(mcpId);
        }
        for (Long toolId : plan.getToolIds()) {
            toolConfig.lockEnabledReady(toolId);
        }
        for (Long subId : plan.getSubagentIds()) {
            if (agents.confirmEnabledReady(subId) != 1) {
                throw new BusinessException(ApiCode.CONFLICT, "依赖的子 Agent 已停用、删除或未就绪，请刷新后重试");
            }
        }

        AgentPublishPlanBO confirmed = buildPublishPlan(agentId);
        if (!confirmed.isPublishable() || !Objects.equals(plan.getDependencyDigest(), confirmed.getDependencyDigest())) {
            throw new BusinessException(ApiCode.CONFLICT, "发布依赖已变化，请重新预检");
        }
        long actorId = ConfigRules.actor();
        AgentPO master = plan.getMaster();
        ResolvedModelSpecBO masterModel = modelConfigService.resolveById(master.getModelId());
        plan.getSnapshot().getMaster().setModelId(masterModel.getModelId());
        plan.getSnapshot().getMaster().setModelSnapshot(ModelConfigConverter.toSnapshot(masterModel));
        for (AgentReleaseSnapshotBO.SubagentSnapshot sub : plan.getSnapshot().getSubagents()) {
            ResolvedModelSpecBO subModel = modelConfigService.resolveById(sub.getModelId());
            sub.setModelId(subModel.getModelId());
            sub.setModelSnapshot(ModelConfigConverter.toSnapshot(subModel));
        }

        long tenantId = master.getTenantId() == null ? 100001L : master.getTenantId();
        long releaseId = IdWorker.getId();
        int releaseNo = releases.nextReleaseNo(agentId);
        AgentReleasePO release = new AgentReleasePO();
        release.setTenantId(tenantId);
        release.setReleaseId(releaseId);
        release.setMasterAgentId(agentId);
        release.setReleaseNo(releaseNo);
        release.setMasterName(master.getAgentName());
        release.setMasterDisplayAlias(master.getDisplayAlias());
        release.setModelId(masterModel.getModelId());
        release.setDependencyDigest(plan.getDependencyDigest());
        release.setPublishOperationId(operationId);
        release.setSnapshotJson(plan.getSnapshot());
        release.setCreatorId(actorId);
        release.setLastUpdaterId(actorId);
        releases.insert(release);

        // 先下线同企业其他激活 Master，再单条更新当前 Master 的生效快照与激活标记，避免 revision 双重递增
        agents.clearActiveForTenant(tenantId, agentId, actorId);

        AgentPO pointer = new AgentPO();
        pointer.setAgentId(agentId);
        pointer.setCurrentReleaseId(releaseId);
        pointer.setRevision(request.getRevision());
        pointer.setLastUpdaterId(actorId);
        ConfigRules.requireChanged(agents.switchRelease(pointer), CONFLICT);

        log.info("Master发布快照已定格，agentId={}，releaseId={}，releaseNo={}", agentId, releaseId, releaseNo);
        return summary(agentId);
    }

    /**
     * 只读查看 Master 发布快照详情（直接读取 JSONB 快照）
     */
    public AgentReleaseDetailVO readRelease(long agentId, long releaseId) {
        AgentPO master = requireAgent(agentId);
        AgentReleasePO release = requireRelease(agentId, releaseId);
        AgentReleaseSnapshotBO snapshot = release.getSnapshotJson();
        AgentReleaseSnapshotBO.MasterSnapshot m = snapshot == null ? null : snapshot.getMaster();

        AgentReleaseDetailVO detail = new AgentReleaseDetailVO();
        detail.setReleaseId(ConfigRules.text(release.getReleaseId()));
        detail.setReleaseNo(release.getReleaseNo());
        if (snapshot != null) {
            detail.setKnowledges(snapshot.getKnowledges());
            detail.setSkills(snapshot.getSkills());
        }
        detail.setMasterAgentId(ConfigRules.text(agentId));
        detail.setMasterName(release.getMasterName());
        detail.setMasterDisplayAlias(release.getMasterDisplayAlias());
        detail.setMasterVersionId(ConfigRules.text(agentId));
        detail.setMasterVersionNo(release.getReleaseNo());
        detail.setDependencyDigest(release.getDependencyDigest());
        detail.setPublishedAt(release.getPublishedAt());
        detail.setCurrent(Objects.equals(master.getCurrentReleaseId(), releaseId));
        if (m != null) {
            detail.setDescription(m.getDescription());
            detail.setPromptSections(converter.toView(m.getPromptSections()));
            detail.setSystemPrompt(m.getSystemPrompt());
            detail.setMaxIters(m.getMaxIters());
            detail.setModelId(ConfigRules.text(m.getModelId()));
            detail.setModelName(snapshotModelName(m.getModelSnapshot(), m.getModelId()));
        }
        if (snapshot != null) {
            detail.setTools(toReleaseToolViews(snapshot.getTools(), agentId));
            detail.setSubagents(toReleaseSubagentViews(snapshot));
        }
        return detail;
    }

    /**
     * 沿发布快照上下文只读查看定格的 Sub 详情
     */
    public AgentReleaseSubagentDetailVO readReleaseSubagent(long agentId, long releaseId, long subagentId) {
        requireAgent(agentId);
        AgentReleasePO release = requireRelease(agentId, releaseId);
        AgentReleaseSnapshotBO snapshot = release.getSnapshotJson();
        AgentReleaseSnapshotBO.SubagentSnapshot sub = snapshot == null ? null : snapshot.getSubagents().stream()
                .filter(item -> Objects.equals(item.getAgentId(), subagentId))
                .findFirst().orElse(null);
        if (sub == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "发布快照中不包含该子 Agent");
        }
        AgentReleaseSubagentDetailVO view = new AgentReleaseSubagentDetailVO();
        view.setReleaseId(ConfigRules.text(release.getReleaseId()));
        view.setReleaseNo(release.getReleaseNo());
        view.setPublishedAt(release.getPublishedAt());
        view.setSubagentId(ConfigRules.text(sub.getAgentId()));
        view.setSubagentCode(sub.getAgentCode());
        view.setSubagentName(sub.getAgentName());
        view.setDisplayAlias(sub.getDisplayAlias());
        view.setDelegationName(sub.getDelegationName());
        view.setDelegationDescription(sub.getDelegationDescription());
        view.setSubagentVersionId(ConfigRules.text(sub.getAgentId()));
        view.setVersionNo(release.getReleaseNo());
        view.setDescription(sub.getDescription());
        view.setPromptSections(converter.toView(sub.getPromptSections()));
        view.setSystemPrompt(sub.getSystemPrompt());
        view.setMaxIters(sub.getMaxIters());
        view.setModelId(ConfigRules.text(sub.getModelId()));
        view.setModelName(snapshotModelName(sub.getModelSnapshot(), sub.getModelId()));
        view.setTools(toReleaseToolViews(snapshot.getTools(), subagentId));
        return view;
    }

    /**
     * 沿发布快照上下文只读查看定格的工具与 MCP 详情
     */
    public AgentReleaseToolDetailVO readReleaseTool(long agentId, long releaseId, long toolId) {
        requireAgent(agentId);
        AgentReleasePO release = requireRelease(agentId, releaseId);
        AgentReleaseSnapshotBO snapshot = release.getSnapshotJson();
        AgentReleaseSnapshotBO.ToolSnapshot tool = snapshot == null ? null : snapshot.getTools().stream()
                .filter(item -> Objects.equals(item.getToolId(), toolId))
                .findFirst().orElse(null);
        if (tool == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "发布快照中不包含该工具");
        }
        ToolPO tempTool = new ToolPO();
        tempTool.setToolId(tool.getToolId());
        tempTool.setToolType(tool.getToolType());
        tempTool.setExposedName(tool.getExposedName());
        tempTool.setDescription(tool.getDescription());
        tempTool.setInputSchema(tool.getInputSchema());
        tempTool.setReadOnly(tool.getReadOnly());
        tempTool.setImplementationKey(tool.getImplementationKey());
        tempTool.setHttpSpec(tool.getHttpSpec());
        tempTool.setMcpServerId(tool.getMcpServerId());
        tempTool.setRemoteToolName(tool.getRemoteToolName());
        tempTool.setReadiness(ConfigReadiness.READY);

        ToolVersionVO toolVersion = toolConverter.toView(tempTool);
        toolVersion.setMcpServerName(tool.getMcpServerName());

        AgentReleaseToolDetailVO view = new AgentReleaseToolDetailVO();
        view.setReleaseId(ConfigRules.text(release.getReleaseId()));
        view.setReleaseNo(release.getReleaseNo());
        view.setPublishedAt(release.getPublishedAt());
        view.setToolId(ConfigRules.text(tool.getToolId()));
        view.setToolCode(tool.getToolCode());
        view.setToolName(tool.getToolName());
        view.setDisplayAlias(tool.getDisplayAlias());
        view.setToolVersion(toolVersion);
        view.setMcpServerName(tool.getMcpServerName());
        if (tool.getMcpServer() != null) {
            view.setMcpVersion(mcpConverter.toView(tool.getMcpServer()));
        }
        return view;
    }

    /**
     * 将指定历史快照切换/回滚为当前生效版本
     */
    @Transactional
    public AgentConfigVO activateRelease(long agentId, long releaseId, long revision) {
        AgentPO master = requireAgent(agentId);
        requireMaster(master);
        TenantContextUtils.assertWritable(master.getTenantId());
        if (master.getStatus() != ConfigStatus.ENABLED) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请先启用 Master 再切换生效版本");
        }
        AgentReleasePO release = requireRelease(agentId, releaseId);
        long tenantId = master.getTenantId() == null ? 100001L : master.getTenantId();
        long actorId = ConfigRules.actor();
        agents.clearActiveForTenant(tenantId, agentId, actorId);

        AgentPO pointer = new AgentPO();
        pointer.setAgentId(agentId);
        pointer.setCurrentReleaseId(release.getReleaseId());
        pointer.setRevision(revision);
        pointer.setLastUpdaterId(actorId);
        ConfigRules.requireChanged(agents.switchRelease(pointer), CONFLICT);
        log.info("Master已切换/回滚生效版本，agentId={}，releaseId={}，releaseNo={}",
                agentId, releaseId, release.getReleaseNo());
        return summary(agentId);
    }

    /**
     * 显式下线当前激活的 Master，以便停用或删除
     */
    @Transactional
    public AgentConfigVO deactivate(long agentId, long revision) {
        AgentPO master = requireAgent(agentId);
        requireMaster(master);
        TenantContextUtils.assertWritable(master.getTenantId());
        if (!Objects.equals(master.getRevision(), revision)) {
            throw new BusinessException(ApiCode.CONFLICT, CONFLICT);
        }
        if (Boolean.TRUE.equals(master.getIsActiveForTenant())) {
            long tenantId = master.getTenantId() == null ? 100001L : master.getTenantId();
            agents.clearActiveForTenant(tenantId, null, ConfigRules.actor());
        }
        log.info("Master已显式下线，agentId={}", agentId);
        return summary(agentId);
    }

    private AgentConfigVersionVO toCurrentConfigView(AgentPO agent) {
        return toCurrentConfigView(agent, agent.getAgentId());
    }

    private AgentConfigVersionVO toCurrentConfigView(AgentPO agent, long masterAgentId) {
        AgentConfigVersionVO view = converter.toView(agent);
        view.setTools(bindings.selectToolBindings(masterAgentId, agent.getAgentId()).stream().map(converter::toView).toList());
        view.setSubagents(agent.getAgentType() == AgentType.MASTER
                ? bindings.selectDelegations(masterAgentId).stream().map(converter::toView).toList()
                : List.of());
        view.setSkills(bindings.selectSkillBindings(masterAgentId, agent.getAgentId()).stream().map(this::toSkillBindingView).toList());
        view.setKnowledges(bindings.selectKnowledgeBindings(masterAgentId, agent.getAgentId()).stream()
                .map(this::toKnowledgeBindingView).toList());
        if (agent.getModelId() != null) {
            view.setModelName(modelConfigService.modelNameOf(agent.getModelId()));
        }
        return view;
    }

    private AgentDraftBindingsBO validateBindings(AgentPO master, AgentSaveDTO request, long ownerAgentId) {
        List<Long> toolIds = new ArrayList<>();
        if (request.getToolIds() != null) {
            for (String text : request.getToolIds()) {
                Long id = ConfigRules.parseId(text, "工具ID");
                if (!toolIds.contains(id)) {
                    toolIds.add(id);
                }
            }
        }
        Set<String> exposedToolNames = new HashSet<>();
        if (!toolIds.isEmpty()) {
            Map<Long, AgentToolBindingBO> candidates = bindings.selectToolCandidates(toolIds).stream()
                    .collect(Collectors.toMap(AgentToolBindingBO::getToolId, Function.identity()));
            for (Long toolId : toolIds) {
                AgentToolBindingBO candidate = candidates.get(toolId);
                if (candidate == null) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "所选工具不存在：" + toolId);
                }
                if (candidate.getTenantId() != null && master.getTenantId() != null
                        && !TenantContextUtils.canBindResource(master.getTenantId(), candidate.getTenantId())) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "工具租户不匹配");
                }
                if (!candidate.isUsable()) {
                    throw new BusinessException(ApiCode.BAD_REQUEST,
                            "工具 " + candidate.getToolName() + " 不可关联：" + candidate.getUnusableReason());
                }
                if (candidate.getExposedName() != null && !candidate.getExposedName().isBlank()) {
                    if (!exposedToolNames.add(candidate.getExposedName().trim())) {
                        throw new BusinessException(ApiCode.BAD_REQUEST, "工具调用名重复：" + candidate.getExposedName());
                    }
                }
            }
        }

        List<Long> skillIds = new ArrayList<>();
        if (request.getSkillIds() != null) {
            for (String text : request.getSkillIds()) {
                Long id = ConfigRules.parseId(text, "技能ID");
                if (!skillIds.contains(id)) {
                    skillIds.add(id);
                }
            }
        }
        validateSkillCandidates(master.getTenantId(), skillIds);

        List<Long> knowledgeIds = request.getKnowledgeIds().stream()
                .map(text -> ConfigRules.parseId(text, "知识空间ID"))
                .distinct().toList();
        if (!knowledgeIds.isEmpty()) {
            Map<Long, AgentKnowledgeBindingBO> candidates = bindings.selectKnowledgeCandidates(knowledgeIds).stream()
                    .collect(Collectors.toMap(AgentKnowledgeBindingBO::getKnowledgeId, Function.identity()));
            for (Long knowledgeId : knowledgeIds) {
                AgentKnowledgeBindingBO candidate = candidates.get(knowledgeId);
                if (candidate == null) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "知识空间不存在：" + knowledgeId);
                }
                if (!TenantContextUtils.canBindResource(master.getTenantId(), candidate.getTenantId())) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "知识库租户不匹配");
                }
                if (!Boolean.TRUE.equals(candidate.getUsable())) {
                    throw new BusinessException(ApiCode.BAD_REQUEST,
                            "知识空间 " + candidate.getKnowledgeName() + " 不可关联：" + candidate.getUnusableReason());
                }
            }
        }

        List<AgentDelegationDTO> delegationRows = request.getSubagents() == null ? List.of() : request.getSubagents();
        if (ownerAgentId != master.getAgentId() && !delegationRows.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "子 Agent 不能再委派其他子 Agent");
        }
        if (!delegationRows.isEmpty()) {
            Set<String> seenNames = new HashSet<>();
            for (AgentDelegationDTO row : delegationRows) {
                String name = trimToEmpty(row.getDelegationName());
                if (name.isBlank() || !seenNames.add(name)) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "委派名称不能为空或重复：" + name);
                }
                if (AskUserTool.NAME.equals(name) || exposedToolNames.contains(name)) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "委派名称 " + name + " 与模型工具名冲突");
                }
            }
            List<Long> subIds = delegationRows.stream()
                    .map(row -> ConfigRules.parseId(row.getSubagentId(), "子 Agent ID"))
                    .distinct().toList();
            Map<Long, AgentDelegationBO> candidates = bindings.selectSubagentCandidates(subIds).stream()
                    .collect(Collectors.toMap(AgentDelegationBO::getSubagentId, Function.identity()));
            Set<Long> seenSubagents = new HashSet<>();
            for (AgentDelegationDTO row : delegationRows) {
                Long subagentId = ConfigRules.parseId(row.getSubagentId(), "子 Agent ID");
                AgentDelegationBO candidate = candidates.get(subagentId);
                if (candidate == null) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "所选子 Agent 不存在：" + subagentId);
                }
                if (candidate.getSubagentType() != AgentType.SUB_AGENT) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, candidate.getSubagentName() + " 不是子 Agent，不能被委派");
                }
                if (candidate.getSubagentTenantId() != null && master.getTenantId() != null
                        && !TenantContextUtils.canBindResource(master.getTenantId(), candidate.getSubagentTenantId())) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "子 Agent 租户不匹配");
                }
                if (!candidate.isUsable()) {
                    throw new BusinessException(ApiCode.BAD_REQUEST,
                            "子 Agent " + candidate.getSubagentName() + " 不可关联：" + candidate.getUnusableReason());
                }
                if (subagentId.equals(ownerAgentId) || !seenSubagents.add(subagentId)) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "同一子 Agent 只能委派一次：" + candidate.getSubagentName());
                }
            }
        }

        AgentDraftBindingsBO result = new AgentDraftBindingsBO();
        result.setToolIds(toolIds);
        result.setSkillIds(skillIds);
        result.setKnowledgeIds(knowledgeIds);
        result.setDelegations(delegationRows);
        return result;
    }

    private void insertBindings(Long tenantId, long masterAgentId, long agentId,
                                AgentDraftBindingsBO draft, long actorId) {
        long effectiveTenant = tenantId == null ? 100001L : tenantId;
        int sort = 0;
        for (Long toolId : draft.getToolIds()) {
            AgentBindingPO row = new AgentBindingPO();
            row.setTenantId(effectiveTenant);
            row.setMasterAgentId(masterAgentId);
            row.setAgentId(agentId);
            row.setTargetType(AgentBindingTargetType.TOOL);
            row.setTargetId(toolId);
            row.setBindingMeta(Map.of());
            row.setSortNo(sort++);
            row.setCreatorId(actorId);
            row.setLastUpdaterId(actorId);
            bindings.insert(row);
        }
        sort = 0;
        for (Long skillId : draft.getSkillIds()) {
            AgentBindingPO row = new AgentBindingPO();
            row.setTenantId(effectiveTenant);
            row.setMasterAgentId(masterAgentId);
            row.setAgentId(agentId);
            row.setTargetType(AgentBindingTargetType.SKILL);
            row.setTargetId(skillId);
            row.setBindingMeta(Map.of());
            row.setSortNo(sort++);
            row.setCreatorId(actorId);
            row.setLastUpdaterId(actorId);
            bindings.insert(row);
        }
        sort = 0;
        for (Long knowledgeId : draft.getKnowledgeIds()) {
            AgentBindingPO row = new AgentBindingPO();
            row.setTenantId(effectiveTenant);
            row.setMasterAgentId(masterAgentId);
            row.setAgentId(agentId);
            row.setTargetType(AgentBindingTargetType.KNOWLEDGE);
            row.setTargetId(knowledgeId);
            row.setBindingMeta(Map.of());
            row.setSortNo(sort++);
            row.setCreatorId(actorId);
            row.setLastUpdaterId(actorId);
            bindings.insert(row);
        }
        sort = 0;
        for (AgentDelegationDTO delegation : draft.getDelegations()) {
            Map<String, Object> meta = new LinkedHashMap<>();
            if (delegation.getDelegationDescription() != null && !delegation.getDelegationDescription().isBlank()) {
                meta.put("delegationDescription", delegation.getDelegationDescription().trim());
            }
            if (delegation.getDisplayAlias() != null && !delegation.getDisplayAlias().isBlank()) {
                meta.put("displayAlias", delegation.getDisplayAlias().trim());
            }
            AgentBindingPO row = new AgentBindingPO();
            row.setTenantId(effectiveTenant);
            row.setMasterAgentId(masterAgentId);
            row.setAgentId(agentId);
            row.setTargetType(AgentBindingTargetType.SUB_AGENT);
            row.setTargetId(ConfigRules.parseId(delegation.getSubagentId(), "子 Agent ID"));
            row.setBindingName(delegation.getDelegationName().trim());
            row.setBindingMeta(meta);
            row.setSortNo(sort++);
            row.setCreatorId(actorId);
            row.setLastUpdaterId(actorId);
            bindings.insert(row);
        }
    }

    private AgentPublishPlanBO buildPublishPlan(long agentId) {
        AgentPO master = requireAgent(agentId);
        if (master.getAgentType() != AgentType.MASTER) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "仅 Master Agent 允许发布，子 Agent 不支持单独发布");
        }
        AgentPublishPlanBO plan = new AgentPublishPlanBO();
        plan.setMaster(master);
        if (master.getCurrentReleaseId() != null) {
            AgentReleasePO current = releases.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                    .eq(AgentReleasePO::getReleaseId, master.getCurrentReleaseId()));
            if (current != null) {
                plan.setCurrentReleaseNo(current.getReleaseNo());
            }
        }
        if (master.getStatus() != ConfigStatus.ENABLED) {
            plan.getErrors().add("Master 已停用，请先启用后再发布");
        }
        if (master.getPromptMode() == PromptMode.MARKDOWN) {
            if (master.getSystemPrompt() == null || master.getSystemPrompt().isBlank()) {
                plan.getErrors().add("Master 系统提示词正文不能为空");
            }
        } else if (!PromptSectionRules.isReady(master.getPromptSections())) {
            plan.getErrors().add("Master 系统提示词的角色与定位、核心目标不能为空");
        }
        String modelCapabilityError = tenantCapabilityGuard.masterModelCapabilityError(master.getTenantId(),
                master.getModelId());
        if (modelCapabilityError != null) {
            plan.getErrors().add(modelCapabilityError);
        }

        AgentReleaseSnapshotBO.MasterSnapshot masterSnapshot = new AgentReleaseSnapshotBO.MasterSnapshot();
        masterSnapshot.setAgentId(master.getAgentId());
        masterSnapshot.setAgentCode(master.getAgentCode());
        masterSnapshot.setAgentName(master.getAgentName());
        masterSnapshot.setDisplayAlias(master.getDisplayAlias());
        masterSnapshot.setDescription(master.getDescription());
        masterSnapshot.setPromptSections(master.getPromptSections());
        masterSnapshot.setSystemPrompt(master.getSystemPrompt());
        masterSnapshot.setMaxIters(master.getMaxIters());
        masterSnapshot.setModelId(master.getModelId());
        plan.getSnapshot().setMaster(masterSnapshot);

        List<String> digestParts = new ArrayList<>();
        digestParts.add("MASTER:" + master.getAgentId() + ":" + master.getRevision());
        plan.getDependencies().add(dependencyNode("MASTER", master.getAgentId(), master.getAgentName(),
                master.getRevision().intValue() + 1, master.getDisplayAlias(), "主智能体"));

        Set<String> masterToolNames = new HashSet<>();
        int toolSort = 0;
        for (AgentToolBindingBO tool : bindings.selectToolBindings(master.getAgentId(), master.getAgentId())) {
            collectToolForRelease(plan, digestParts, master.getAgentId(), "Master 直接工具", tool, masterToolNames, toolSort++);
        }
        int skillSort = 0;
        for (AgentSkillBindingBO skill : bindings.selectSkillBindings(master.getAgentId(), master.getAgentId())) {
            collectSkillForRelease(plan, digestParts, master.getAgentId(), "Master 直接技能", skill, skillSort++);
        }

        collectKnowledgeForRelease(plan, digestParts, master, master);

        Set<String> delegationNames = new HashSet<>();
        int subSort = 0;
        for (AgentDelegationBO delegation : bindings.selectDelegations(master.getAgentId())) {
            if (!delegation.isUsable()) {
                plan.getErrors().add("子 Agent " + delegation.getSubagentName() + " 不可用：" + delegation.getUnusableReason());
                continue;
            }
            if (AskUserTool.NAME.equals(delegation.getDelegationName())
                    || masterToolNames.contains(delegation.getDelegationName())) {
                plan.getErrors().add("委派名称 " + delegation.getDelegationName() + " 与 Master 工具名冲突");
                continue;
            }
            if (!delegationNames.add(delegation.getDelegationName())) {
                plan.getErrors().add("委派名称 " + delegation.getDelegationName() + " 重复");
                continue;
            }
            AgentPO subEntity = agents.selectOne(Wrappers.<AgentPO>lambdaQuery()
                    .eq(AgentPO::getAgentId, delegation.getSubagentId())
                    .isNull(AgentPO::getDeletedAt));
            if (subEntity == null) {
                plan.getErrors().add("子 Agent " + delegation.getSubagentName() + " 已删除");
                continue;
            }
            collectKnowledgeForRelease(plan, digestParts, master, subEntity);
            plan.getSubagentIds().add(subEntity.getAgentId());
            String effectiveAlias = !trimToEmpty(delegation.getDisplayAlias()).isBlank()
                    ? delegation.getDisplayAlias().trim()
                    : (!trimToEmpty(subEntity.getDisplayAlias()).isBlank()
                    ? subEntity.getDisplayAlias().trim()
                    : subEntity.getAgentName());

            AgentReleaseSnapshotBO.SubagentSnapshot subSnap = new AgentReleaseSnapshotBO.SubagentSnapshot();
            subSnap.setAgentId(subEntity.getAgentId());
            subSnap.setAgentCode(subEntity.getAgentCode());
            subSnap.setAgentName(subEntity.getAgentName());
            subSnap.setDisplayAlias(effectiveAlias);
            subSnap.setDelegationName(delegation.getDelegationName());
            subSnap.setDelegationDescription(delegation.getDelegationDescription());
            subSnap.setDescription(subEntity.getDescription());
            subSnap.setPromptSections(subEntity.getPromptSections());
            subSnap.setSystemPrompt(subEntity.getSystemPrompt());
            subSnap.setMaxIters(subEntity.getMaxIters());
            subSnap.setModelId(subEntity.getModelId());
            subSnap.setSortNo(subSort++);
            plan.getSnapshot().getSubagents().add(subSnap);

            digestParts.add("SUB:" + subEntity.getAgentId() + ":" + subEntity.getRevision() + ":" + delegation.getDelegationName());
            plan.getDependencies().add(dependencyNode("SUB_AGENT", subEntity.getAgentId(), subEntity.getAgentName(),
                    subEntity.getRevision().intValue() + 1, effectiveAlias, "委派名：" + delegation.getDelegationName()));

            Set<String> subToolNames = new HashSet<>();
            int subToolSort = 0;
            for (AgentToolBindingBO subTool : bindings.selectToolBindings(master.getAgentId(), subEntity.getAgentId())) {
                collectToolForRelease(plan, digestParts, subEntity.getAgentId(),
                        "Sub「" + subEntity.getAgentName() + "」工具", subTool, subToolNames, subToolSort++);
            }
            int subSkillSort = 0;
            for (AgentSkillBindingBO subSkill : bindings.selectSkillBindings(master.getAgentId(), subEntity.getAgentId())) {
                collectSkillForRelease(plan, digestParts, subEntity.getAgentId(),
                        "Sub「" + subEntity.getAgentName() + "」技能", subSkill, subSkillSort++);
            }
        }

        Collections.sort(digestParts);
        plan.setDependencyDigest(sha256(String.join("|", digestParts)));
        return plan;
    }

    private void collectKnowledgeForRelease(AgentPublishPlanBO plan, List<String> digestParts,
                                            AgentPO master, AgentPO owner) {
        for (AgentKnowledgeBindingBO row : bindings.selectKnowledgeBindings(master.getAgentId(), owner.getAgentId())) {
            if (!Boolean.TRUE.equals(row.getUsable()) || row.getEmbeddingModelId() == null
                    || !TenantContextUtils.canBindResource(master.getTenantId(), row.getTenantId())) {
                plan.getErrors().add("Agent「" + owner.getAgentName() + "」知识库「" + row.getKnowledgeName()
                        + "」不可用，请检查租户、就绪状态及向量模型");
                continue;
            }
            AgentReleaseKnowledgeBO snapshot = new AgentReleaseKnowledgeBO();
            snapshot.setOwnerAgentId(owner.getAgentId());
            snapshot.setTenantId(row.getTenantId());
            snapshot.setKnowledgeId(row.getKnowledgeId());
            snapshot.setKnowledgeCode(row.getKnowledgeCode());
            snapshot.setKnowledgeName(row.getKnowledgeName());
            snapshot.setRevision(row.getRevision());
            snapshot.setEmbeddingModelId(row.getEmbeddingModelId());
            snapshot.setMaxResults(row.getMaxResults());
            snapshot.setMinScore(row.getMinScore());
            plan.getSnapshot().getKnowledges().add(snapshot);
            digestParts.add("KNOWLEDGE:" + owner.getAgentId() + ":" + row.getKnowledgeId() + ":" + row.getRevision());
            plan.getDependencies().add(dependencyNode("KNOWLEDGE", row.getKnowledgeId(), row.getKnowledgeName(),
                    row.getRevision().intValue() + 1, "", "Agent「" + owner.getAgentName() + "」知识库"));
        }
    }

    private void collectToolForRelease(AgentPublishPlanBO plan, List<String> digestParts, long ownerAgentId,
                                       String scope, AgentToolBindingBO tool, Set<String> scopeToolNames, int sortNo) {
        if (!tool.isUsable()) {
            plan.getErrors().add(scope + "「" + tool.getToolName() + "」不可用：" + tool.getUnusableReason());
            return;
        }
        if (AskUserTool.NAME.equals(tool.getExposedName())) {
            plan.getErrors().add(scope + "「" + tool.getToolName() + "」使用了平台保留名称 ask_user");
            return;
        }
        if (!scopeToolNames.add(tool.getExposedName())) {
            plan.getErrors().add(scope + "存在重复的模型工具名：" + tool.getExposedName());
            return;
        }
        ToolPO entity = toolConfig.findActiveTool(tool.getToolId());
        if (entity == null) {
            plan.getErrors().add(scope + "「" + tool.getToolName() + "」已删除");
            return;
        }
        plan.getToolIds().add(entity.getToolId());
        String effectiveAlias = trimToEmpty(entity.getDisplayAlias()).isBlank()
                ? entity.getToolName() : entity.getDisplayAlias().trim();

        AgentReleaseSnapshotBO.ToolSnapshot snap = new AgentReleaseSnapshotBO.ToolSnapshot();
        snap.setOwnerAgentId(ownerAgentId);
        snap.setToolId(entity.getToolId());
        snap.setToolCode(entity.getToolCode());
        snap.setToolName(entity.getToolName());
        snap.setDisplayAlias(effectiveAlias);
        snap.setToolType(entity.getToolType());
        snap.setExposedName(entity.getExposedName());
        snap.setDescription(entity.getDescription());
        snap.setInputSchema(entity.getInputSchema());
        snap.setReadOnly(entity.getReadOnly());
        snap.setImplementationKey(entity.getImplementationKey());
        snap.setHttpSpec(entity.getHttpSpec());
        snap.setMcpServerId(entity.getMcpServerId());
        snap.setRemoteToolName(entity.getRemoteToolName());
        snap.setSortNo(sortNo);

        if (entity.getToolType() == ToolType.MCP && entity.getMcpServerId() != null) {
            McpServerPO mcp = mcpServers.requireUsableServer(entity.getMcpServerId());
            plan.getMcpServerIds().add(mcp.getMcpServerId());
            snap.setMcpServerName(mcp.getServerName());
            snap.setMcpServer(mcp);
            digestParts.add("MCP:" + mcp.getMcpServerId() + ":" + mcp.getRevision());
            plan.getDependencies().add(dependencyNode("MCP", mcp.getMcpServerId(), mcp.getServerName(),
                    mcp.getRevision().intValue() + 1, "", "工具「" + entity.getToolName() + "」依赖"));
        }

        plan.getSnapshot().getTools().add(snap);
        digestParts.add("TOOL:" + ownerAgentId + ":" + entity.getToolId() + ":" + entity.getRevision());
        plan.getDependencies().add(dependencyNode("TOOL", entity.getToolId(), entity.getToolName(),
                entity.getRevision().intValue() + 1, effectiveAlias, scope));
    }

    private void collectSkillForRelease(AgentPublishPlanBO plan, List<String> digestParts, long ownerAgentId,
                                        String scope, AgentSkillBindingBO skill, int sortNo) {
        if (!skill.isUsable()) {
            plan.getErrors().add(scope + "「" + skill.getTitle() + "」不可用：" + skill.getUnusableReason());
            return;
        }
        AgentReleaseSnapshotBO.SkillSnapshot snap = new AgentReleaseSnapshotBO.SkillSnapshot();
        snap.setOwnerAgentId(ownerAgentId);
        snap.setSkillId(skill.getSkillId());
        snap.setSkillCode(skill.getSkillCode());
        snap.setTitle(skill.getTitle());
        snap.setDescription(trimToEmpty(skill.getDescription()));
        snap.setEntryFile(trimToEmpty(skill.getEntryFile()).isEmpty() ? "SKILL.md" : skill.getEntryFile());
        snap.setStorageKey(trimToEmpty(skill.getStorageKey()));
        snap.setSortNo(sortNo);

        plan.getSnapshot().getSkills().add(snap);
        digestParts.add("SKILL:" + ownerAgentId + ":" + skill.getSkillId() + ":" + snap.getStorageKey());
        plan.getDependencies().add(dependencyNode("SKILL", skill.getSkillId(), skill.getTitle(),
                skill.getVersionNo(), skill.getSkillCode(), scope));
    }

    private List<AgentToolBindingVO> toReleaseToolViews(List<AgentReleaseSnapshotBO.ToolSnapshot> tools, long ownerAgentId) {
        if (tools == null) {
            return List.of();
        }
        return tools.stream()
                .filter(item -> Objects.equals(item.getOwnerAgentId(), ownerAgentId))
                .map(item -> {
                    AgentToolBindingVO view = new AgentToolBindingVO();
                    view.setToolId(ConfigRules.text(item.getToolId()));
                    view.setToolCode(item.getToolCode());
                    view.setToolName(item.getToolName());
                    view.setDisplayAlias(item.getDisplayAlias());
                    view.setToolType(item.getToolType());
                    view.setExposedName(item.getExposedName());
                    view.setDescription(item.getDescription());
                    view.setReadOnly(Boolean.TRUE.equals(item.getReadOnly()));
                    view.setMcpServerId(ConfigRules.text(item.getMcpServerId()));
                    view.setMcpServerName(item.getMcpServerName());
                    view.setUsable(true);
                    return view;
                }).toList();
    }

    private List<AgentDelegationVO> toReleaseSubagentViews(AgentReleaseSnapshotBO snapshot) {
        if (snapshot.getSubagents() == null) {
            return List.of();
        }
        return snapshot.getSubagents().stream().map(sub -> {
            AgentDelegationVO view = new AgentDelegationVO();
            view.setSubagentId(ConfigRules.text(sub.getAgentId()));
            view.setSubagentCode(sub.getAgentCode());
            view.setSubagentName(sub.getAgentName());
            view.setDisplayAlias(sub.getDisplayAlias());
            view.setDelegationName(sub.getDelegationName());
            view.setDelegationDescription(sub.getDelegationDescription());
            view.setSubagentDescription(sub.getDescription());
            int count = snapshot.getTools() == null ? 0 : (int) snapshot.getTools().stream()
                    .filter(t -> Objects.equals(t.getOwnerAgentId(), sub.getAgentId())).count();
            view.setToolCount(count);
            view.setUsable(true);
            return view;
        }).toList();
    }

    private String snapshotModelName(Map<String, Object> modelSnapshot, Long modelId) {
        if (modelSnapshot != null && modelSnapshot.get("modelName") != null) {
            return String.valueOf(modelSnapshot.get("modelName"));
        }
        return modelId == null ? null : modelConfigService.modelNameOf(modelId);
    }

    private AgentSkillBindingVO toSkillBindingView(AgentSkillBindingBO binding) {
        AgentSkillBindingVO view = new AgentSkillBindingVO();
        view.setSkillId(ConfigRules.text(binding.getSkillId()));
        view.setSkillCode(binding.getSkillCode());
        view.setTitle(binding.getTitle());
        view.setDescription(binding.getDescription());
        view.setVersionNo(binding.getVersionNo());
        view.setUsable(binding.isUsable());
        view.setUnusableReason(binding.getUnusableReason());
        return view;
    }

    private AgentKnowledgeBindingVO toKnowledgeBindingView(AgentKnowledgeBindingBO binding) {
        AgentKnowledgeBindingVO view = new AgentKnowledgeBindingVO();
        view.setKnowledgeId(ConfigRules.text(binding.getKnowledgeId()));
        view.setKnowledgeCode(binding.getKnowledgeCode());
        view.setKnowledgeName(binding.getKnowledgeName());
        view.setStatus(binding.getStatus());
        view.setReadiness(binding.getReadiness());
        view.setMaxResults(binding.getMaxResults());
        view.setUsable(binding.getUsable());
        view.setUnusableReason(binding.getUnusableReason());
        return view;
    }

    private void validateSkillCandidates(Long tenantId, List<Long> skillIds) {
        if (skillIds.isEmpty()) {
            return;
        }
        long effectiveTenantId = tenantId == null ? 100001L : tenantId;
        List<SkillPO> found = skillService.listActiveByIds(effectiveTenantId, skillIds);
        if (found.size() != skillIds.size()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "部分技能不存在或不属于当前公司，请刷新后重新选择");
        }
        for (SkillPO skill : found) {
            if (skill.getStatus() != ConfigStatus.ENABLED || skill.getLatestReadiness() != ConfigReadiness.READY
                    || skill.getStorageKey() == null || skill.getStorageKey().isBlank()) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "技能「" + skill.getTitle() + "」未启用或技能包未就绪");
            }
        }
    }

    private String resolveSystemPrompt(PromptMode promptMode, PromptSectionsBO sections, String rawMarkdown) {
        if (promptMode == PromptMode.MARKDOWN) {
            return trimToEmpty(rawMarkdown);
        }
        return PromptSectionRules.assemble(sections);
    }

    private ConfigReadiness evaluateReadiness(AgentType type, String description,
                                                PromptMode promptMode, PromptSectionsBO sections,
                                                String systemPrompt) {
        if (promptMode == PromptMode.MARKDOWN) {
            if (systemPrompt == null || systemPrompt.isBlank()) {
                return ConfigReadiness.INCOMPLETE;
            }
        } else if (!PromptSectionRules.isReady(sections)) {
            return ConfigReadiness.INCOMPLETE;
        }
        if (type == AgentType.SUB_AGENT && description.isBlank()) {
            return ConfigReadiness.INCOMPLETE;
        }
        return ConfigReadiness.READY;
    }

    private Long resolveSelectedModelId(String modelIdText) {
        if (modelIdText == null || modelIdText.isBlank()) {
            return null;
        }
        long modelId = ConfigRules.parseId(modelIdText, "模型ID");
        modelConfigService.resolveById(modelId);
        return modelId;
    }

    private AgentPublishDependencyVO dependencyNode(String kind, Long resourceId, String name,
                                                    Integer versionNo, String displayAlias, String scope) {
        AgentPublishDependencyVO node = new AgentPublishDependencyVO();
        node.setResourceKind(kind);
        node.setResourceId(ConfigRules.text(resourceId));
        node.setResourceName(name);
        node.setVersionNo(versionNo);
        node.setDisplayAlias(displayAlias);
        node.setScope(scope);
        return node;
    }

    private void insertWithGeneratedCode(AgentPO agent) {
        String prefix = ConfigCodeGenerator.agentPrefix(agent.getAgentType());
        for (int attempt = 0; attempt < MAX_CODE_RETRIES; attempt++) {
            String latestCode = agents.selectMaxCodeByPrefix(prefix);
            agent.setAgentCode(ConfigCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                agents.insert(agent);
                return;
            } catch (DuplicateKeyException duplicated) {
                log.warn("自动生成Agent编码发生并发碰撞，准备递增重试，code={}", agent.getAgentCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成 Agent 编码失败，请重试");
    }

    private void requireNoActiveUsage(long agentId, String action) {
        List<String> owners = agents.selectUsages(agentId).stream()
                .filter(ConfigUsageBO::isActive)
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct().toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下启用的 Master 正在委派该子 Agent，无法" + action + "：" + String.join("、", owners));
        }
    }

    private void requireNoAnyUsage(long agentId) {
        List<String> owners = agents.selectUsages(agentId).stream()
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct().toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下 Master 仍引用该子 Agent，请先解除委派并重新发布后再删除：" + String.join("、", owners));
        }
    }

    private AgentConfigVO summary(long agentId) {
        List<AgentSummaryBO> summaries = agents.selectSummaries(agentId, TenantContextUtils.resolveQueryTenantId(null));
        if (summaries.isEmpty()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "Agent 不存在");
        }
        return converter.toView(summaries.get(0));
    }

    private AgentPO requireAgent(long agentId) {
        AgentPO agent = agents.selectOne(Wrappers.<AgentPO>lambdaQuery()
                .eq(AgentPO::getAgentId, agentId)
                .isNull(AgentPO::getDeletedAt));
        if (agent == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "Agent 不存在");
        }
        TenantContextUtils.assertReadable(agent.getTenantId());
        return agent;
    }

    private AgentReleasePO requireRelease(long agentId, long releaseId) {
        AgentReleasePO release = releases.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                .eq(AgentReleasePO::getMasterAgentId, agentId)
                .eq(AgentReleasePO::getReleaseId, releaseId));
        if (release == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "发布快照不存在");
        }
        return release;
    }

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException unreachable) {
            throw new IllegalStateException(unreachable);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
