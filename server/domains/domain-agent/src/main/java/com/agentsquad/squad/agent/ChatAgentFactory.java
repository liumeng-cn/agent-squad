package com.agentsquad.squad.agent;

import com.agentsquad.squad.agent.tool.AskUserTool;
import com.agentsquad.squad.model.bo.CompiledMasterReleaseBO;
import com.agentsquad.squad.model.bo.CompiledSubagentSpecBO;
import com.agentsquad.squad.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.config.properties.ChatAgentProperties;
import com.agentsquad.squad.service.ModelConfigService;
import com.agentsquad.squad.service.SkillService;
import com.agentsquad.squad.utils.PromptSectionRules;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.jdbc.JdbcDistributedStore;
import io.agentscope.extensions.jdbc.dialect.AbstractJdbcDialect;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.bus.WorkspaceMessageBus;
import io.agentscope.harness.agent.filesystem.remote.RemoteFilesystem;
import io.agentscope.harness.agent.session.WorkspaceSessionLogStore;
import io.agentscope.harness.agent.subagent.SubagentDeclaration;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 聊天 Agent 工厂
 * <p>
 * 支持按静态默认配置或已发布的 Master 定格快照独立装配 HarnessAgent；
 * 当 Master 未配置任何子 Agent 时显式禁用子智能体工具组，保证零组件独立对话模式纯净运行。
 */
@Component
public class ChatAgentFactory {
    private static final int DEFAULT_SUB_MAX_ITERS = 16;

    private static final long DEFAULT_TENANT_ID = 100001L;

    private static final String ASK_USER_PROTOCOL = "\n【交互约束】始终优先遵循上方角色设定与核心目标。普通问答、闲聊或可直接回复的场景严禁调用 ask_user；"
            + "仅当执行明确任务时确实缺少关键业务参数或需要用户做重要决策/确认，才调用 ask_user（每次只问一个明确问题，收到回答后再继续）。";

    @Resource
    private DataSource dataSource;

    @Resource
    private ModelConfigService modelConfigService;

    @Resource
    private SkillService skillService;

    @Resource(name = "multimodalHydrationMiddleware")
    private MiddlewareBase multimodalHydrationMiddleware;

    @Resource
    private ObjectProvider<CommittedSessionEventPublisher> committedSessionEventPublisherProvider;

    /**
     * 创建内置默认主 Agent（兼容历史会话与无发布配置时的兜底运行）
     */
    public HarnessAgent create(ChatAgentProperties properties, List<SubagentDeclaration> subagents,
                               List<? extends MiddlewareBase> middlewares) {
        String agentId = properties.getAgentId();
        Model model = buildModel(resolveDefaultModelSafely(), properties);

        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new AskUserTool());

        var dialect = AbstractJdbcDialect.from(dataSource).autoCreateTable(false).build();
        var store = JdbcDistributedStore.create(dataSource, dialect);
        var journal = buildJournal(store);
        var workspace = buildWorkspace(store, agentId);

        Path workspacePath = Path.of(properties.getWorkspace());
        var bus = new WorkspaceMessageBus(workspace, "bus");

        HarnessAgent.Builder builder = HarnessAgent.builder()
                .agentId(agentId)
                .name(properties.getAgentName())
                .sysPrompt(PromptSectionRules.withPlatformBoundary(properties.getSystemPrompt()) + ASK_USER_PROTOCOL)
                .model(model)
                .toolkit(toolkit)
                .workspace(workspacePath)
                .abstractFilesystem(workspace)
                .sessionLogStore(new PublishingSessionLogStore(
                        new WorkspaceSessionLogStore(journal), committedSessionEventPublisherProvider))
                .messageBus(bus)
                .disableFilesystemTools()
                .disableShellTool()
                .disableWebTools()
                .disableDefaultWorkspaceSkills()
                .enableAgentTracingLog(false)
                .middlewares(withHydration(middlewares));

        if (subagents == null || subagents.isEmpty()) {
            builder.disableSubagents();
        } else {
            builder.subagents(subagents).disableDynamicSubagents();
        }
        return builder.build();
    }

    /**
     * 从已发布的 Master 定格快照按企业组装生产运行时 HarnessAgent
     * <p>
     * 工作区与逻辑标识统一使用 "tenant-企业ID" 键，与 agentCode 解耦：
     * 同一企业切换生效 Master 或升级新 Release 后，老会话历史与工作区文件完全连续；
     * 仅注入平台 ask_user 与本次快照定格的工具和子 Agent，不暴露未配置的外部工具。
     */
    public HarnessAgent createFromRelease(ChatAgentProperties properties,
                                          CompiledMasterReleaseBO release,
                                          List<? extends MiddlewareBase> middlewares,
                                          long tenantId) {
        String workspaceKey = "tenant-" + tenantId;
        ResolvedModelSpecBO masterModelSpec = release.getModelSpec() != null
                ? release.getModelSpec()
                : resolveDefaultModelSafely(tenantId);
        Model model = buildModel(masterModelSpec, properties);

        Toolkit masterToolkit = new Toolkit();
        masterToolkit.registerTool(new AskUserTool());
        for (AgentTool tool : release.getDirectTools()) {
            masterToolkit.registerAgentTool(tool);
        }

        var dialect = AbstractJdbcDialect.from(dataSource).autoCreateTable(false).build();
        var store = JdbcDistributedStore.create(dataSource, dialect);
        var journal = buildJournal(store);
        var workspace = buildWorkspace(store, workspaceKey);

        Path workspacePath = Path.of(properties.getWorkspace());
        var bus = new WorkspaceMessageBus(workspace, "bus");

        HarnessAgent.Builder builder = HarnessAgent.builder()
                .agentId(workspaceKey)
                .name(release.getDisplayName())
                .sysPrompt(PromptSectionRules.withPlatformBoundary(release.getSystemPrompt()) + ASK_USER_PROTOCOL)
                .model(model)
                .toolkit(masterToolkit)
                .workspace(workspacePath)
                .abstractFilesystem(workspace)
                .sessionLogStore(new PublishingSessionLogStore(
                        new WorkspaceSessionLogStore(journal), committedSessionEventPublisherProvider))
                .messageBus(bus)
                .disableFilesystemTools()
                .disableShellTool()
                .disableWebTools()
                .disableDefaultWorkspaceSkills()
                .enableAgentTracingLog(false)
                .middlewares(withHydration(middlewares));

        ReleaseSkillRepository masterSkills = new ReleaseSkillRepository(tenantId, release.getDirectSkills(), skillService);
        if (masterSkills.isEmpty()) {
            builder.disableDynamicSkills();
        } else {
            builder.skillRepository(masterSkills);
        }

        if (release.getMaxIters() != null && release.getMaxIters() > 0) {
            builder.maxIters(release.getMaxIters());
        }

        if (release.getSubagents().isEmpty()) {
            // Master 未挂载任何子 Agent 时彻底关闭子智能体工具组，纯净独立运行
            builder.disableSubagents();
        } else {
            builder.disableDynamicSubagents();
            for (CompiledSubagentSpecBO subSpec : release.getSubagents()) {
                Toolkit subToolkit = new Toolkit();
                for (AgentTool subTool : subSpec.getTools()) {
                    subToolkit.registerAgentTool(subTool);
                }
                String subName = subSpec.getDelegationName();
                String subDesc = subSpec.getDelegationDescription() == null ? "" : subSpec.getDelegationDescription();
                Model subModel = subSpec.getModelSpec() != null
                        ? buildModel(subSpec.getModelSpec(), properties)
                        : model;
                builder.subagentFactory(subName, subDesc, childSessionKey -> {
                    RemoteFilesystem childFs = new RemoteFilesystem(store.baseStore(), List.of(
                            "squad", "chat", "children-v1", workspaceKey,
                            Objects.requireNonNullElse(childSessionKey, "sub"), subName));
                    HarnessAgent.Builder subBuilder = HarnessAgent.builder()
                            .name(subName)
                            .description(subDesc)
                            .sysPrompt(PromptSectionRules.withPlatformBoundary(subSpec.getSystemPrompt()))
                            .model(subModel)
                            .toolkit(subToolkit.copy())
                            .workspace(workspacePath)
                            .abstractFilesystem(childFs)
                            .sessionLogStore(new WorkspaceSessionLogStore(childFs))
                            .maxIters(subSpec.getMaxIters() != null ? subSpec.getMaxIters() : DEFAULT_SUB_MAX_ITERS)
                            .disableFilesystemTools()
                            .disableShellTool()
                            .disableWebTools()
                            .disableDefaultWorkspaceSkills()
                            .disableSubagents()
                            .enableAgentTracingLog(false);
                    ReleaseSkillRepository subSkills = new ReleaseSkillRepository(tenantId, subSpec.getSkills(), skillService);
                    if (subSkills.isEmpty()) {
                        subBuilder.disableDynamicSkills();
                    } else {
                        subBuilder.skillRepository(subSkills);
                    }
                    return subBuilder.build();
                });
            }
        }
        return builder.build();
    }

    private ResolvedModelSpecBO resolveDefaultModelSafely() {
        return modelConfigService == null ? null : modelConfigService.resolveDefaultModelOrNull();
    }

    /**
     * 将多模态水合中间件前置到链路首位，保证进入模型前 squad-file 引用已解析为真实图片
     */
    private List<? extends MiddlewareBase> withHydration(List<? extends MiddlewareBase> middlewares) {
        List<MiddlewareBase> chained = new ArrayList<>(middlewares.size() + 1);
        chained.add(multimodalHydrationMiddleware);
        chained.addAll(middlewares);
        return chained;
    }

    private ResolvedModelSpecBO resolveDefaultModelSafely(long tenantId) {
        return modelConfigService == null ? null : modelConfigService.resolveDefaultModelOrNull(tenantId);
    }

    private Model buildModel(ResolvedModelSpecBO spec, ChatAgentProperties fallback) {
        if (spec == null || spec.getBaseUrl() == null || spec.getBaseUrl().isBlank()
                || spec.getModelIdentifier() == null || spec.getModelIdentifier().isBlank()) {
            return buildModel(fallback);
        }
        var options = GenerateOptions.builder();
        if (spec.getTemperature() != null) {
            options.temperature(spec.getTemperature().doubleValue());
        }
        if (spec.getMaxTokens() != null) {
            options.maxTokens(spec.getMaxTokens());
        }
        if (Boolean.TRUE.equals(spec.getEnableThinking())) {
            options.additionalBodyParam("thinking", Map.of("type", "enabled"));
        }
        String apiKey = (spec.getApiKey() == null || spec.getApiKey().isBlank())
                ? fallback.getApiKey()
                : spec.getApiKey();
        return OpenAIChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(spec.getBaseUrl())
                .modelName(spec.getModelIdentifier())
                .stream(true)
                .generateOptions(options.build())
                .build();
    }

    private Model buildModel(ChatAgentProperties properties) {
        var options = GenerateOptions.builder();
        if (properties.getSparkThinkingMode() != null) {
            options.additionalBodyParam("thinking",
                    Map.of("type", properties.getSparkThinkingMode().getValue()));
        }
        return OpenAIChatModel.builder()
                .apiKey(properties.getApiKey())
                .baseUrl(properties.getBaseUrl())
                .modelName(properties.getModelName())
                .stream(true)
                .generateOptions(options.build())
                .build();
    }

    private RemoteFilesystem buildJournal(JdbcDistributedStore store) {
        return new RemoteFilesystem(store.baseStore(), context -> List.of(
                "squad", "chat", "journal-v1", "users",
                Objects.requireNonNullElse(context.getUserId(), "")));
    }

    private RemoteFilesystem buildWorkspace(JdbcDistributedStore store, String agentKey) {
        return new RemoteFilesystem(store.baseStore(), context -> List.of(
                "squad", "chat", "workspace-v1",
                Objects.requireNonNullElse(context.getUserId(), ""),
                agentKey, Objects.requireNonNullElse(context.getSessionId(), "")));
    }
}
