package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.agent.tool.AskUserTool;
import com.agentsquad.squad.agent.tool.ConfiguredToolRunner;
import com.agentsquad.squad.agent.tool.builtin.BuiltinToolRegistry;
import com.agentsquad.squad.agent.tool.http.HttpToolTemplate;
import com.agentsquad.squad.converter.ToolConfigConverter;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ToolType;
import com.agentsquad.squad.mapper.ToolMapper;
import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.model.dto.ToolSaveDTO;
import com.agentsquad.squad.model.dto.ToolTestRunDTO;
import com.agentsquad.squad.model.po.ToolPO;
import com.agentsquad.squad.model.vo.*;
import com.agentsquad.squad.utils.ConfigCodeGenerator;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.utils.ToolSchemaRules;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工具配置管理
 * <p>
 * 单表维护内置、HTTP 与 MCP 三类工具配置、启停、逻辑删除与试运行；仅启用且就绪的工具可被 Agent 关联。
 */
@Slf4j
@Service
public class ToolConfigService {
    private static final String CONFLICT = "工具已被其他操作修改，请刷新后重试";

    private static final int MAX_CODE_RETRIES = 5;

    private static final Map<String, Object> EMPTY_SCHEMA = Map.of("type", "object", "properties", Map.of());

    @Resource
    private ToolMapper tools;

    @Resource
    private ToolConfigConverter converter;

    @Resource
    private McpServerConfigService mcpServers;

    @Resource
    private CredentialService credentials;

    @Resource
    private BuiltinToolRegistry builtinTools;

    @Resource
    private ConfiguredToolRunner toolRunner;

    /**
     * 查询工具列表
     */
    public List<ToolVO> list(Long tenantId) {
        return tools.selectSummaries(null, TenantContextUtils.resolveQueryTenantId(tenantId)).stream()
                .map(converter::toView).toList();
    }

    /**
     * 查询工具详情
     */
    public ToolDetailVO detail(long toolId) {
        ToolPO entity = requireTool(toolId);
        ToolDetailVO detail = new ToolDetailVO();
        detail.setTool(summary(toolId));
        ToolVersionVO latestView = toVersionView(entity);
        if (!TenantContextUtils.canWrite(entity.getTenantId()) && latestView.getHttpSpec() != null) {
            latestView.getHttpSpec().setCredentialRef("");
            latestView.getHttpSpec().setHeaders(List.of());
        }
        detail.setLatestVersion(latestView);
        detail.setVersions(List.of());
        detail.setUsages(tools.selectUsages(toolId).stream().map(converter::toView).toList());
        return detail;
    }

    /**
     * 新增工具
     */
    @Transactional
    public ToolDetailVO create(ToolSaveDTO request) {
        if (request.getToolType() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "新增工具必须指定工具类型");
        }
        if (request.getToolType() == ToolType.BUILTIN) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "系统内部工具由平台自动托管，不支持手动新建");
        }
        long actorId = ConfigRules.actor();
        ToolPO tool = new ToolPO();
        tool.setToolId(IdWorker.getId());
        tool.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        tool.setToolName(request.getToolName().trim());
        tool.setDisplayAlias(trimToEmpty(request.getDisplayAlias()));
        tool.setToolType(request.getToolType());
        tool.setIsInternal(request.getToolType() == ToolType.BUILTIN);
        tool.setStatus(ConfigStatus.ENABLED);
        applyConfigFields(tool, request.getToolType(), request, false);
        tool.setRevision(0L);
        tool.setCreatorId(actorId);
        tool.setLastUpdaterId(actorId);
        insertWithGeneratedCode(tool);

        log.info("工具已创建，toolId={}，code={}，type={}，readiness={}",
                tool.getToolId(), tool.getToolCode(), tool.getToolType(), tool.getReadiness());
        return detail(tool.getToolId());
    }

    /**
     * 保存工具改动（按修订号乐观锁原地更新）
     */
    @Transactional
    public ToolDetailVO save(long toolId, ToolSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        ToolPO existing = requireTool(toolId);
        TenantContextUtils.assertWritable(existing.getTenantId());

        ToolPO update = new ToolPO();
        update.setToolId(toolId);
        update.setToolName(request.getToolName().trim());
        update.setDisplayAlias(trimToEmpty(request.getDisplayAlias()));
        applyConfigFields(update, existing.getToolType(), request, false);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(tools.updateConfig(update), CONFLICT);

        log.info("工具配置已保存，toolId={}，readiness={}", toolId, update.getReadiness());
        return detail(toolId);
    }

    /**
     * 启用或停用工具
     */
    @Transactional
    public ToolVO changeStatus(long toolId, ConfigStatus status, long revision) {
        ToolPO existing = requireTool(toolId);
        TenantContextUtils.assertWritable(existing.getTenantId());

        ToolPO tool = new ToolPO();
        tool.setToolId(toolId);
        tool.setStatus(status);
        tool.setRevision(revision);
        tool.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(tools.updateStatus(tool), CONFLICT);
        if (status == ConfigStatus.DISABLED) {
            requireNoActiveUsage(toolId, "停用");
        }

        log.info("工具状态已更新，toolId={}，status={}", toolId, status);
        return summary(toolId);
    }

    /**
     * 逻辑删除工具
     */
    @Transactional
    public void delete(long toolId, long revision) {
        ToolPO existing = requireTool(toolId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        requireNoAnyUsage(toolId);

        ToolPO tool = new ToolPO();
        tool.setToolId(toolId);
        tool.setRevision(revision);
        tool.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(tools.softDelete(tool), CONFLICT);
        log.info("工具已逻辑删除，toolId={}", toolId);
    }

    /**
     * 试运行未保存的工具定义
     */
    public ToolTestRunVO testRun(ToolTestRunDTO request) {
        ToolPO temp = new ToolPO();
        temp.setToolType(request.getToolType());
        applyConfigFields(temp, request.getToolType(), request.getDefinition(), true);
        ToolDefinitionBO definition = definitionOf(temp);
        ToolRunResultBO result = toolRunner.run(definition, request.getArguments());
        return converter.toView(result);
    }

    /**
     * 列出可选的内置工具实现
     */
    public List<BuiltinToolOptionVO> builtinOptions() {
        return builtinTools.list().stream().map(converter::toView).toList();
    }

    /**
     * 列出可关联的可用工具（启用且就绪）
     */
    public List<ToolOptionVO> usableOptions() {
        return tools.selectUsableOptions().stream().map(converter::toView).toList();
    }

    /**
     * 按业务ID读取工具记录（供发布定格快照使用）
     */
    public ToolPO findActiveTool(long toolId) {
        return tools.selectOne(Wrappers.<ToolPO>lambdaQuery()
                .eq(ToolPO::getToolId, toolId)
                .isNull(ToolPO::getDeletedAt));
    }

    /**
     * 将发布快照中的工具条目还原为运行时可执行定义（按需解析凭据）
     */
    public ToolDefinitionBO definitionFromSnapshot(AgentReleaseSnapshotBO.ToolSnapshot snapshot) {
        ToolDefinitionBO definition = new ToolDefinitionBO();
        definition.setToolType(snapshot.getToolType());
        definition.setExposedName(snapshot.getExposedName());
        definition.setDescription(snapshot.getDescription());
        definition.setInputSchema(snapshot.getInputSchema());
        definition.setReadOnly(Boolean.TRUE.equals(snapshot.getReadOnly()));
        definition.setImplementationKey(snapshot.getImplementationKey());
        definition.setHttpSpec(snapshot.getHttpSpec());
        definition.setRemoteToolName(snapshot.getRemoteToolName());
        if (snapshot.getHttpSpec() != null) {
            definition.setCredential(credentials.resolve(snapshot.getHttpSpec().getCredentialRef()));
        }
        if (snapshot.getToolType() == ToolType.MCP && snapshot.getMcpServer() != null) {
            String clientName = snapshot.getMcpServer().getServerCode() != null
                    ? snapshot.getMcpServer().getServerCode()
                    : "MCP-" + snapshot.getMcpServerId();
            definition.setMcpConnection(mcpServers.resolveSnapshotConnection(clientName, snapshot.getMcpServer()));
            definition.setMcpServerLabel(snapshot.getMcpServerName());
        }
        return definition;
    }

    /**
     * 发布事务内复核工具仍处于启用且就绪状态
     */
    public void lockEnabledReady(long toolId) {
        if (tools.confirmEnabledReady(toolId) != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "依赖的工具已停用、删除或未就绪，请刷新后重试");
        }
    }

    private ToolVersionVO toVersionView(ToolPO tool) {
        ToolVersionVO view = converter.toView(tool);
        if (tool.getMcpServerId() != null) {
            view.setMcpServerName(mcpServers.serverName(tool.getMcpServerId()));
        }
        return view;
    }

    private void insertWithGeneratedCode(ToolPO tool) {
        String prefix = ConfigCodeGenerator.toolPrefix(tool.getToolType());
        for (int attempt = 0; attempt < MAX_CODE_RETRIES; attempt++) {
            String latestCode = tools.selectMaxCodeByPrefix(prefix);
            tool.setToolCode(ConfigCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                tools.insert(tool);
                return;
            } catch (DuplicateKeyException duplicated) {
                log.warn("自动生成工具编码发生并发碰撞，准备递增重试，code={}", tool.getToolCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成工具编码失败，请重试");
    }

    private void applyConfigFields(ToolPO tool, ToolType toolType, ToolSaveDTO request, boolean strict) {
        String exposedName = trimToEmpty(request.getExposedName());
        if (AskUserTool.NAME.equals(exposedName)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, AskUserTool.NAME + " 是平台保留的工具名，请使用其他名称");
        }
        String description = trimToEmpty(request.getDescription());
        Map<String, Object> schema = request.getInputSchema() == null ? EMPTY_SCHEMA : request.getInputSchema();
        Set<String> parameterNames = ToolSchemaRules.validate(schema);

        tool.setToolType(toolType);
        tool.setExposedName(exposedName);
        tool.setDescription(description);
        tool.setInputSchema(schema);
        tool.setReadOnly(request.isReadOnly());

        boolean implReady;
        if (toolType == ToolType.BUILTIN) {
            implReady = fillBuiltin(tool, request, strict);
        } else if (toolType == ToolType.HTTP) {
            implReady = fillHttp(tool, request, parameterNames, strict);
        } else {
            implReady = fillMcp(tool, request, strict);
        }

        if (strict) {
            if (exposedName.isBlank()) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "试运行前请填写模型工具名");
            }
            if (!implReady) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "工具实现配置不完整，无法试运行");
            }
        }

        boolean ready = !exposedName.isBlank() && !description.isBlank() && implReady;
        tool.setReadiness(ready ? ConfigReadiness.READY : ConfigReadiness.INCOMPLETE);
    }

    private boolean fillBuiltin(ToolPO tool, ToolSaveDTO request, boolean strict) {
        String key = blankToNull(request.getImplementationKey());
        if (key == null) {
            if (strict) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "请选择有效的内置实现");
            }
            return false;
        }
        BuiltinToolBO builtin = builtinTools.find(key);
        if (builtin == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "内置实现 " + key + " 无效");
        }
        tool.setImplementationKey(builtin.getImplementationKey());
        tool.setInputSchema(builtin.getInputSchema());
        tool.setReadOnly(builtin.isReadOnly());
        return true;
    }

    private boolean fillHttp(ToolPO tool, ToolSaveDTO request, Set<String> parameterNames, boolean strict) {
        if (parameterNames.contains(HttpToolTemplate.CREDENTIAL)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "参数名 credential 保留给凭据占位符，请改用其他名称");
        }
        if (request.getHttpSpec() == null) {
            if (strict) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "HTTP 工具须配置请求模板");
            }
            return false;
        }

        HttpToolSpecBO spec = converter.toSpec(request.getHttpSpec());
        spec.setUrl(trimToEmpty(spec.getUrl()));
        spec.setBodyTemplate(blankToNull(spec.getBodyTemplate()));
        spec.setCredentialRef(blankToNull(spec.getCredentialRef()));
        spec.setResultPointer(blankToNull(spec.getResultPointer()));
        if (spec.getCredentialRef() != null) {
            credentials.requireConfigured(spec.getCredentialRef());
        }
        tool.setHttpSpec(spec);

        if (spec.getMethod() == null || spec.getUrl().isBlank()) {
            if (strict) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "HTTP 工具须填写请求方法和地址");
            }
            return false;
        }

        List<String> errors = HttpToolTemplate.validate(spec, parameterNames);
        if (!errors.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, String.join("；", errors));
        }
        return true;
    }

    private boolean fillMcp(ToolPO tool, ToolSaveDTO request, boolean strict) {
        String mcpServerIdText = blankToNull(request.getMcpServerId());
        String remoteToolName = blankToNull(request.getRemoteToolName());
        if (mcpServerIdText != null) {
            long mcpServerId = ConfigRules.parseId(mcpServerIdText, "MCP 服务ID");
            mcpServers.requireUsableServer(mcpServerId);
            tool.setMcpServerId(mcpServerId);
        }
        tool.setRemoteToolName(remoteToolName);

        boolean complete = tool.getMcpServerId() != null && remoteToolName != null;
        if (strict && !complete) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "MCP 工具须选择服务与远程工具");
        }
        return complete;
    }

    private ToolDefinitionBO definitionOf(ToolPO tool) {
        ToolDefinitionBO definition = new ToolDefinitionBO();
        definition.setToolType(tool.getToolType());
        definition.setExposedName(tool.getExposedName());
        definition.setDescription(tool.getDescription());
        definition.setInputSchema(tool.getInputSchema());
        definition.setReadOnly(Boolean.TRUE.equals(tool.getReadOnly()));
        definition.setImplementationKey(tool.getImplementationKey());
        definition.setHttpSpec(tool.getHttpSpec());
        definition.setRemoteToolName(tool.getRemoteToolName());

        if (tool.getHttpSpec() != null) {
            definition.setCredential(credentials.resolve(tool.getHttpSpec().getCredentialRef()));
        }
        if (tool.getMcpServerId() != null) {
            definition.setMcpConnection(mcpServers.usableConnection(tool.getMcpServerId()));
            definition.setMcpServerLabel(mcpServers.label(tool.getMcpServerId()));
        }
        return definition;
    }

    private void requireNoActiveUsage(long toolId, String action) {
        List<String> owners = tools.selectUsages(toolId).stream()
                .filter(ConfigUsageBO::isActive)
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下启用的 Agent 正在使用该工具，无法" + action + "：" + String.join("、", owners));
        }
    }

    private void requireNoAnyUsage(long toolId) {
        List<String> owners = tools.selectUsages(toolId).stream()
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下 Agent 仍引用该工具，请先调整关联并重新发布后再删除：" + String.join("、", owners));
        }
    }

    private ToolVO summary(long toolId) {
        List<ToolSummaryBO> summaries = tools.selectSummaries(toolId, TenantContextUtils.resolveQueryTenantId(null));
        if (summaries.isEmpty()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "工具不存在");
        }
        return converter.toView(summaries.get(0));
    }

    private ToolPO requireTool(long toolId) {
        ToolPO tool = tools.selectOne(Wrappers.<ToolPO>lambdaQuery()
                .eq(ToolPO::getToolId, toolId)
                .isNull(ToolPO::getDeletedAt));
        if (tool == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "工具不存在");
        }
        TenantContextUtils.assertReadable(tool.getTenantId());
        return tool;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
