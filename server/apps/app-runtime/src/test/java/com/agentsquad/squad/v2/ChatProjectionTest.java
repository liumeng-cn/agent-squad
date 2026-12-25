package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.converter.ChatSessionProjector;
import com.agentsquad.squad.v2.enums.ChatExecutionStatus;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentStartEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.session.InMemorySessionLogStore;
import io.agentscope.core.session.SessionEvent;
import io.agentscope.core.session.SessionInbox;
import io.agentscope.core.session.SessionKey;
import io.agentscope.core.util.JsonUtils;
import io.agentscope.harness.agent.session.AgentSession;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 回复段恢复投影验证
 * <p>
 * 使用原生内存日志验证恢复执行不覆盖旧正文、旧终态和结束时间，停止后保留流式正文且取消事件不漂移计时，不调用模型或工具。
 */
class ChatProjectionTest {
    @Test
    void resumedRunKeepsInterruptedReplyAndAddsIndependentReply() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "first-run", Map.of()),
                event(2, "request/prepared", "first-run", Map.of("purpose", "REASONING", "modelCallId", "first-model")),
                event(3, "model/chunk", "first-run", chunk("first-model", "已显示的正文")),
                event(4, "run/end", "first-run", Map.of("status", "interrupted")),
                event(5, "run/start", "second-run", Map.of()),
                event(6, "request/prepared", "second-run", Map.of("purpose", "REASONING", "modelCallId", "second-model")),
                event(7, "model/chunk", "second-run", chunk("second-model", "恢复后的正文")),
                event(8, "run/end", "second-run", Map.of("status", "completed"))));
        log.release(writer);
        var session = mock(AgentSession.class);
        when(session.log()).thenReturn(log);
        var snapshot = new ChatSessionProjector(session.log(), "session", Map.of()).snapshot();
        assertThat(snapshot.getMessages()).hasSize(2);
        assertThat(snapshot.getMessages().getFirst().getContent()).isEqualTo("已显示的正文");
        assertThat(snapshot.getMessages().getFirst().getStatus()).isEqualTo(ChatExecutionStatus.INTERRUPTED);
        assertThat(snapshot.getMessages().getFirst().getFinishedAt()).isEqualTo(4000L);
        assertThat(snapshot.getMessages().getLast().getContent()).isEqualTo("恢复后的正文");
        assertThat(snapshot.getMessages().getLast().getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
        assertThat(snapshot.getMessages().getLast().getFinishedAt()).isEqualTo(8000L);
        assertThat(snapshot.getMessages().getFirst().getId()).isNotEqualTo(snapshot.getMessages().getLast().getId());
    }

    @Test
    void cancelledAfterRunEndKeepsStreamedBodyAndFinishTime() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "stop-run", Map.of()),
                event(2, "request/prepared", "stop-run", Map.of("purpose", "REASONING", "modelCallId", "stop-model")),
                event(3, "model/chunk", "stop-run", chunk("stop-model", "已显示的正文")),
                event(4, "turn/output", "stop-run", Map.of("status", "incomplete",
                        "message", assistantMessage("The run was interrupted before completion."))),
                event(5, "run/end", "stop-run", Map.of("status", "interrupted")),
                event(6, "turn/cancelled", "stop-run", Map.of("status", "cancelled"))));
        log.release(writer);
        var session = mock(AgentSession.class);
        when(session.log()).thenReturn(log);
        var snapshot = new ChatSessionProjector(session.log(), "session", Map.of()).snapshot();
        assertThat(snapshot.getMessages()).hasSize(1);
        var reply = snapshot.getMessages().getFirst();
        assertThat(reply.getContent()).isEqualTo("已显示的正文");
        assertThat(reply.getStatus()).isEqualTo(ChatExecutionStatus.INTERRUPTED);
        assertThat(reply.getFinishedAt()).isEqualTo(5000L);
    }

    @Test
    void incompleteOutputWithoutStreamedBodyUsesFallbackText() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "empty-run", Map.of()),
                event(2, "turn/output", "empty-run", Map.of("status", "incomplete",
                        "message", assistantMessage("The run was interrupted before completion."))),
                event(3, "run/end", "empty-run", Map.of("status", "interrupted"))));
        log.release(writer);
        var session = mock(AgentSession.class);
        when(session.log()).thenReturn(log);
        var snapshot = new ChatSessionProjector(session.log(), "session", Map.of()).snapshot();
        assertThat(snapshot.getMessages()).hasSize(1);
        var reply = snapshot.getMessages().getFirst();
        assertThat(reply.getContent()).isEqualTo("The run was interrupted before completion.");
        assertThat(reply.getStatus()).isEqualTo(ChatExecutionStatus.INTERRUPTED);
        assertThat(reply.getFinishedAt()).isEqualTo(3000L);
    }

    @Test
    void multiStepToolCallInSameRunStaysSingleAssistantMessage() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "single-run", Map.of()),
                event(2, "request/prepared", "single-run", Map.of("purpose", "REASONING", "modelCallId", "call-1")),
                event(3, "model/chunk", "single-run", chunk("call-1", "不知道。")),
                event(4, "tool/requested", "single-run", Map.of("toolCallId", "tool-1", "call", Map.of("name", "session_search"))),
                event(5, "action/end", "single-run", Map.of("toolCallId", "tool-1", "result", Map.of("state", "success"))),
                event(6, "request/prepared", "single-run", Map.of("purpose", "REASONING", "modelCallId", "call-2")),
                event(7, "model/chunk", "single-run", chunk("call-2", "不知道。")),
                event(8, "turn/output", "single-run", Map.of("status", "completed", "message", assistantMessage("不知道。"))),
                event(9, "run/end", "single-run", Map.of("status", "completed"))));
        log.release(writer);
        var session = mock(AgentSession.class);
        when(session.log()).thenReturn(log);
        var snapshot = new ChatSessionProjector(session.log(), "session", Map.of()).snapshot();
        assertThat(snapshot.getMessages()).hasSize(1);
        var reply = snapshot.getMessages().getFirst();
        assertThat(reply.getContent()).isEqualTo("不知道。");
        assertThat(reply.getActivities()).hasSize(1);
        assertThat(reply.getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
    }

    @Test
    void internalCompactionSummaryIsHiddenFromUserMessages() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        var compactionMsg = Msg.builder()
                .role(MsgRole.USER)
                .textContent("You are in the middle of a conversation that has been summarized.\n<summary>test</summary>")
                .build();
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "compact-run", Map.of()),
                event(2, "user/message", "compact-run", Map.of("message", compactionMsg)),
                event(3, "request/prepared", "compact-run", Map.of("purpose", "REASONING", "modelCallId", "call-1")),
                event(4, "model/chunk", "compact-run", chunk("call-1", "收到")),
                event(5, "run/end", "compact-run", Map.of("status", "completed"))));
        log.release(writer);
        var session = mock(AgentSession.class);
        when(session.log()).thenReturn(log);
        var snapshot = new ChatSessionProjector(session.log(), "session", Map.of()).snapshot();
        assertThat(snapshot.getMessages()).hasSize(1);
        assertThat(snapshot.getMessages().getFirst().getContent()).isEqualTo("收到");
    }

    @Test
    void advanceEmitsOnlyMessagesChangedSinceLastCursor() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "fixture-batch", 0, List.of(
                event(1, "run/start", "first-run", Map.of()),
                event(2, "request/prepared", "first-run", Map.of("purpose", "REASONING", "modelCallId", "first-model")),
                event(3, "turn/output", "first-run", Map.of("status", "completed", "message", assistantMessage("第一轮回答"))),
                event(4, "run/end", "first-run", Map.of("status", "completed"))));
        log.release(writer);
        var projector = new ChatSessionProjector(log, "session", Map.of());
        assertThat(projector.snapshot().getMessages()).hasSize(1);
        assertThat(projector.advance()).isNull();
        assertThat(projector.executing()).isFalse();

        writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "second-batch", 4, List.of(
                event(5, "run/start", "second-run", Map.of()),
                event(6, "request/prepared", "second-run", Map.of("purpose", "REASONING", "modelCallId", "second-model")),
                event(7, "model/chunk", "second-run", chunk("second-model", "增量正文"))));
        // 写入句柄仍在持有，模拟执行中的活跃租约
        var delta = projector.advance();
        assertThat(projector.executing()).isTrue();
        assertThat(delta.getCursor()).isEqualTo(7);
        assertThat(delta.getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);
        assertThat(delta.getMessages()).hasSize(1);
        assertThat(delta.getMessages().getFirst().getContent()).isEqualTo("增量正文");
        assertThat(delta.getMessages().getFirst().getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);
        assertThat(delta.getInteractions()).isNull();
        assertThat(projector.snapshot().getMessages()).hasSize(2);
        assertThat(projector.advance()).isNull();
        log.release(writer);
    }

    @Test
    void acceptedResumeBeforeFirstEventIsQueuedInsteadOfInterrupted() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var writer = log.acquire("fixture-writer", Duration.ofMinutes(1));
        log.commit(writer, "first-batch", 0, List.of(
                event(1, "run/start", "resume-run", Map.of()),
                event(2, "run/end", "resume-run", Map.of("status", "interrupted"))));
        log.release(writer);
        var projector = new ChatSessionProjector(log, "session", Map.of());
        assertThat(projector.snapshot().getStatus()).isEqualTo(ChatExecutionStatus.INTERRUPTED);

        var inbox = new SessionInbox(log);
        inbox.locked(tx -> tx.accept(new SessionInbox.Command("resume-command", "resume", "resume-run", List.of(), List.of())));
        // 原生恢复先持有写入租约重放上下文，首个事件写入前没有任何新事件
        var restoring = log.acquire("second-run", Duration.ofMinutes(1));
        var delta = projector.advance();
        assertThat(delta.getStatus()).isEqualTo(ChatExecutionStatus.QUEUED);
        assertThat(projector.executing()).isTrue();

        // 恢复未启动且租约释放（例如受理后被拒绝）时回到中断态
        inbox.locked(tx -> {
            tx.reject(new SessionInbox.Command("resume-command", "resume", "resume-run", List.of(), List.of()), "rejected");
            return null;
        });
        log.release(restoring);
        assertThat(projector.advance().getStatus()).isEqualTo(ChatExecutionStatus.INTERRUPTED);
    }

    @Test
    void liveEventsStreamImmediatelyAndDedupWithCommittedEvents() {
        var context = RuntimeContext.builder().userId("1").sessionId("session").build();
        var log = new InMemorySessionLogStore().open(new SessionKey("1", "agent", "session"), context);
        var projector = new ChatSessionProjector(log, "session", Map.of("search", "检索"));

        var started = projector.applyLiveEvent("turn", "run-1", new AgentStartEvent("session", "reply-1", "Squad"));
        assertThat(started).isNotNull();
        assertThat(started.getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);

        var think1 = projector.applyLiveEvent("turn", "run-1", new ThinkingBlockDeltaEvent("reply-1", "t1", "先分析"));
        assertThat(think1.getMessages().getFirst().getThinkingBlocks()).hasSize(1);
        assertThat(think1.getMessages().getFirst().getThinkingBlocks().getFirst().getContent()).isEqualTo("先分析");

        var chunk1 = projector.applyLiveEvent("turn", "run-1", new TextBlockDeltaEvent("reply-1", "b1", "你好"));
        assertThat(chunk1.getMessages()).hasSize(1);
        assertThat(chunk1.getMessages().getFirst().getContent()).isEqualTo("你好");

        var chunk2 = projector.applyLiveEvent("turn", "run-1", new TextBlockDeltaEvent("reply-1", "b1", "，世界"));
        assertThat(chunk2.getMessages().getFirst().getContent()).isEqualTo("你好，世界");

        var toolStart = projector.applyLiveEvent("turn", "run-1", new ToolCallStartEvent("reply-1", "tc-1", "search"));
        assertThat(toolStart.getMessages().getFirst().getActivities()).hasSize(1);
        assertThat(toolStart.getMessages().getFirst().getActivities().getFirst().getTitle()).isEqualTo("检索");

        var toolEnd = projector.applyLiveEvent("turn", "run-1",
                new ToolResultEndEvent("reply-1", "tc-1", "search", ToolResultState.SUCCESS));
        assertThat(toolEnd.getMessages().getFirst().getActivities().getFirst().getStatus())
                .isEqualTo(ChatExecutionStatus.COMPLETED);

        // 底座刷盘后回调已提交事件，推进权威游标但不重复拼接正文与思考、不产生重复气泡
        projector.applyCommittedEvent(event(1, "run/start", "run-1", Map.of()));
        projector.applyCommittedEvent(event(2, "model/chunk", "run-1", Map.of(
                "purpose", "REASONING", "modelCallId", "model-1",
                "chunk", Map.of("content", List.of(
                        Map.of("type", "thinking", "thinking", "先分析"),
                        Map.of("type", "text", "text", "你好，世界"))))));
        var ended = projector.applyCommittedEvent(event(3, "run/end", "run-1", Map.of("status", "completed")));
        assertThat(ended.getCursor()).isEqualTo(3L);
        assertThat(ended.getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
        var snapshot = projector.snapshot();
        assertThat(snapshot.getMessages()).hasSize(1);
        assertThat(snapshot.getMessages().getFirst().getThinkingBlocks()).hasSize(1);
        assertThat(snapshot.getMessages().getFirst().getThinkingBlocks().getFirst().getModelCallId()).isEqualTo("model-1");
        assertThat(snapshot.getMessages().getFirst().getThinkingBlocks().getFirst().getContent()).isEqualTo("先分析");
        assertThat(snapshot.getMessages().getFirst().getContent()).isEqualTo("你好，世界");
        assertThat(snapshot.getMessages().getFirst().getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
    }

    private Msg assistantMessage(String text) {
        return Msg.builder().role(MsgRole.ASSISTANT).textContent(text).build();
    }

    private SessionEvent event(long sequence, String type, String runId, Map<String, Object> payload) {
        return new SessionEvent(1, "event-" + sequence, sequence, sequence * 1000, type,
                runId, "turn", true, JsonUtils.getJsonCodec().toJson(payload));
    }

    private Map<String, Object> chunk(String callId, String text) {
        return Map.of("purpose", "REASONING", "modelCallId", callId,
                "chunk", Map.of("content", List.of(Map.of("type", "text", "text", text))));
    }
}
