package com.agentsquad.squad.agent;

import io.agentscope.core.session.SessionEvent;

/**
 * 底座已提交会话事件发布端口
 * <p>
 * 由运行层实现，在 {@link PublishingSessionLogStore} 成功提交日志后即时推送至在线订阅总线，避免轮询数据库。
 */
@FunctionalInterface
public interface CommittedSessionEventPublisher {
    /**
     * 推送已提交的会话事件（携带数据库落库后的权威序列号）。
     */
    void publishCommittedEvent(String sessionId, SessionEvent event);
}
