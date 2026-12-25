package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.agent.ActiveMasterRuntime;
import com.agentsquad.squad.v2.agent.ChatAgentFactory;
import com.agentsquad.squad.v2.agent.mcp.McpClientFactory;
import com.agentsquad.squad.v2.agent.mcp.SharedMcpClientHandle;
import com.agentsquad.squad.v2.agent.tool.ConfiguredToolFactory;
import com.agentsquad.squad.v2.agent.tool.LazyMcpTool;
import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.config.properties.ChatAgentProperties;
import com.agentsquad.squad.v2.converter.ModelConfigConverter;
import com.agentsquad.squad.v2.enums.AgentBindingTargetType;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.ToolType;
import com.agentsquad.squad.v2.mapper.*;
import com.agentsquad.squad.v2.model.po.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.harness.agent.HarnessAgent;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 已发布 Master 运行时注册表
 * <p>
 * 负责将数据库中的 Master 发布定格快照（sq_cfg_agent_release）编译为可执行的 AgentScope HarnessAgent，
 * 并按 (agentCode, currentReleaseId) 缓存热实例；当 Master 发布新版本时自动热切换并释放旧连接句柄。
 */
@Slf4j
@Service
public class AgentRuntimeRegistry {
    private static final long DEFAULT_TENANT_ID = 100001L;

    private final ConcurrentMap<String, ActiveMasterRuntime> activeRuntimes = new ConcurrentHashMap<>();

    private final ConcurrentMap<Long, String> tenantModelVersions = new ConcurrentHashMap<>();

    @Resource
    private StringRedisTemplate redis;

    @Resource
    private AgentMapper agents;

    @Resource
    private AgentVersionMapper agentVersions;

    @Resource
    private AgentReleaseMapper releases;

    @Resource
    private AgentReleaseItemMapper releaseItems;

    @Resource
    private ToolConfigService toolConfigService;

    @Resource
    private ModelConfigService modelConfigService;

    @Resource
    private ConfiguredToolFactory configuredToolFactory;

    @Resource
    private McpClientFactory mcpClientFactory;

    @Resource
    private ChatAgentFactory chatAgentFactory;

    @Resource
    private ChatAgentProperties properties;

    @Resource
    private List<MiddlewareBase> chatTracingMiddlewares;

    @Resource
    private ObjectProvider<HarnessAgent> defaultChatAgent;

    /**
     * 解析企业当前唯一生效 Master 的运行时实例
     * <p>
     * 按企业维度缓存热实例：生效 Master 的 agentCode 或 releaseId 任一变化即热重建并释放旧 MCP 句柄，
     * 会话历史与工作区按企业键连续；企业尚未激活任何已发布 Master 时回退内置默认智能体。
     */
    public ActiveMasterRuntime resolveTenantActiveRuntime(long tenantId) {
        AgentPO master = findTenantActiveMaster(tenantId);
        if (master == null) {
            return defaultRuntime(tenantId);
        }
        return resolveByTenantMaster(tenantId, master);
    }

    /**
     * 查询企业当前生效 Master 的展示名称（供对话目录摘要展示）
     */
    public String activeDisplayName(long tenantId) {
        AgentPO master = findTenantActiveMaster(tenantId);
        if (master == null) {
            return properties.getAgentName();
        }
        ActiveMasterRuntime cached = activeRuntimes.get("tenant:" + tenantId);
        if (cached != null && Objects.equals(cached.getAgentCode(), master.getAgentCode())
                && Objects.equals(cached.getReleaseId(), master.getCurrentReleaseId())) {
            return cached.getDisplayName();
        }
        return isBlank(master.getDisplayAlias()) ? master.getAgentName() : master.getDisplayAlias().trim();
    }

    /**
     * 查询企业当前生效 Master 的逻辑编码（仅用于建档记录，不触发运行时编译；无生效配置时回退默认标识）
     */
    public String activeAgentCode(long tenantId) {
        AgentPO master = findTenantActiveMaster(tenantId);
        return master != null ? master.getAgentCode() : properties.getAgentId();
    }

    @PreDestroy
    public void shutdown() {
        for (ActiveMasterRuntime runtime : activeRuntimes.values()) {
            runtime.close();
        }
        activeRuntimes.clear();
    }

    /**
     * 监听企业模型变更事件，在事务提交后立即驱逐对应企业运行时缓存，确保下一轮对话按最新模型参数热重建
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTenantModelChanged(TenantModelChangedEvent event) {
        if (event == null || event.getTenantId() == null) {
            return;
        }
        evictTenantRuntime(event.getTenantId(), event.getReason());
    }

    /**
     * 主动驱逐指定企业的运行时缓存并释放旧 MCP 句柄
     */
    public synchronized void evictTenantRuntime(long tenantId, String reason) {
        ActiveMasterRuntime retired = activeRuntimes.remove("tenant:" + tenantId);
        if (retired != null) {
            retired.close();
            log.info("企业运行时缓存已热驱逐，tenantId={}，reason={}，retiredAgent={}",
                    tenantId, reason, retired.getAgentCode());
        }
    }

    private AgentPO findTenantActiveMaster(long tenantId) {
        return agents.selectOne(Wrappers.<AgentPO>lambdaQuery()
                .eq(AgentPO::getTenantId, tenantId)
                .eq(AgentPO::getIsActiveForTenant, true)
                .eq(AgentPO::getStatus, ConfigStatus.ENABLED.name())
                .isNotNull(AgentPO::getCurrentReleaseId)
                .isNull(AgentPO::getDeletedAt));
    }

    private ActiveMasterRuntime defaultRuntime(long tenantId) {
        HarnessAgent fallback = defaultChatAgent.getIfAvailable();
        if (fallback == null) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "默认聊天智能体未启用");
        }
        return new ActiveMasterRuntime(
                properties.getAgentId(),
                properties.getAgentName(),
                properties.getAgentName(),
                "系统内置默认主智能体",
                null,
                null,
                true,
                true,
                fallback,
                List.of(),
                Map.of(),
                modelConfigService.resolveDefaultModelOrNull(tenantId));
    }

    private synchronized ActiveMasterRuntime resolveByTenantMaster(long tenantId, AgentPO master) {
        String cacheKey = "tenant:" + tenantId;
        String liveModelVersion = currentModelVersion(tenantId);
        ActiveMasterRuntime cached = activeRuntimes.get(cacheKey);
        if (cached != null && Objects.equals(cached.getAgentCode(), master.getAgentCode())
                && Objects.equals(cached.getReleaseId(), master.getCurrentReleaseId())
                && Objects.equals(tenantModelVersions.get(tenantId), liveModelVersion)) {
            return cached;
        }

        ActiveMasterRuntime fresh = buildRuntime(master, tenantId);
        ActiveMasterRuntime retired = activeRuntimes.put(cacheKey, fresh);
        tenantModelVersions.put(tenantId, liveModelVersion);
        if (retired != null) {
            retired.close();
        }
        return fresh;
    }

    private String currentModelVersion(long tenantId) {
        if (redis == null) {
            return "0";
        }
        try {
            String value = redis.opsForValue().get(RuntimeModelCacheInvalidationService.KEY_PREFIX + tenantId);
            return value == null ? "0" : value;
        } catch (RuntimeException exception) {
            log.warn("读取运行时模型版本键失败，回退本地缓存，tenantId={}", tenantId, exception);
            return tenantModelVersions.getOrDefault(tenantId, "0");
        }
    }

    private ActiveMasterRuntime buildRuntime(AgentPO master, long tenantId) {
        CompiledMasterReleaseBO compiled = compileRelease(master, master.getCurrentReleaseId());
        HarnessAgent builtAgent = chatAgentFactory.createFromRelease(properties, compiled, chatTracingMiddlewares, tenantId);
        boolean standalone = compiled.getDirectTools().isEmpty() && compiled.getSubagents().isEmpty();

        ActiveMasterRuntime fresh = new ActiveMasterRuntime(
                master.getAgentCode(),
                master.getAgentName(),
                compiled.getDisplayName(),
                compiled.getDescription(),
                compiled.getReleaseId(),
                compiled.getReleaseNo(),
                standalone,
                false,
                builtAgent,
                compiled.getMcpHandles(),
                compiled.getActivityAliases(),
                compiled.getModelSpec());
        log.info("Master发布快照运行时已装载，tenantId={}，agentCode={}，releaseNo={}，standalone={}，直接工具={}，子Agent={}",
                tenantId, master.getAgentCode(), compiled.getReleaseNo(), standalone,
                compiled.getDirectTools().size(), compiled.getSubagents().size());
        return fresh;
    }

    private static long tenantIdOf(AgentPO master) {
        return master.getTenantId() == null ? DEFAULT_TENANT_ID : master.getTenantId();
    }

    private CompiledMasterReleaseBO compileRelease(AgentPO master, long releaseId) {
        AgentReleasePO release = releases.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                .eq(AgentReleasePO::getMasterAgentId, master.getAgentId())
                .eq(AgentReleasePO::getReleaseId, releaseId));
        if (release == null) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "Master 生效发布快照缺失");
        }

        AgentVersionPO masterVersion = agentVersions.selectOne(Wrappers.<AgentVersionPO>lambdaQuery()
                .eq(AgentVersionPO::getAgentId, master.getAgentId())
                .eq(AgentVersionPO::getAgentVersionId, release.getMasterVersionId()));
        if (masterVersion == null) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "Master 定格配置版本缺失");
        }

        List<AgentReleaseItemPO> frozenItems = releaseItems.selectList(Wrappers.<AgentReleaseItemPO>lambdaQuery()
                .eq(AgentReleaseItemPO::getReleaseId, releaseId)
                .orderByAsc(AgentReleaseItemPO::getSortNo)
                .orderByAsc(AgentReleaseItemPO::getId));
        List<AgentReleaseItemPO> frozenTools = new ArrayList<>();
        List<AgentReleaseItemPO> frozenSkills = new ArrayList<>();
        List<AgentReleaseItemPO> frozenSubs = new ArrayList<>();
        for (AgentReleaseItemPO item : frozenItems) {
            if (item.getTargetType() == AgentBindingTargetType.TOOL) {
                frozenTools.add(item);
            } else if (item.getTargetType() == AgentBindingTargetType.SKILL) {
                frozenSkills.add(item);
            } else if (item.getTargetType() == AgentBindingTargetType.SUB_AGENT) {
                frozenSubs.add(item);
            }
        }

        Map<Long, SharedMcpClientHandle> mcpHandleByVersion = new LinkedHashMap<>();
        Map<String, String> aliases = new LinkedHashMap<>();
        Map<Long, List<AgentTool>> toolsByOwnerAgent = new LinkedHashMap<>();
        Map<Long, List<CompiledSkillSpecBO>> skillsByOwnerAgent = new LinkedHashMap<>();

        for (AgentReleaseItemPO row : frozenSkills) {
            CompiledSkillSpecBO spec = new CompiledSkillSpecBO();
            spec.setSkillId(row.getTargetId());
            spec.setSkillVersionId(row.getTargetVersionId());
            spec.setSkillCode(row.getBindingName());
            spec.setTitle(row.getTargetName());
            spec.setDescription(snapshotString(row.getSnapshotJson(), "description"));
            String entryFile = snapshotString(row.getSnapshotJson(), "entryFile");
            spec.setEntryFile(isBlank(entryFile) ? "SKILL.md" : entryFile);
            skillsByOwnerAgent.computeIfAbsent(row.getOwnerAgentId(), ignored -> new ArrayList<>()).add(spec);
        }

        for (AgentReleaseItemPO row : frozenTools) {
            ToolDefinitionBO definition = toolConfigService.releaseDefinition(
                    row.getTargetId(), row.getTargetVersionId(), row.getSecondaryTargetId(), row.getSecondaryTargetVersionId());
            AgentTool executableTool;
            if (definition.getToolType() == ToolType.MCP && row.getSecondaryTargetVersionId() != null) {
                SharedMcpClientHandle handle = mcpHandleByVersion.computeIfAbsent(
                        row.getSecondaryTargetVersionId(),
                        ignored -> new SharedMcpClientHandle(mcpClientFactory, definition.getMcpConnection()));
                executableTool = new LazyMcpTool(definition, configuredToolFactory, handle);
            } else {
                executableTool = configuredToolFactory.create(definition);
            }

            toolsByOwnerAgent.computeIfAbsent(row.getOwnerAgentId(), ignored -> new ArrayList<>()).add(executableTool);
            String alias = isBlank(row.getDisplayAlias()) ? row.getTargetName() : row.getDisplayAlias().trim();
            aliases.putIfAbsent(definition.getExposedName(), alias);
        }

        long tenantId = tenantIdOf(master);
        List<CompiledSubagentSpecBO> subSpecs = compileSubagents(frozenSubs, toolsByOwnerAgent, skillsByOwnerAgent, aliases, tenantId);

        CompiledMasterReleaseBO result = new CompiledMasterReleaseBO();
        result.setAgentId(master.getAgentId());
        result.setAgentCode(master.getAgentCode());
        result.setAgentName(release.getMasterName());
        result.setDisplayName(isBlank(release.getMasterDisplayAlias())
                ? release.getMasterName()
                : release.getMasterDisplayAlias().trim());
        result.setDescription(masterVersion.getDescription() == null ? "" : masterVersion.getDescription());
        result.setReleaseId(release.getReleaseId());
        result.setReleaseNo(release.getReleaseNo());
        result.setSystemPrompt(masterVersion.getSystemPrompt());
        result.setMaxIters(masterVersion.getMaxIters());
        // 优先加载模型管理中的最新启用配置（支持改密钥/参数或切默认模型后即时热生效），不可用时回退发布快照
        ResolvedModelSpecBO defaultModelSpec = modelConfigService == null
                ? null
                : modelConfigService.resolveDefaultModelOrNull(tenantId);
        result.setModelSpec(resolveRuntimeModelSpec(release.getModelSnapshot(), tenantId, defaultModelSpec));
        result.setDirectTools(toolsByOwnerAgent.getOrDefault(master.getAgentId(), List.of()));
        result.setDirectSkills(skillsByOwnerAgent.getOrDefault(master.getAgentId(), List.of()));
        result.setSubagents(subSpecs);
        result.setMcpHandles(new ArrayList<>(mcpHandleByVersion.values()));
        result.setActivityAliases(aliases);
        return result;
    }

    private List<CompiledSubagentSpecBO> compileSubagents(List<AgentReleaseItemPO> frozenSubs,
                                                          Map<Long, List<AgentTool>> toolsByOwnerAgent,
                                                          Map<Long, List<CompiledSkillSpecBO>> skillsByOwnerAgent,
                                                          Map<String, String> aliases,
                                                          long tenantId) {
        List<CompiledSubagentSpecBO> subSpecs = new ArrayList<>();
        for (AgentReleaseItemPO subRow : frozenSubs) {
            AgentVersionPO subVersion = agentVersions.selectOne(Wrappers.<AgentVersionPO>lambdaQuery()
                    .eq(AgentVersionPO::getAgentId, subRow.getTargetId())
                    .eq(AgentVersionPO::getAgentVersionId, subRow.getTargetVersionId()));
            if (subVersion == null) {
                throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "定格的子 Agent 配置版本缺失");
            }

            String delegationDesc = snapshotString(subRow.getSnapshotJson(), "delegationDescription");
            CompiledSubagentSpecBO spec = new CompiledSubagentSpecBO();
            spec.setSubagentId(subRow.getTargetId());
            spec.setDelegationName(subRow.getBindingName());
            spec.setDelegationDescription(isBlank(delegationDesc)
                    ? subVersion.getDescription()
                    : delegationDesc);
            String subAlias = isBlank(subRow.getDisplayAlias()) ? subRow.getTargetName() : subRow.getDisplayAlias().trim();
            spec.setDisplayAlias(subAlias);
            spec.setSystemPrompt(subVersion.getSystemPrompt());
            spec.setMaxIters(subVersion.getMaxIters());
            spec.setModelSpec(resolveRuntimeModelSpec(snapshotSubMap(subRow.getSnapshotJson(), "modelSnapshot"), tenantId, null));
            spec.setTools(toolsByOwnerAgent.getOrDefault(subRow.getTargetId(), List.of()));
            spec.setSkills(skillsByOwnerAgent.getOrDefault(subRow.getTargetId(), List.of()));
            subSpecs.add(spec);

            aliases.put(subRow.getBindingName(), subAlias);
        }
        return subSpecs;
    }

    private static String snapshotString(Map<String, Object> snapshot, String key) {
        if (snapshot == null) {
            return null;
        }
        Object value = snapshot.get(key);
        return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> snapshotSubMap(Map<String, Object> snapshot, String key) {
        if (snapshot == null) {
            return null;
        }
        Object value = snapshot.get(key);
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    /**
     * 解析运行时模型参数：优先读取关联模型的最新启用配置以支持热更新，不可用时回退发布快照或默认模型
     */
    private ResolvedModelSpecBO resolveRuntimeModelSpec(Map<String, Object> snapshot,
                                                        long tenantId,
                                                        ResolvedModelSpecBO fallbackSpec) {
        if (snapshot == null || snapshot.isEmpty()) {
            return fallbackSpec;
        }
        ResolvedModelSpecBO frozen = ModelConfigConverter.fromSnapshot(snapshot);
        if (frozen != null && frozen.getModelId() != null && modelConfigService != null) {
            ResolvedModelSpecBO live = modelConfigService.resolveLiveModelOrNull(frozen.getModelId(), tenantId);
            if (live != null) {
                return live;
            }
        }
        return frozen != null ? frozen : fallbackSpec;
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
