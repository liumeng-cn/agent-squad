package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.agent.ActiveMasterRuntime;
import com.agentsquad.squad.agent.ChatAgentFactory;
import com.agentsquad.squad.agent.mcp.McpClientFactory;
import com.agentsquad.squad.agent.mcp.SharedMcpClientHandle;
import com.agentsquad.squad.agent.tool.ConfiguredToolFactory;
import com.agentsquad.squad.agent.tool.builtin.BuiltinToolRegistry;
import com.agentsquad.squad.agent.tool.LazyMcpTool;
import com.agentsquad.squad.config.properties.ChatAgentProperties;
import com.agentsquad.squad.converter.ModelConfigConverter;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ToolType;
import com.agentsquad.squad.mapper.AgentMapper;
import com.agentsquad.squad.mapper.AgentReleaseMapper;
import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.model.po.AgentPO;
import com.agentsquad.squad.model.po.AgentReleasePO;
import com.agentsquad.squad.utils.TenantContextUtils;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 已发布 Master 运行时注册表
 * <p>
 * 单次读取 {@code sq_cfg_agent_release.snapshot_json} 编译完整 AgentScope HarnessAgent，
 * 按企业维度独立加锁缓存热实例，避免跨租户阻塞。
 */
@Slf4j
@Service
public class AgentRuntimeRegistry {
    private static final long DEFAULT_TENANT_ID = 100001L;

    private final ConcurrentMap<String, ActiveMasterRuntime> activeRuntimes = new ConcurrentHashMap<>();

    private final ConcurrentMap<Long, String> tenantModelVersions = new ConcurrentHashMap<>();

    private final ConcurrentMap<Long, Object> tenantLocks = new ConcurrentHashMap<>();

    @Resource
    private StringRedisTemplate redis;

    @Resource
    private AgentMapper agents;

    @Resource
    private AgentReleaseMapper releases;

    @Resource
    private ToolConfigService toolConfigService;

    @Resource
    private ModelConfigService modelConfigService;

    @Resource
    private ConfiguredToolFactory configuredToolFactory;

    @Resource
    private BuiltinToolRegistry builtinToolRegistry;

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

    public ActiveMasterRuntime resolveTenantActiveRuntime(long tenantId) {
        AgentPO master = resolveEffectiveMaster(tenantId);
        if (master == null) {
            return defaultRuntime(tenantId);
        }
        return resolveByTenantMaster(tenantId, master);
    }

    public String activeDisplayName(long tenantId) {
        AgentPO master = resolveEffectiveMaster(tenantId);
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

    public String activeAgentCode(long tenantId) {
        AgentPO master = resolveEffectiveMaster(tenantId);
        return master != null ? master.getAgentCode() : properties.getAgentId();
    }

    @PreDestroy
    public void shutdown() {
        for (ActiveMasterRuntime runtime : activeRuntimes.values()) {
            runtime.close();
        }
        activeRuntimes.clear();
    }

    public void evictTenantRuntime(long tenantId, String reason) {
        Object lock = tenantLocks.computeIfAbsent(tenantId, ignored -> new Object());
        synchronized (lock) {
            ActiveMasterRuntime retired = activeRuntimes.remove("tenant:" + tenantId);
            if (retired != null) {
                retired.close();
                log.info("企业运行时缓存已热驱逐，tenantId={}，reason={}，retiredAgent={}",
                        tenantId, reason, retired.getAgentCode());
            }
        }
    }

    /**
     * 解析企业生效 Master：优先本企业已发布的生效 Master，未配置时回退平台共享默认 Master（tenant_id = 0）。
     */
    private AgentPO resolveEffectiveMaster(long tenantId) {
        AgentPO own = findTenantActiveMaster(tenantId);
        if (own != null || tenantId == TenantContextUtils.PLATFORM_SHARED_TENANT_ID) {
            return own;
        }
        return findTenantActiveMaster(TenantContextUtils.PLATFORM_SHARED_TENANT_ID);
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

    private ActiveMasterRuntime resolveByTenantMaster(long tenantId, AgentPO master) {
        String cacheKey = "tenant:" + tenantId;
        String liveModelVersion = currentModelVersion(tenantId);
        ActiveMasterRuntime cached = activeRuntimes.get(cacheKey);
        if (cached != null && Objects.equals(cached.getAgentCode(), master.getAgentCode())
                && Objects.equals(cached.getReleaseId(), master.getCurrentReleaseId())
                && Objects.equals(tenantModelVersions.get(tenantId), liveModelVersion)) {
            return cached;
        }

        Object lock = tenantLocks.computeIfAbsent(tenantId, ignored -> new Object());
        synchronized (lock) {
            cached = activeRuntimes.get(cacheKey);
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
    }

    private String currentModelVersion(long tenantId) {
        if (redis == null) {
            return "0:0";
        }
        try {
            String tenantVal = redis.opsForValue().get(RuntimeModelCacheInvalidationService.KEY_PREFIX + tenantId);
            String globalVal = redis.opsForValue().get(RuntimeModelCacheInvalidationService.GLOBAL_KEY);
            return (tenantVal == null ? "0" : tenantVal) + ":" + (globalVal == null ? "0" : globalVal);
        } catch (RuntimeException exception) {
            log.warn("读取运行时模型版本键失败，回退本地缓存，tenantId={}", tenantId, exception);
            return tenantModelVersions.getOrDefault(tenantId, "0:0");
        }
    }

    private ActiveMasterRuntime buildRuntime(AgentPO master, long tenantId) {
        CompiledMasterReleaseBO compiled = compileRelease(master, master.getCurrentReleaseId(), tenantId);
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

    /**
     * 自动注入知识检索工具
     *
     * 知识检索是平台内置能力，随运行时自动可用，不要求业务方额外创建工具配置。
     */
    private void registerBuiltinKnowledgeTool(long ownerAgentId, Map<Long, List<AgentTool>> toolsByOwnerAgent) {
        List<AgentTool> tools = toolsByOwnerAgent.computeIfAbsent(ownerAgentId, ignored -> new ArrayList<>());
        if (tools.stream().anyMatch(tool -> Objects.equals(tool.getName(), "knowledge_search"))) {
            return;
        }
        BuiltinToolBO builtin = builtinToolRegistry.find("knowledge_search");
        if (builtin == null) {
            return;
        }
        ToolDefinitionBO definition = new ToolDefinitionBO();
        definition.setToolType(ToolType.BUILTIN);
        definition.setExposedName(builtin.getExposedName());
        definition.setDescription(builtin.getDescription());
        definition.setInputSchema(builtin.getInputSchema());
        definition.setReadOnly(builtin.isReadOnly());
        definition.setImplementationKey(builtin.getImplementationKey());
        tools.add(configuredToolFactory.create(definition));
    }

    private CompiledMasterReleaseBO compileRelease(AgentPO master, long releaseId, long runtimeTenantId) {
        AgentReleasePO release = releases.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                .eq(AgentReleasePO::getMasterAgentId, master.getAgentId())
                .eq(AgentReleasePO::getReleaseId, releaseId));
        if (release == null || release.getSnapshotJson() == null || release.getSnapshotJson().getMaster() == null) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "Master 生效发布快照缺失，请重新发布");
        }

        AgentReleaseSnapshotBO snapshot = release.getSnapshotJson();
        AgentReleaseSnapshotBO.MasterSnapshot masterSnap = snapshot.getMaster();

        Map<Long, SharedMcpClientHandle> mcpHandleByServer = new LinkedHashMap<>();
        Map<String, String> aliases = new LinkedHashMap<>();
        Map<Long, List<AgentTool>> toolsByOwnerAgent = new LinkedHashMap<>();
        Map<Long, List<CompiledSkillSpecBO>> skillsByOwnerAgent = new LinkedHashMap<>();

        if (snapshot.getSkills() != null) {
            for (AgentReleaseSnapshotBO.SkillSnapshot row : snapshot.getSkills()) {
                CompiledSkillSpecBO spec = new CompiledSkillSpecBO();
                spec.setSkillId(row.getSkillId());
                spec.setStorageKey(row.getStorageKey());
                spec.setSkillCode(row.getSkillCode());
                spec.setTitle(row.getTitle());
                spec.setDescription(row.getDescription());
                spec.setEntryFile(isBlank(row.getEntryFile()) ? "SKILL.md" : row.getEntryFile());
                skillsByOwnerAgent.computeIfAbsent(row.getOwnerAgentId(), ignored -> new ArrayList<>()).add(spec);
            }
        }

        if (snapshot.getTools() != null) {
            for (AgentReleaseSnapshotBO.ToolSnapshot row : snapshot.getTools()) {
                ToolDefinitionBO definition = toolConfigService.definitionFromSnapshot(row);
                AgentTool executableTool;
                if (definition.getToolType() == ToolType.MCP && row.getMcpServerId() != null) {
                    SharedMcpClientHandle handle = mcpHandleByServer.computeIfAbsent(
                            row.getMcpServerId(),
                            ignored -> new SharedMcpClientHandle(mcpClientFactory, definition.getMcpConnection()));
                    executableTool = new LazyMcpTool(definition, configuredToolFactory, handle);
                } else {
                    executableTool = configuredToolFactory.create(definition);
                }
                toolsByOwnerAgent.computeIfAbsent(row.getOwnerAgentId(), ignored -> new ArrayList<>()).add(executableTool);
                String alias = isBlank(row.getDisplayAlias()) ? row.getToolName() : row.getDisplayAlias().trim();
                aliases.putIfAbsent(definition.getExposedName(), alias);
            }
        }

        long tenantId = runtimeTenantId > 0 ? runtimeTenantId : DEFAULT_TENANT_ID;
        // 发布关系限定检索权限；无关联的Agent不获得全租户检索能力。
        if (snapshot.getKnowledges() != null) {
            Map<Long, List<AgentReleaseKnowledgeBO>> scopes = new LinkedHashMap<>();
            for (AgentReleaseKnowledgeBO row : snapshot.getKnowledges()) {
                scopes.computeIfAbsent(row.getOwnerAgentId(), ignored -> new ArrayList<>()).add(row);
            }
            for (Map.Entry<Long, List<AgentReleaseKnowledgeBO>> entry : scopes.entrySet()) {
                List<AgentTool> ownerTools = toolsByOwnerAgent.computeIfAbsent(entry.getKey(), ignored -> new ArrayList<>());
                ownerTools.removeIf(tool -> Objects.equals(tool.getName(), "knowledge_search")
                        || Objects.equals(tool.getName(), "knowledge_outline")
                        || Objects.equals(tool.getName(), "knowledge_read_doc")
                        || Objects.equals(tool.getName(), "knowledge_query_relations"));
                ownerTools.addAll(builtinToolRegistry.createKnowledgeTools(tenantId, entry.getValue()));
            }
            aliases.putIfAbsent("knowledge_search", "知识检索");
            aliases.putIfAbsent("knowledge_outline", "知识导航");
            aliases.putIfAbsent("knowledge_read_doc", "文档阅读");
            aliases.putIfAbsent("knowledge_query_relations", "实体关系查询");
        }
        List<CompiledSubagentSpecBO> subSpecs = new ArrayList<>();
        if (snapshot.getSubagents() != null) {
            for (AgentReleaseSnapshotBO.SubagentSnapshot sub : snapshot.getSubagents()) {
                CompiledSubagentSpecBO spec = new CompiledSubagentSpecBO();
                spec.setSubagentId(sub.getAgentId());
                spec.setDelegationName(sub.getDelegationName());
                spec.setDelegationDescription(isBlank(sub.getDelegationDescription())
                        ? sub.getDescription() : sub.getDelegationDescription());
                String subAlias = isBlank(sub.getDisplayAlias()) ? sub.getAgentName() : sub.getDisplayAlias().trim();
                spec.setDisplayAlias(subAlias);
                spec.setSystemPrompt(sub.getSystemPrompt());
                spec.setMaxIters(sub.getMaxIters());
                spec.setModelSpec(resolveRuntimeModelSpec(sub.getModelSnapshot(), tenantId, null));
                spec.setTools(toolsByOwnerAgent.getOrDefault(sub.getAgentId(), List.of()));
                spec.setSkills(skillsByOwnerAgent.getOrDefault(sub.getAgentId(), List.of()));
                subSpecs.add(spec);
                aliases.put(sub.getDelegationName(), subAlias);
            }
        }

        CompiledMasterReleaseBO result = new CompiledMasterReleaseBO();
        result.setAgentId(master.getAgentId());
        result.setAgentCode(master.getAgentCode());
        result.setAgentName(release.getMasterName());
        result.setDisplayName(isBlank(release.getMasterDisplayAlias())
                ? release.getMasterName() : release.getMasterDisplayAlias().trim());
        result.setDescription(masterSnap.getDescription() == null ? "" : masterSnap.getDescription());
        result.setReleaseId(release.getReleaseId());
        result.setReleaseNo(release.getReleaseNo());
        result.setSystemPrompt(masterSnap.getSystemPrompt());
        result.setMaxIters(masterSnap.getMaxIters());
        ResolvedModelSpecBO defaultModelSpec = resolveTenantOrPlatformDefaultModel(tenantId);
        result.setModelSpec(resolveRuntimeModelSpec(masterSnap.getModelSnapshot(), tenantId, defaultModelSpec));
        result.setDirectTools(toolsByOwnerAgent.getOrDefault(master.getAgentId(), List.of()));
        result.setDirectSkills(skillsByOwnerAgent.getOrDefault(master.getAgentId(), List.of()));
        result.setSubagents(subSpecs);
        result.setMcpHandles(new ArrayList<>(mcpHandleByServer.values()));
        result.setActivityAliases(aliases);
        return result;
    }

    private ResolvedModelSpecBO resolveTenantOrPlatformDefaultModel(long tenantId) {
        if (modelConfigService == null) {
            return null;
        }
        ResolvedModelSpecBO tenantDefault = modelConfigService.resolveDefaultModelOrNull(tenantId);
        if (tenantDefault != null || tenantId == DEFAULT_TENANT_ID) {
            return tenantDefault;
        }
        return modelConfigService.resolveDefaultModelOrNull(DEFAULT_TENANT_ID);
    }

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
