package com.agentsquad.squad.service;

import com.agentsquad.squad.agent.CommittedSessionEventPublisher;
import io.agentscope.core.event.AgentEvent;

/**
 * 聊天实时事件发布器
 * <p>
 * 承接 AgentScope 执行层产出的实时事件流与持久化提交事件，直推给在线订阅总线，不依赖定时轮询数据库。
 */
public interface ChatEventPublisher extends CommittedSessionEventPublisher {
    /**
     * 推送智能体实时执行事件（流式文本、思考、工具调用、交互提问等）。
     */
    void publishLiveEvent(String sessionId, String turnId, String runId, AgentEvent event);
}
