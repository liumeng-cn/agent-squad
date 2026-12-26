package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.converter.ChatSessionProjector;
import com.agentsquad.squad.v2.model.vo.ChatDeltaVO;
import com.agentsquad.squad.v2.model.vo.ChatSessionVO;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.session.SessionEvent;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 对话实时事件共享总线
 * <p>
 * 同一对话的多个订阅者共享一个投影器与一条有界多播增量流；
 * 完全由智能体实时事件、已提交事件与用户命令唤醒驱动，不启动任何定时轮询任务。
 */
@Slf4j
final class ChatStreamHub {
    private static final int BUFFER_SIZE = 512;

    private final String sessionId;
    private final ChatSessionProjector projector;
    private final Sinks.Many<ChatDeltaVO> changes = Sinks.many().multicast().onBackpressureBuffer(BUFFER_SIZE, false);
    private final AtomicInteger subscribers = new AtomicInteger();
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private volatile boolean closed;

    ChatStreamHub(String sessionId, ChatSessionProjector projector) {
        this.sessionId = sessionId;
        this.projector = projector;
    }

    String sessionId() {
        return sessionId;
    }

    /**
     * 订阅者加入，递增引用计数。
     */
    void join() {
        subscribers.incrementAndGet();
    }

    /**
     * 订阅者退出，最后一个订阅者退出时关闭广播流并返回 true。
     */
    boolean leave() {
        if (subscribers.decrementAndGet() > 0) {
            return false;
        }
        closed = true;
        changes.tryEmitComplete();
        return true;
    }

    Sinks.Many<ChatDeltaVO> changes() {
        return changes;
    }

    ChatSessionVO snapshot() {
        return projector.snapshot();
    }

    /**
     * 接收智能体实时流式事件并立即广播增量，零数据库访问。
     */
    void emitLiveEvent(String turnId, String runId, AgentEvent event) {
        if (closed || event == null) {
            return;
        }
        ChatDeltaVO delta = projector.applyLiveEvent(turnId, runId, event);
        emitDelta(delta);
    }

    /**
     * 接收底座已提交事件并推进权威游标，零数据库访问。
     */
    void emitCommittedEvent(SessionEvent event) {
        if (closed || event == null) {
            return;
        }
        ChatDeltaVO delta = projector.applyCommittedEvent(event);
        emitDelta(delta);
    }

    /**
     * 异步合并刷新输入收件箱（发送/停止/恢复/回答后触发），不阻塞请求线程。
     */
    void refreshInboxAsync() {
        if (closed || !refreshPending.compareAndSet(false, true)) {
            return;
        }
        Schedulers.boundedElastic().schedule(() -> {
            try {
                if (closed) {
                    return;
                }
                emitDelta(projector.advanceInbox());
            } catch (RuntimeException exception) {
                log.warn("异步刷新会话输入收件箱失败，sessionId={}", sessionId, exception);
            } finally {
                refreshPending.set(false);
            }
        });
    }

    private void emitDelta(ChatDeltaVO delta) {
        if (delta == null || closed) {
            return;
        }
        for (int attempt = 0; attempt < 16; attempt++) {
            Sinks.EmitResult result = changes.tryEmitNext(delta);
            if (result.isSuccess()
                    || result == Sinks.EmitResult.FAIL_ZERO_SUBSCRIBER
                    || result == Sinks.EmitResult.FAIL_TERMINATED
                    || result == Sinks.EmitResult.FAIL_CANCELLED) {
                return;
            }
            if (result == Sinks.EmitResult.FAIL_NON_SERIALIZED) {
                Thread.onSpinWait();
                continue;
            }
            log.warn("会话增量事件发射失败，sessionId={}，result={}", sessionId, result);
            return;
        }
        log.warn("会话增量事件并发发射重试超限，sessionId={}", sessionId);
    }
}
