package com.agentsquad.squad.agent;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.session.SessionEvent;
import io.agentscope.core.session.SessionKey;
import io.agentscope.core.session.SessionLog;
import io.agentscope.core.session.SessionLogStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.List;

/**
 * 带已提交事件直推能力的会话日志存储包装器
 * <p>
 * 在主 Agent 日志成功 commit 后立即按序推送至在线订阅总线，驱动插话应用、切段、游标推进与终态收口；
 * 仅包装主会话日志，不包装 {@link SessionLog#inbox()}，推送异常不影响持久化主流程。
 */
@Slf4j
public class PublishingSessionLogStore implements SessionLogStore {
    private final SessionLogStore delegate;
    private final ObjectProvider<CommittedSessionEventPublisher> publisherProvider;

    public PublishingSessionLogStore(SessionLogStore delegate,
                                     ObjectProvider<CommittedSessionEventPublisher> publisherProvider) {
        this.delegate = delegate;
        this.publisherProvider = publisherProvider;
    }

    @Override
    public SessionLog open(SessionKey key, RuntimeContext context) {
        SessionLog opened = delegate.open(key, context);
        String sessionId = key == null ? null : key.sessionId();
        return new PublishingSessionLog(opened, sessionId, publisherProvider);
    }

    @Override
    public List<SessionKey> list(RuntimeContext context) {
        return delegate.list(context);
    }

    private static final class PublishingSessionLog implements SessionLog {
        private final SessionLog delegate;
        private final String sessionId;
        private final ObjectProvider<CommittedSessionEventPublisher> publisherProvider;

        private PublishingSessionLog(SessionLog delegate,
                                     String sessionId,
                                     ObjectProvider<CommittedSessionEventPublisher> publisherProvider) {
            this.delegate = delegate;
            this.sessionId = sessionId;
            this.publisherProvider = publisherProvider;
        }

        @Override
        public SessionLog inbox() {
            return delegate.inbox();
        }

        @Override
        public long exportCursor(String consumerId) {
            return delegate.exportCursor(consumerId);
        }

        @Override
        public void advanceExportCursor(String consumerId, long cursor, long updatedAt) {
            delegate.advanceExportCursor(consumerId, cursor, updatedAt);
        }

        @Override
        public Iterable<SessionEvent> scan(long afterSeq, long throughSeq) {
            return delegate.scan(afterSeq, throughSeq);
        }

        @Override
        public Head head() {
            return delegate.head();
        }

        @Override
        public Writer acquire(String owner, Duration lease) {
            return delegate.acquire(owner, lease);
        }

        @Override
        public Head sealWriter(String owner) {
            return delegate.sealWriter(owner);
        }

        @Override
        public void renew(Writer writer, Duration lease) {
            delegate.renew(writer, lease);
        }

        @Override
        public void release(Writer writer) {
            delegate.release(writer);
        }

        @Override
        public Head commit(Writer writer, String turnId, long expectedSeq, List<SessionEvent> events) {
            Head head = delegate.commit(writer, turnId, expectedSeq, events);
            publishCommitted(head, events);
            return head;
        }

        @Override
        public List<SessionEvent> readAfter(long afterSeq, int limit) {
            return delegate.readAfter(afterSeq, limit);
        }

        private void publishCommitted(Head head, List<SessionEvent> events) {
            if (events == null || events.isEmpty() || sessionId == null || sessionId.isBlank()) {
                return;
            }
            CommittedSessionEventPublisher publisher = publisherProvider == null
                    ? null : publisherProvider.getIfAvailable();
            if (publisher == null) {
                return;
            }
            long firstSeq = head.seq() - events.size() + 1L;
            for (int index = 0; index < events.size(); index++) {
                SessionEvent event = events.get(index);
                if (event == null) {
                    continue;
                }
                long seq = event.seq() > 0 ? event.seq() : firstSeq + index;
                SessionEvent committed = event.seq() > 0
                        ? event
                        : new SessionEvent(
                        event.schemaVersion(),
                        event.eventId(),
                        seq,
                        event.occurredAt(),
                        event.type(),
                        event.executionRunId(),
                        event.turnId(),
                        event.required(),
                        event.payloadJson());
                try {
                    publisher.publishCommittedEvent(sessionId, committed);
                } catch (RuntimeException exception) {
                    log.warn("已提交会话事件直推失败，sessionId={}，seq={}，type={}",
                            sessionId, seq, event.type(), exception);
                }
            }
        }
    }
}
