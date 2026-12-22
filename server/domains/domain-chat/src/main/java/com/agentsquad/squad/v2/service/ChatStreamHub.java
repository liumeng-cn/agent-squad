package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.converter.ChatSessionProjector;
import com.agentsquad.squad.v2.model.vo.ChatDeltaVO;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 对话订阅共享流
 * <p>
 * 同一对话的多个订阅者共用一个投影器和一条变化流；首个订阅者加入时开始轮询，最后一个退出时停止并释放。
 */
final class ChatStreamHub {
    private final ChatSessionProjector projector;
    private final Sinks.Many<ChatDeltaVO> changes = Sinks.many().multicast().onBackpressureBuffer();
    private final AtomicInteger subscribers = new AtomicInteger();
    private final long pollIntervalMs;
    private final long idlePollFactor;
    private Disposable polling;

    ChatStreamHub(ChatSessionProjector projector, long pollIntervalMs, long idlePollIntervalMs) {
        this.projector = projector;
        this.pollIntervalMs = pollIntervalMs;
        this.idlePollFactor = Math.max(1, idlePollIntervalMs / pollIntervalMs);
    }

    /**
     * 订阅者加入，首个订阅者负责启动轮询。
     */
    void join() {
        if (subscribers.getAndIncrement() == 0) {
            polling = Flux.interval(Duration.ZERO, Duration.ofMillis(pollIntervalMs))
                    .publishOn(Schedulers.boundedElastic())
                    .subscribe(this::poll);
        }
    }

    /**
     * 订阅者退出，最后一个订阅者退出时停止轮询并返回 true。
     */
    boolean leave() {
        if (subscribers.decrementAndGet() > 0) {
            return false;
        }
        polling.dispose();
        changes.tryEmitComplete();
        return true;
    }

    Sinks.Many<ChatDeltaVO> changes() {
        return changes;
    }

    ChatSessionProjector projector() {
        return projector;
    }

    /**
     * 推进投影并广播变化，无变化时不产出
     */
    void poll() {
        ChatDeltaVO delta = projector.advance();
        if (delta != null) {
            changes.tryEmitNext(delta);
        }
    }

    /**
     * 执行中每次轮询都推进投影，空闲时按空闲间隔的整数倍轮询。
     */
    private void poll(long tick) {
        if (!projector.executing() && tick % idlePollFactor != 0) {
            return;
        }
        poll();
    }
}
