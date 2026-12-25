package com.agentsquad.squad.v2.agent.middleware;

import com.agentsquad.squad.v2.service.ChatEventPublisher;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.middleware.AgentInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.session.SessionRecorder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import reactor.core.publisher.Flux;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;

/**
 * 聊天实时事件广播中间件
 * <p>
 * 挂载于 AgentScope 执行外层，将实时产出的 {@link AgentEvent} 流直接转发给本地事件总线，
 * 实现零轮询、毫秒级增量推送；同时不影响底座原生的数据库持久化链路。
 */
@Slf4j
public class ChatEventBroadcastMiddleware implements MiddlewareBase {
    private final ObjectProvider<ChatEventPublisher> chatEventPublisherProvider;

    public ChatEventBroadcastMiddleware(ObjectProvider<ChatEventPublisher> chatEventPublisherProvider) {
        this.chatEventPublisherProvider = chatEventPublisherProvider;
    }

    @Override
    public Set<ExtensionPoint> activePoints() {
        return EnumSet.of(ExtensionPoint.ON_AGENT);
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Flux<AgentEvent> onAgent(Agent agent, RuntimeContext ctx, AgentInput input,
                                    Function<AgentInput, Flux<AgentEvent>> next) {
        ChatEventPublisher publisher = chatEventPublisherProvider == null
                ? null : chatEventPublisherProvider.getIfAvailable();
        if (publisher == null || ctx == null || ctx.getSessionId() == null) {
            return next.apply(input);
        }
        String sessionId = ctx.getSessionId();
        return next.apply(input).doOnNext(event -> {
            try {
                String turnId = ctx.get(SessionRecorder.TURN_ID_KEY, String.class);
                String runId = ctx.getRunId();
                publisher.publishLiveEvent(sessionId, turnId, runId, event);
            } catch (RuntimeException exception) {
                log.warn("实时事件广播失败，sessionId={}，eventType={}",
                        sessionId, event == null ? null : event.getType(), exception);
            }
        });
    }
}
