package com.agentsquad.squad.v2.service;

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.session.SessionEvent;

/**
 * 聊天实时事件发布器
 * <p>
 * 承接 AgentScope 执行层产出的实时事件流与持久化提交事件，直推给在线订阅总线，不依赖定时轮询数据库。
 */
public interface ChatEventPublisher {
    /**
     * 推送智能体实时执行事件（流式文本、思考、工具调用、交互提问等）。
     */
    void publishLiveEvent(String sessionId, String turnId, String runId, AgentEvent event);

    /**
     * 推送原生日志已提交事件（用于推进权威游标、对齐终态与工具结果）。
     */
    void publishCommittedEvent(String sessionId, SessionEvent event);
}
