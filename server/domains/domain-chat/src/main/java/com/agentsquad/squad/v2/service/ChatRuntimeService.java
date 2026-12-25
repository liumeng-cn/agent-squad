package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.agent.ActiveMasterRuntime;
import com.agentsquad.squad.v2.agent.tracing.HttpTraceIdentity;
import com.agentsquad.squad.v2.agent.tracing.TraceNames;
import com.agentsquad.squad.v2.converter.ChatSessionProjector;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.model.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.model.po.ChatConvPO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.session.AgentSession;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 原生聊天会话访问
 * <p>
 * 以业务对话为入口：先按对话标识核对当前用户归属，再打开身份隔离的原生句柄；
 * 读取不启动执行，不领取执行租约。
 */
@Service
public class ChatRuntimeService {
    @Resource
    private ChatConvService chatConvService;

    @Resource
    private AgentRuntimeRegistry agentRuntimeRegistry;

    @Resource
    private ObjectProvider<ChatEventStreamService> chatEventStreamServiceProvider;

    public AgentSession open(String convId) {
        return open(convId, null);
    }

    /**
     * 携带本次交互标识打开原生句柄，供一次用户发送对应的 trace 命名使用。
     */
    public AgentSession open(String convId, String interactionId) {
        return openNative(chatConvService.require(convId), interactionId, true);
    }

    /**
     * 读取原生历史并填充业务目录摘要：优先复用活跃订阅的内存快照，未命中时再读库重放且不启动后台调度器。
     */
    public ChatSessionVO read(String convId) {
        ChatConvPO conv = chatConvService.require(convId);
        ChatEventStreamService streamService = chatEventStreamServiceProvider == null
                ? null : chatEventStreamServiceProvider.getIfAvailable();
        ChatSessionVO snapshot = streamService == null ? null : streamService.snapshotIfPresent(conv);
        if (snapshot == null) {
            snapshot = projector(conv).snapshot();
        }
        snapshot.setSummary(chatConvService.toSummaryView(conv));
        return snapshot;
    }

    /**
     * 核对对话归属供执行入口和 SSE 使用
     */
    public void verifyAccess(String convId) {
        chatConvService.require(convId);
    }

    /**
     * 在请求线程确认归属，供后台订阅固定身份使用。
     */
    ChatConvPO authorizeSubscription(String convId) {
        return chatConvService.require(convId);
    }

    /**
     * 为订阅链路建立投影器，建立时完成一次全量重放（纯读路径，不启动后台分发器）。
     */
    ChatSessionProjector projector(ChatConvPO conv) {
        return new ChatSessionProjector(openNative(conv, null, false).log(), conv.getSessionId(),
                chatConvService.resolveActivityAliases(conv));
    }

    private AgentSession openNative(ChatConvPO conv, String interactionId, boolean startDispatcher) {
        HarnessAgent agent = chatConvService.resolveAgent(conv);
        String traceName = TraceNames.of(agent.getName(), interactionId);
        var builder = RuntimeContext.builder()
                .userId(conv.getUserId().toString())
                .sessionId(conv.getSessionId())
                .put(ChatFileConstants.CONTEXT_TENANT_ID, conv.getTenantId())
                .put(ChatFileConstants.CONTEXT_MODEL_MULTIMODAL_PARAMS, resolveMultimodalParams(conv))
                .put(TraceNames.REQUEST_NAME_KEY, traceName);
        if (interactionId != null && !interactionId.isBlank()) {
            builder.put(TraceNames.INTERACTION_KEY, interactionId);
        }
        // HTTP 根 Span 仍在 recording，补齐与 Agent 子树一致的 v4 trace 级属性
        HttpTraceIdentity.bind(conv.getUserId().toString(), conv.getSessionId(), agent.getName(), interactionId);
        AgentSession session = agent.session(builder.build());
        // 仅执行/命令入口启动原生分发器，纯读与快照回放不启动 100ms 后台轮询
        if (startDispatcher) {
            session.start();
        }
        return session;
    }

    /**
     * 按企业生效运行时解析多模态参数，缺失时回退平台默认
     */
    private ModelMultimodalParamsBO resolveMultimodalParams(ChatConvPO conv) {
        ActiveMasterRuntime runtime = agentRuntimeRegistry.resolveTenantActiveRuntime(conv.getTenantId());
        if (runtime.getModelSpec() == null || runtime.getModelSpec().getMultimodalParamsJson() == null) {
            return ModelMultimodalParamsBO.defaults();
        }
        return runtime.getModelSpec().getMultimodalParamsJson();
    }
}
