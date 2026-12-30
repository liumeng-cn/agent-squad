package com.agentsquad.squad.converter;

import com.agentsquad.squad.enums.ChatExecutionStatus;
import com.agentsquad.squad.enums.ChatMessageRole;
import com.agentsquad.squad.model.vo.ChatDeltaVO;
import com.agentsquad.squad.model.vo.ChatHistoryMessageVO;
import io.agentscope.core.agent.ExecutionIdentity;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentStartEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.session.SessionEvent;
import io.agentscope.core.session.SessionLog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 原生会话投影器实时事件隔离与首帧占位测试
 */
class ChatSessionProjectorTest {

    @Test
    void shouldCreateRunningPlaceholderOnMasterStartAndIsolateSubagentText() {
        SessionLog sessionLog = mock(SessionLog.class);
        SessionLog inboxLog = mock(SessionLog.class);
        SessionLog.Head logHead = mock(SessionLog.Head.class);
        SessionLog.Head inboxHead = mock(SessionLog.Head.class);

        when(sessionLog.head()).thenReturn(logHead);
        when(logHead.seq()).thenReturn(0L);
        when(logHead.owner()).thenReturn(null);
        when(logHead.leaseUntil()).thenReturn(0L);
        when(sessionLog.inbox()).thenReturn(inboxLog);
        when(inboxLog.head()).thenReturn(inboxHead);
        when(inboxHead.seq()).thenReturn(0L);

        ChatSessionProjector projector = new ChatSessionProjector(
                sessionLog, "sess-master", Map.of("vehicle_inventory_list", "查库存车辆"));

        // 1. 主 Agent 启动立即产出 RUNNING 助手占位气泡
        AgentEvent startEvent = new AgentStartEvent("sess-master", "reply-1", "master", "assistant", "e-1", "t1");
        ChatDeltaVO startDelta = projector.applyLiveEvent("turn-1", "run-master", startEvent);
        assertThat(startDelta).isNotNull();
        assertThat(startDelta.getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);
        assertThat(startDelta.getMessages()).hasSize(1);
        assertThat(startDelta.getMessages().get(0).getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);

        // 2. 子 Agent 工具调用事件保留进执行过程卡片
        AgentEvent subToolStart = new ToolCallStartEvent("reply-sub", "call-1", "vehicle_inventory_list")
                .withMetadataEntry(AgentEvent.METADATA_PARENT_SESSION_ID, "sess-master");
        ChatDeltaVO toolStartDelta = projector.applyLiveEvent("turn-1", "run-master", subToolStart);
        assertThat(toolStartDelta).isNotNull();
        assertThat(toolStartDelta.getMessages().get(0).getActivities())
                .extracting(activity -> activity.getTitle())
                .containsExactly("查库存车辆");

        AgentEvent subToolEnd = new ToolResultEndEvent(
                "reply-sub", "call-1", "vehicle_inventory_list", ToolResultState.SUCCESS)
                .withMetadataEntry(AgentEvent.METADATA_PARENT_SESSION_ID, "sess-master");
        ChatDeltaVO toolEndDelta = projector.applyLiveEvent("turn-1", "run-master", subToolEnd);
        assertThat(toolEndDelta).isNotNull();
        assertThat(toolEndDelta.getMessages().get(0).getActivities().get(0).getStatus())
                .isEqualTo(ChatExecutionStatus.COMPLETED);

        // 3. 子 Agent 文本与结束事件不污染主回复正文与状态（metadata 标记 + execution 标识两种场景）
        AgentEvent subTextByMeta = new TextBlockDeltaEvent("reply-sub", "b-1", "子助手重复正文")
                .withMetadataEntry(AgentEvent.METADATA_PARENT_SESSION_ID, "sess-master");
        assertThat(projector.applyLiveEvent("turn-1", "run-master", subTextByMeta)).isNull();

        AgentEvent subTextByExec = new TextBlockDeltaEvent("reply-sub", "b-2", "子助手另一段正文")
                .withExecution(new ExecutionIdentity("sub", "sess-child", "turn-1", "run-child"));
        assertThat(projector.applyLiveEvent("turn-1", "run-master", subTextByExec)).isNull();

        AgentEvent subEnd = new AgentEndEvent("reply-sub")
                .withMetadataEntry(AgentEvent.METADATA_TASK_ID, "task-1");
        assertThat(projector.applyLiveEvent("turn-1", "run-master", subEnd)).isNull();

        // 4. 主 Agent 正文正常写入且状态仍为 RUNNING，直到主 Agent 结束
        AgentEvent masterText = new TextBlockDeltaEvent("reply-1", "b-m", "主助手最终回复")
                .withExecution(new ExecutionIdentity("master", "sess-master", "turn-1", "run-master"));
        ChatDeltaVO textDelta = projector.applyLiveEvent("turn-1", "run-master", masterText);
        assertThat(textDelta).isNotNull();
        assertThat(textDelta.getStatus()).isEqualTo(ChatExecutionStatus.RUNNING);
        ChatHistoryMessageVO reply = textDelta.getMessages().get(0);
        assertThat(reply.getContent()).isEqualTo("主助手最终回复");

        AgentEvent masterEnd = new AgentEndEvent("reply-1")
                .withExecution(new ExecutionIdentity("master", "sess-master", "turn-1", "run-master"));
        ChatDeltaVO endDelta = projector.applyLiveEvent("turn-1", "run-master", masterEnd);
        assertThat(endDelta).isNotNull();
        assertThat(endDelta.getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
        assertThat(endDelta.getMessages().get(0).getContent()).isEqualTo("主助手最终回复");
    }

    @Test
    void shouldKeepUserMessageBeforeAssistantWhenUserEventArrivesLate() {
        SessionLog sessionLog = mock(SessionLog.class);
        SessionLog inboxLog = mock(SessionLog.class);
        SessionLog.Head logHead = mock(SessionLog.Head.class);
        SessionLog.Head inboxHead = mock(SessionLog.Head.class);

        when(sessionLog.head()).thenReturn(logHead);
        when(logHead.seq()).thenReturn(0L);
        when(logHead.owner()).thenReturn(null);
        when(logHead.leaseUntil()).thenReturn(0L);
        when(sessionLog.inbox()).thenReturn(inboxLog);
        when(inboxLog.head()).thenReturn(inboxHead);
        when(inboxHead.seq()).thenReturn(0L);

        ChatSessionProjector projector = new ChatSessionProjector(sessionLog, "sess-master", Map.of());

        // 实时助手占位气泡先到达
        AgentEvent startEvent = new AgentStartEvent("sess-master", "reply-1", "master", "assistant", "e-1", "t1");
        projector.applyLiveEvent("turn-late", "run-master", startEvent);

        // 用户消息随后以已提交事件到达
        Msg userMsg = Msg.builder()
                .id("user-late-1")
                .role(MsgRole.USER)
                .textContent("车辆资产管理的需求之前是哪个产品提的？")
                .build();
        SessionEvent committedUser = mock(SessionEvent.class);
        when(committedUser.seq()).thenReturn(1L);
        when(committedUser.type()).thenReturn("message/user");
        when(committedUser.turnId()).thenReturn("turn-late");
        when(committedUser.executionRunId()).thenReturn("run-master");
        when(committedUser.data()).thenReturn(Map.of("message", userMsg));

        projector.applyCommittedEvent(committedUser);

        List<ChatHistoryMessageVO> ordered = projector.snapshot().getMessages();
        assertThat(ordered).hasSize(2);
        assertThat(ordered.get(0).getRole()).isEqualTo(ChatMessageRole.USER);
        assertThat(ordered.get(0).getId()).isEqualTo("user-late-1");
        assertThat(ordered.get(1).getRole()).isEqualTo(ChatMessageRole.ASSISTANT);
    }

    @Test
    void shouldStartNewAssistantBubbleAfterSteeringMessageApplied() {
        SessionLog sessionLog = mock(SessionLog.class);
        SessionLog inboxLog = mock(SessionLog.class);
        SessionLog.Head logHead = mock(SessionLog.Head.class);
        SessionLog.Head inboxHead = mock(SessionLog.Head.class);

        when(sessionLog.head()).thenReturn(logHead);
        when(logHead.seq()).thenReturn(0L);
        when(logHead.owner()).thenReturn(null);
        when(logHead.leaseUntil()).thenReturn(0L);
        when(sessionLog.inbox()).thenReturn(inboxLog);
        when(inboxLog.head()).thenReturn(inboxHead);
        when(inboxHead.seq()).thenReturn(0L);

        ChatSessionProjector projector = new ChatSessionProjector(sessionLog, "sess-master", Map.of());

        // 1. 首轮用户提问 + 主 Agent 启动 + 首段回复
        Msg firstUser = Msg.builder().id("user-1").role(MsgRole.USER).textContent("你能查什么").build();
        SessionEvent firstUserEvent = mock(SessionEvent.class);
        when(firstUserEvent.seq()).thenReturn(1L);
        when(firstUserEvent.type()).thenReturn("message/user");
        when(firstUserEvent.turnId()).thenReturn("turn-steer");
        when(firstUserEvent.executionRunId()).thenReturn("run-1");
        when(firstUserEvent.data()).thenReturn(Map.of("message", firstUser));
        projector.applyCommittedEvent(firstUserEvent);

        projector.applyLiveEvent("turn-steer", "run-1",
                new AgentStartEvent("sess-master", "r-1", "master", "assistant", "e-1", "t1"));
        projector.applyLiveEvent("turn-steer", "run-1",
                new TextBlockDeltaEvent("r-1", "b-1", "可以查车辆库存。"));

        // 2. 插话应用 + 用户插话消息已提交到达
        SessionEvent appliedEvent = mock(SessionEvent.class);
        when(appliedEvent.seq()).thenReturn(2L);
        when(appliedEvent.type()).thenReturn("inbox/applied");
        when(appliedEvent.turnId()).thenReturn("turn-steer");
        when(appliedEvent.executionRunId()).thenReturn("run-1");
        when(appliedEvent.data()).thenReturn(Map.of("commandIds", List.of("cmd-steer-1")));
        projector.applyCommittedEvent(appliedEvent);

        Msg steerUser = Msg.builder().id("user-steer-1").role(MsgRole.USER).textContent("只有车辆平台的吗").build();
        SessionEvent steerUserEvent = mock(SessionEvent.class);
        when(steerUserEvent.seq()).thenReturn(3L);
        when(steerUserEvent.type()).thenReturn("message/user");
        when(steerUserEvent.turnId()).thenReturn("turn-steer");
        when(steerUserEvent.executionRunId()).thenReturn("run-1");
        when(steerUserEvent.occurredAt()).thenReturn(2000L);
        when(steerUserEvent.data()).thenReturn(Map.of("message", steerUser));
        projector.applyCommittedEvent(steerUserEvent);

        // 3. 插话后模型继续输出新内容
        ChatDeltaVO afterSteer = projector.applyLiveEvent("turn-steer", "run-1",
                new TextBlockDeltaEvent("r-1", "b-2", "是的，目前核心依托车辆管理平台。"));
        assertThat(afterSteer).isNotNull();

        List<ChatHistoryMessageVO> ordered = projector.snapshot().getMessages();
        assertThat(ordered).hasSize(4);
        assertThat(ordered.get(0).getId()).isEqualTo("user-1");
        assertThat(ordered.get(1).getRole()).isEqualTo(ChatMessageRole.ASSISTANT);
        assertThat(ordered.get(1).getStatus()).isEqualTo(ChatExecutionStatus.COMPLETED);
        assertThat(ordered.get(1).getContent()).isEqualTo("可以查车辆库存。");
        assertThat(ordered.get(2).getId()).isEqualTo("user-steer-1");
        assertThat(ordered.get(3).getRole()).isEqualTo(ChatMessageRole.ASSISTANT);
        assertThat(ordered.get(3).getId()).isNotEqualTo(ordered.get(1).getId());
        assertThat(ordered.get(3).getContent()).isEqualTo("是的，目前核心依托车辆管理平台。");
    }
}
