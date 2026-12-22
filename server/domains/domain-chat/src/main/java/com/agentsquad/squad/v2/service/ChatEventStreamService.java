package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.config.properties.ChatStreamProperties;
import com.agentsquad.squad.v2.enums.ChatFrameType;
import com.agentsquad.squad.v2.model.po.ChatConvPO;
import com.agentsquad.squad.v2.model.vo.ChatDeltaVO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import jakarta.annotation.Resource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 聊天公开快照订阅
 * <p>
 * 同一对话共享一个投影器，日志游标变化时只产出增量；订阅首帧总是全量快照，断线重连后无需重新提交原输入。
 * 订阅取消不会取消 SDK 执行。
 */
@Service
public class ChatEventStreamService {
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    private final ConcurrentMap<String, ChatStreamHub> hubs = new ConcurrentHashMap<>();

    @Resource
    private ChatRuntimeService chatRuntimeService;

    @Resource
    private ChatStreamProperties chatStreamProperties;

    /**
     * 首帧为完整快照，之后只下发变化部分
     */
    public Flux<ServerSentEvent<Object>> subscribe(String convId) {
        ChatConvPO conv = chatRuntimeService.authorizeSubscription(convId);
        var changes = Flux.<ServerSentEvent<Object>>create(sink -> {
            ChatStreamHub hub = join(conv);
            AtomicBoolean ready = new AtomicBoolean();
            Disposable subscription = hub.changes().asFlux().subscribe(delta -> {
                if (ready.get()) {
                    sink.next(deltaEvent(delta));
                }
            });
            sink.onDispose(() -> {
                subscription.dispose();
                leave(conv);
            });
            // 快照取自投影器当前状态，取到之前产生的增量都已包含在快照中，可以直接丢弃
            sink.next(snapshotEvent(hub.projector().snapshot()));
            ready.set(true);
        });
        var heartbeats = Flux.interval(HEARTBEAT_INTERVAL).onBackpressureLatest().map(this::heartbeatEvent);
        return Flux.merge(changes, heartbeats);
    }

    private synchronized ChatStreamHub join(ChatConvPO conv) {
        String key = streamKey(conv);
        ChatStreamHub hub = hubs.get(key);
        if (hub == null) {
            hub = new ChatStreamHub(chatRuntimeService.projector(conv),
                    chatStreamProperties.getPollIntervalMs(), chatStreamProperties.getIdlePollIntervalMs());
            hubs.put(key, hub);
        }
        hub.join();
        return hub;
    }

    private synchronized void leave(ChatConvPO conv) {
        String key = streamKey(conv);
        ChatStreamHub hub = hubs.get(key);
        if (hub != null && hub.leave()) {
            hubs.remove(key, hub);
        }
    }

    /**
     * 输入已接收时立即推进对应会话，避免空闲慢轮询延迟推送
     */
    public void wake(String convId) {
        String suffix = ":" + convId;
        hubs.forEach((key, hub) -> {
            if (key.endsWith(suffix)) {
                hub.poll();
            }
        });
    }

    private String streamKey(ChatConvPO conv) {
        return conv.getUserId() + ":" + conv.getConvId();
    }

    private ServerSentEvent<Object> snapshotEvent(ChatSessionVO snapshot) {
        return ServerSentEvent.builder((Object) snapshot)
                .event(ChatFrameType.SNAPSHOT.getValue())
                .id(snapshot.getCursor() + ":" + snapshot.getInputCursor())
                .build();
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
