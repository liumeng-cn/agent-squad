package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.agent.ActiveMasterRuntime;
import com.agentsquad.squad.v2.agent.tracing.HttpTraceIdentity;
import com.agentsquad.squad.v2.agent.tracing.TraceNames;
import com.agentsquad.squad.v2.model.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.converter.ChatSessionConverter;
import com.agentsquad.squad.v2.file.ChatFileConstants;
import com.agentsquad.squad.v2.model.po.ChatConvPO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.session.AgentSession;
import jakarta.annotation.Resource;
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
    private ChatSessionConverter converter;

    @Resource
    private ChatConvService convs;

    @Resource
    private AgentRuntimeRegistry runtimeRegistry;

    /**
     * 校验业务归属后打开原生句柄
     */
    public AgentSession open(String convId) {
        return openNative(convs.require(convId), null);
    }

    /**
     * 携带本次交互标识打开原生句柄，供一次用户发送对应的 trace 命名使用。
     */
    public AgentSession open(String convId, String interactionId) {
        return openNative(convs.require(convId), interactionId);
    }

    /**
     * 核对对话归属供执行入口和 SSE 使用
     */
    public void verifyAccess(String convId) {
        convs.require(convId);
    }

    /**
     * 读取原生历史并填充业务目录摘要
     */
    public ChatSessionVO read(String convId) {
        ChatConvPO conv = convs.require(convId);
        return snapshot(conv);
    }

    /**
     * 在请求线程确认归属，供后台订阅固定身份使用。
     */
    ChatConvPO authorizeSubscription(String convId) {
        return convs.require(convId);
    }

    AgentSession openAuthorized(ChatConvPO conv) {
        return openNative(conv, null);
    }

    ChatSessionVO snapshot(ChatConvPO conv, AgentSession session) {
        ChatSessionVO snapshot = converter.snapshot(session, conv.getSessionId(), convs.resolveActivityAliases(conv));
        snapshot.setSummary(convs.toSummaryView(conv));
        return snapshot;
    }

    private ChatSessionVO snapshot(ChatConvPO conv) {
        return snapshot(conv, openNative(conv, null));
    }

    private AgentSession openNative(ChatConvPO conv, String interactionId) {
        HarnessAgent agent = convs.resolveAgent(conv);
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
        return agent.session(builder.build());
    }

    /**
     * 按企业生效运行时解析多模态参数，缺失时回退平台默认
     */
    private ModelMultimodalParamsBO resolveMultimodalParams(ChatConvPO conv) {
        ActiveMasterRuntime runtime = runtimeRegistry.resolveTenantActiveRuntime(conv.getTenantId());
        if (runtime.getModelSpec() == null || runtime.getModelSpec().getMultimodalParamsJson() == null) {
            return ModelMultimodalParamsBO.defaults();
        }
        return runtime.getModelSpec().getMultimodalParamsJson();
    }
}
