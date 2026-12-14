package com.agentsquad.squad.v2.agent.tracing;

import io.opentelemetry.api.trace.Span;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * HTTP 根 Span 的 trace 级身份补充
 * <p>
 * Langfuse v4 要求 user/session/trace name 等 trace 级属性出现在每一条 observation 上，
 * 否则按用户、会话筛选和根观测视图会漏掉入口节点。HTTP Filter 创建根 Span 时业务对话
 * 尚未建档，这里在原生会话打开的同步请求线程内回填，取值与 Agent 子树完全一致。
 * 未开启 HTTP 追踪或非被追踪请求时为空操作，不改变业务执行路径。
 */
public final class HttpTraceIdentity {
    private HttpTraceIdentity() {
    }

    public static void bind(String userId, String sessionId, String traceName) {
        Span span = currentSpan();
        if (span == null) {
            return;
        }
        if (userId != null && !userId.isBlank()) {
            span.setAttribute("langfuse.user.id", userId);
        }
        if (sessionId != null && !sessionId.isBlank()) {
            span.setAttribute("langfuse.session.id", sessionId);
        }
        if (traceName != null && !traceName.isBlank()) {
            span.setAttribute("langfuse.trace.name", traceName);
        }
    }

    private static Span currentSpan() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        if (!(request.getAttribute(HttpTracingFilter.SPAN_ATTRIBUTE) instanceof Span span) || !span.isRecording()) {
            return null;
        }
        return span;
    }
}
