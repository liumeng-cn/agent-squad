package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.enums.ChatFrameType;
import com.agentsquad.squad.v2.model.po.ChatConvPO;
import com.agentsquad.squad.v2.model.vo.ChatDeltaVO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.session.SessionEvent;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 聊天实时增量事件订阅服务
 * <p>
 * 仅承担实时增量事件广播与心跳保活，不启动定时轮询数据库；
 * 会话初始化与断线恢复由全量接口 {@code GET /session} 负责，在线订阅只推送实时增量帧。
 */
@Service
public class ChatEventStreamService implements ChatEventPublisher {
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    private final ConcurrentMap<String, ChatStreamHub> hubs = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Set<ChatStreamHub>> hubsBySession = new ConcurrentHashMap<>();

    @Resource
    private ChatRuntimeService chatRuntimeService;

    /**
     * 服务关闭时主动完成所有活跃 SSE 广播流，避免长连接阻塞优雅停机。
     */
    @PreDestroy
    public void shutdown() {
        hubs.values().forEach(hub -> hub.changes().tryEmitComplete());
        hubs.clear();
        hubsBySession.clear();
    }

    /**
     * 建立纯增量事件流订阅：建连后立即下发轻量连接注释冲刷响应头，后续只推送实时 delta 与 15s 心跳。
     */
    public Flux<ServerSentEvent<Object>> subscribe(String convId) {
        ChatConvPO conv = chatRuntimeService.authorizeSubscription(convId);
        var changes = Flux.<ServerSentEvent<Object>>create(sink -> {
            ChatStreamHub hub = join(conv);
            Disposable subscription = hub.changes().asFlux().subscribe(delta -> sink.next(deltaEvent(delta)));
            sink.onDispose(() -> {
                subscription.dispose();
                leave(conv, hub);
            });
            // 立即冲刷 SSE 响应头，避免前端 fetch 建连等待首个业务事件或心跳
            sink.next(connectedEvent());
        });
        var heartbeats = Flux.interval(HEARTBEAT_INTERVAL).onBackpressureLatest().map(this::heartbeatEvent);
        return Flux.merge(changes, heartbeats);
    }

    /**
     * 若当前会话存在活跃订阅总线，直接复用内存快照，避免重复全量重放数据库。
     */
    public ChatSessionVO snapshotIfPresent(ChatConvPO conv) {
        ChatStreamHub hub = hubs.get(streamKey(conv));
        return hub == null ? null : hub.snapshot();
    }

    /**
     * 推送智能体实时执行事件（毫秒级直达前端，不查库）。
     */
    @Override
    public void publishLiveEvent(String sessionId, String turnId, String runId, AgentEvent event) {
        Set<ChatStreamHub> targets = hubsBySession.get(sessionId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        for (ChatStreamHub hub : targets) {
            hub.emitLiveEvent(turnId, runId, event);
        }
    }

    /**
     * 推送底座已提交事件（推进权威游标与终态，不查库）。
     */
    @Override
    public void publishCommittedEvent(String sessionId, SessionEvent event) {
        Set<ChatStreamHub> targets = hubsBySession.get(sessionId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        for (ChatStreamHub hub : targets) {
            hub.emitCommittedEvent(event);
        }
    }

    /**
     * 用户发送/停止/恢复/回答后异步触发一次收件箱增量推送，不阻塞请求线程。
     */
    public void wake(String convId) {
        String suffix = ":" + convId;
        hubs.forEach((key, hub) -> {
            if (key.endsWith(suffix)) {
                hub.refreshInboxAsync();
            }
        });
    }

    private ChatStreamHub join(ChatConvPO conv) {
        String key = streamKey(conv);
        return hubs.compute(key, (ignored, existing) -> {
            ChatStreamHub hub = existing;
            if (hub == null) {
                hub = new ChatStreamHub(conv.getSessionId(), chatRuntimeService.projector(conv));
                hubsBySession.computeIfAbsent(conv.getSessionId(), k -> new CopyOnWriteArraySet<>()).add(hub);
            }
            hub.join();
            return hub;
        });
    }

    private void leave(ChatConvPO conv, ChatStreamHub target) {
        String key = streamKey(conv);
        hubs.computeIfPresent(key, (ignored, existing) -> {
            if (existing != target) {
                return existing;
            }
            if (existing.leave()) {
                removeSessionIndex(conv.getSessionId(), existing);
                return null;
            }
            return existing;
        });
    }

    private void removeSessionIndex(String sessionId, ChatStreamHub hub) {
        hubsBySession.computeIfPresent(sessionId, (ignored, set) -> {
            set.remove(hub);
            return set.isEmpty() ? null : set;
        });
    }

    private String streamKey(ChatConvPO conv) {
        return conv.getUserId() + ":" + conv.getConvId();
    }

    private ServerSentEvent<Object> connectedEvent() {
        return ServerSentEvent.<Object>builder().comment("connected").build();
    }

    private ServerSentEvent<Object> deltaEvent(ChatDeltaVO delta) {
        return ServerSentEvent.builder((Object) delta)
                .event(ChatFrameType.DELTA.getValue())
                .id(delta.getCursor() + ":" + delta.getInputCursor())
                .build();
    }

    private ServerSentEvent<Object> heartbeatEvent(long tick) {
        return ServerSentEvent.<Object>builder().comment("heartbeat").build();
    }
}
