package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.agent.tool.AskUserTool;
import com.agentsquad.squad.v2.bo.ChatProjectionBO;
import com.agentsquad.squad.v2.enums.ChatExecutionStatus;
import com.agentsquad.squad.v2.enums.ChatInputStatus;
import com.agentsquad.squad.v2.enums.ChatMessageRole;
import com.agentsquad.squad.v2.enums.NativeChatCommandType;
import com.agentsquad.squad.v2.enums.NativeChatContentType;
import com.agentsquad.squad.v2.enums.NativeChatEventType;
import com.agentsquad.squad.v2.enums.NativeChatInteractionKind;
import com.agentsquad.squad.v2.enums.NativeChatModelPurpose;
import com.agentsquad.squad.v2.enums.NativeChatStatus;
import com.agentsquad.squad.v2.utils.ChatContentBlocks;
import com.agentsquad.squad.v2.vo.ChatActivityVO;
import com.agentsquad.squad.v2.vo.ChatHistoryMessageVO;
import com.agentsquad.squad.v2.vo.ChatInputVO;
import com.agentsquad.squad.v2.vo.ChatInteractionVO;
import com.agentsquad.squad.v2.vo.ChatSessionVO;
import com.agentsquad.squad.v2.vo.ChatThinkingVO;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.observation.ActionObservation;
import io.agentscope.core.session.SessionEvent;
import io.agentscope.core.session.SessionInbox;
import io.agentscope.core.util.JsonUtils;
import io.agentscope.harness.agent.session.AgentSession;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Map;

/**
 * 原生会话公开投影
 * <p>
 * 按已提交事件重建正文和工具状态，只解析协议载荷；不公开提示词、工具参数或原始结果。
 */
@Component
public class ChatSessionConverter {
    /**
     * 读取固定执行前缀并结合持久输入收据；不扫描未提交对象，不修改 SDK 状态。
     */
    public ChatSessionVO snapshot(AgentSession session, String sessionId) {
        return snapshot(session, sessionId, Map.of());
    }

    /**
     * 读取固定执行前缀并按发布快照定格的别称映射渲染活动卡片标题。
     */
    public ChatSessionVO snapshot(AgentSession session, String sessionId, Map<String, String> activityAliases) {
        var log = session.log();
        var head = log.head();
        var result = new ChatSessionVO();
        result.setSessionId(sessionId);
        result.setCursor(head.seq());
        var projection = new ChatProjectionBO();
        var messages = projection.getMessages();
        for (var event : log.scan(0, head.seq())) {
            if (NativeChatEventType.fromValue(event.type()) == NativeChatEventType.INPUT_STARTED) {
                projection.getStartedCommands().add(String.valueOf(event.data().get("commandId")));
            }
            apply(event, result, projection, activityAliases == null ? Map.of() : activityAliases);
        }

        // 先读取输入游标再读视图；并发接受的新输入最多重复展示，不会被宣告为已消费。
        result.setInputCursor(log.inbox().head().seq());
        var inbox = new SessionInbox(log).snapshot();
        for (var command : inbox.commands()) {
            result.getAcceptedInputIds().add(command.id());
            if (NativeChatCommandType.fromValue(command.kind()) == NativeChatCommandType.RESPOND
                    && !inbox.rejected().containsKey(command.id())) {
                result.getAnsweredRequestIds().addAll(command.requestIds());
                result.getInteractions().removeIf(item -> command.requestIds().contains(item.getRequestId()));
                if (!projection.getStartedCommands().contains(command.id())
                        && result.getStatus() == ChatExecutionStatus.WAITING) {
                    result.setStatus(ChatExecutionStatus.QUEUED);
                }
            }
            if (NativeChatCommandType.fromValue(command.kind()) == NativeChatCommandType.SUBMIT) {
                addUserMessages(command.messages(), command.turnId(), messages);
                if (!projection.getStartedCommands().contains(command.id())
                        && !inbox.rejected().containsKey(command.id())
                        && (result.getTurnId() == null || result.getStatus() == ChatExecutionStatus.COMPLETED)) {
                    result.setTurnId(command.turnId());
                    result.setStatus(ChatExecutionStatus.QUEUED);
                }
            } else if (NativeChatCommandType.fromValue(command.kind()) == NativeChatCommandType.STEER) {
                var input = new ChatInputVO();
                input.setId(command.id());
                var messageIds = new ArrayList<String>();
                StringBuilder content = new StringBuilder();
                for (var message : command.messages()) {
                    messageIds.add(message.getId());
                    content.append(message.getTextContent());
                }
                input.setMessageIds(messageIds);
                input.setTurnId(command.turnId());
                input.setContent(content.toString());
                if (projection.getAppliedInputs().contains(command.id())) {
                    input.setStatus(ChatInputStatus.APPLIED);
                } else if (projection.getFinishedTurns().contains(command.turnId())
                        || inbox.rejected().containsKey(command.id())) {
                    input.setStatus(ChatInputStatus.UNAPPLIED);
                } else {
                    input.setStatus(ChatInputStatus.ACCEPTED);
                }
                result.getInputs().add(input);
                addUserMessages(command.messages(), command.turnId(), messages);
            }
        }
        if (result.getStatus() == ChatExecutionStatus.RUNNING
                && (head.owner() == null || head.leaseUntil() <= System.currentTimeMillis())) {
            result.setStatus(ChatExecutionStatus.INTERRUPTED);
            var reply = projection.getActiveReplies().get(result.getTurnId());
            if (reply != null) {
                reply.setStatus(ChatExecutionStatus.INTERRUPTED);
            }
        }
        result.getMessages().addAll(messages.values());
        return result;
    }

    private void apply(SessionEvent event, ChatSessionVO session, ChatProjectionBO projection,
                       Map<String, String> activityAliases) {
        var eventType = NativeChatEventType.fromValue(event.type());
        if (eventType == NativeChatEventType.UNKNOWN) {
            return;
        }
        var data = event.data();
        if (eventType == NativeChatEventType.INPUT_APPLIED && data.get("commandIds") instanceof Iterable<?> ids) {
            for (var id : ids) {
                projection.getAppliedInputs().add(String.valueOf(id));
            }
        }
        if (NativeChatEventType.fromValue(event.type()) == NativeChatEventType.USER_MESSAGE && data.get("message") != null) {
            var message = JsonUtils.getJsonCodec().convertValue(data.get("message"), Msg.class);
            if (!isInternalSdkUserMessage(message)) {
                addUserMessages(java.util.List.of(message), event.turnId(), projection.getMessages());
                if (event.turnId() != null) {
                    finishActiveReplyBeforeNewUserInput(event, projection);
                }
            }
        }
        if (event.turnId() == null) {
            return;
        }
        if (NativeChatEventType.fromValue(event.type()) == NativeChatEventType.RUN_START) {
            session.setTurnId(event.turnId());
            session.setRunId(event.executionRunId());
            session.setStatus(ChatExecutionStatus.RUNNING);
            projection.getFinishedTurns().remove(event.turnId());
            // 恢复执行使用新的回复段，旧执行的中断状态和正文保留。
            projection.getActiveReplies().remove(event.turnId());
        }
        switch (NativeChatEventType.fromValue(event.type())) {
            case INTERACTION_REQUESTED -> addQuestion(event, session);
            case INTERACTION_RESOLVED -> resolveQuestion(event, session, projection);
            case MODEL_PREPARED -> {
                if (NativeChatModelPurpose.fromValue(data.get("purpose")) == NativeChatModelPurpose.REASONING) {
                    startModelReply(event, projection, String.valueOf(data.get("modelCallId")));
                }
            }
            case MODEL_CHUNK -> appendChunk(event, projection);
            case TURN_OUTPUT -> {
                if (data.get("message") != null) {
                    var message = JsonUtils.getJsonCodec().convertValue(data.get("message"), Msg.class);
                    var reply = reply(event, projection);
                    // 中断兜底输出不覆盖已经流式展示的正文
                    boolean incomplete = "incomplete".equals(String.valueOf(data.get("status")));
                    if (!incomplete || reply.getContent() == null || reply.getContent().isEmpty()) {
                        reply.setContent(message.getTextContent());
                    }
                }
            }
            case TOOL_REQUESTED -> {
                var activity = new ChatActivityVO();
                activity.setId(String.valueOf(data.get("toolCallId")));
                activity.setTitle(resolveActivityTitle(data.get("call"), activityAliases));
                activity.setStartedAt(event.occurredAt());
                reply(event, projection).getActivities().add(activity);
            }
            case ACTION_END -> {
                var id = String.valueOf(data.get("toolCallId"));
                for (var activity : reply(event, projection).getActivities()) {
                    if (activity.getId().equals(id)) {
                        activity.setStatus(toolStatus(data));
                        activity.setFinishedAt(event.occurredAt());
                    }
                }
            }
            case RUN_END, TURN_CANCELLED -> {
                var reply = reply(event, projection);
                var status = status(String.valueOf(data.get("status")));
                // 取消事件晚于执行结束时，终态与结束时间以 RUN_END 为准，避免计时漂移
                boolean finalized = eventType == NativeChatEventType.TURN_CANCELLED && reply.getFinishedAt() != null;
                if (!finalized) {
                    reply.setStatus(status);
                    reply.setFinishedAt(event.occurredAt());
                }
                for (var activity : reply.getActivities()) {
                    if (activity.getStatus() == ChatExecutionStatus.RUNNING) {
                        activity.setStatus(status == ChatExecutionStatus.WAITING
                                ? ChatExecutionStatus.WAITING : ChatExecutionStatus.INTERRUPTED);
                        activity.setFinishedAt(event.occurredAt());
                    }
                }
                projection.getFinishedTurns().add(event.turnId());
                if (!finalized && event.turnId().equals(session.getTurnId())) {
                    session.setStatus(status);
                }
            }
            default -> {
            }
        }
    }

    private String resolveActivityTitle(Object rawCall, Map<String, String> aliases) {
        if (!(rawCall instanceof Map<?, ?> callMap)) {
            return "工具调用";
        }
        String name = String.valueOf(callMap.get("name"));
        if ("agent_spawn".equals(name) && callMap.get("input") instanceof Map<?, ?> inputMap) {
            for (String key : java.util.List.of("agent_id", "subagent_type", "agent", "name", "role", "label")) {
                Object target = inputMap.get(key);
                if (target != null) {
                    String targetKey = String.valueOf(target).trim();
                    if (!targetKey.isEmpty()) {
                        String alias = aliases.getOrDefault(targetKey, targetKey);
                        return "委派：" + alias;
                    }
                }
            }
        }
        return aliases.getOrDefault(name, name);
    }

    private void addQuestion(SessionEvent event, ChatSessionVO session) {
        var data = event.data();
        if (data.containsKey("protocol") || data.get("call") == null
                || NativeChatInteractionKind.fromValue(data.get("kind")) != NativeChatInteractionKind.EXTERNAL_EXECUTION) {
            return;
        }
        var call = JsonUtils.getJsonCodec().convertValue(data.get("call"), ToolUseBlock.class);
        if (!AskUserTool.NAME.equals(call.getName()) || call.getInput() == null
                || !(call.getInput().get("question") instanceof String question)) {
            return;
        }
        var interaction = new ChatInteractionVO();
        interaction.setRequestId(String.valueOf(data.get("requestId")));
        interaction.setTurnId(event.turnId());
        interaction.setQuestion(question);
        if (call.getInput().get("options") instanceof Iterable<?> options) {
            for (var option : options) {
                if (option instanceof String text) {
                    interaction.getOptions().add(text);
                }
            }
        }
        // 多问题分次回答时，SDK 可能再次发出尚未回答的问题，按原生标识保持唯一。
        session.getInteractions().removeIf(item -> item.getRequestId().equals(interaction.getRequestId()));
        session.getInteractions().add(interaction);
    }

    private void resolveQuestion(SessionEvent event, ChatSessionVO session, ChatProjectionBO projection) {
        String requestId = String.valueOf(event.data().get("requestId"));
        var interaction = session.getInteractions().stream()
                .filter(item -> item.getRequestId().equals(requestId)).findFirst().orElse(null);
        if (interaction == null) {
            return;
        }
        session.getInteractions().remove(interaction);
        var result = JsonUtils.getJsonCodec().convertValue(event.data().get("result"), ToolResultBlock.class);
        StringBuilder answer = new StringBuilder();
        for (var block : result.getOutput()) {
            if (block instanceof TextBlock text) {
                answer.append(text.getText());
            }
        }
        var message = new ChatHistoryMessageVO();
        message.setId("answer:" + requestId);
        message.setTurnId(event.turnId());
        message.setRole(ChatMessageRole.USER);
        message.setContent("问题：" + interaction.getQuestion() + "\n回答：" + answer);
        message.setStatus(ChatExecutionStatus.COMPLETED);
        message.setStartedAt(event.occurredAt());
        message.setFinishedAt(event.occurredAt());
        projection.getMessages().put(message.getId(), message);
        if (event.turnId() != null) {
            finishActiveReplyBeforeNewUserInput(event, projection);
        }
    }

    private void appendChunk(SessionEvent event, ChatProjectionBO projection) {
        var data = event.data();
        if (NativeChatModelPurpose.fromValue(data.get("purpose")) != NativeChatModelPurpose.REASONING || data.get("chunk") == null) {
            return;
        }
        if (!(data.get("chunk") instanceof Map<?, ?> chunk)
                || !(chunk.get("content") instanceof Iterable<?> blocks)) {
            return;
        }
        var reply = activeModelReply(event, projection, String.valueOf(data.get("modelCallId")));
        for (var raw : blocks) {
            if (!(raw instanceof Map<?, ?> block)) {
                continue;
            }
            var type = NativeChatContentType.fromValue(block.get("type"));
            if (type == NativeChatContentType.TEXT && block.get("text") instanceof String text) {
                reply.setContent(reply.getContent() + text);
            } else if (type == NativeChatContentType.THINKING
                    && block.get("thinking") instanceof String thinking && !thinking.isEmpty()) {
                var callId = String.valueOf(data.get("modelCallId"));
                var target = thinkingBlock(reply, callId);
                target.setContent(target.getContent() + thinking);
            }
        }
    }

    private ChatThinkingVO thinkingBlock(ChatHistoryMessageVO reply, String callId) {
        for (var block : reply.getThinkingBlocks()) {
            if (block.getModelCallId().equals(callId)) {
                return block;
            }
        }
        var block = new ChatThinkingVO();
        block.setModelCallId(callId);
        reply.getThinkingBlocks().add(block);
        return block;
    }

    private void addUserMessages(Iterable<Msg> inputs, String turnId, Map<String, ChatHistoryMessageVO> messages) {
        for (var message : inputs) {
            if (isInternalSdkUserMessage(message) || messages.containsKey(message.getId())) {
                continue;
            }
            var item = new ChatHistoryMessageVO();
            item.setId(message.getId());
            item.setTurnId(turnId);
            item.setRole(ChatMessageRole.USER);
            item.setContent(message.getTextContent());
            item.setStatus(ChatExecutionStatus.COMPLETED);
            // 事件反序列化路径的消息可能缺少内容块，附件投影前先判空
            if (message.getContent() != null) {
                for (var block : message.getContent()) {
                    var attachment = ChatContentBlocks.toAttachment(block);
                    if (attachment != null) {
                        item.getAttachments().add(attachment);
                    }
                }
            }
            messages.put(item.getId(), item);
        }
    }

    /**
     * 过滤 AgentScope SDK 内部注入的上下文压缩摘要和系统提醒消息，避免伪装成用户气泡展示到右侧
     */
    private boolean isInternalSdkUserMessage(Msg message) {
        if (message == null) {
            return true;
        }
        String text = message.getTextContent();
        if (text == null) {
            return false;
        }
        String trimmed = text.stripLeading();
        return trimmed.startsWith("<system-reminder>")
                || trimmed.startsWith("You are in the middle of a conversation that has been summarized.")
                || (trimmed.contains("<summary>") && trimmed.contains("</summary>")
                && trimmed.contains("Retrieve earlier conversation details with session_history("));
    }

    /**
     * 同一执行轮次内的多次 ReAct 推理（如先调工具再总结）合并到同一条助手回复中，避免一个问题冒出多条重复气泡；
     * 若中间发生插话、问答回复或恢复执行，则由对应事件先结束旧段再新开一条独立回复。
     */
    private void startModelReply(SessionEvent event, ChatProjectionBO projection, String callId) {
        var current = projection.getActiveReplies().get(event.turnId());
        if (current != null && current.getStatus() == ChatExecutionStatus.RUNNING) {
            // 工具调用后的新一轮推理开始前清空上一轮模型附带的过渡文本，避免最终正文与过渡文本重复拼接
            if (!current.getActivities().isEmpty()) {
                current.setContent("");
            }
            return;
        }
        modelReply(event, projection, callId);
    }

    private ChatHistoryMessageVO activeModelReply(SessionEvent event, ChatProjectionBO projection, String callId) {
        var current = projection.getActiveReplies().get(event.turnId());
        if (current != null && current.getStatus() == ChatExecutionStatus.RUNNING) {
            return current;
        }
        return modelReply(event, projection, callId);
    }

    private void finishActiveReplyBeforeNewUserInput(SessionEvent event, ChatProjectionBO projection) {
        var previous = projection.getActiveReplies().remove(event.turnId());
        if (previous != null && previous.getStatus() == ChatExecutionStatus.RUNNING) {
            previous.setStatus(ChatExecutionStatus.COMPLETED);
            previous.setFinishedAt(event.occurredAt());
        }
    }

    private ChatHistoryMessageVO modelReply(SessionEvent event, ChatProjectionBO projection, String callId) {
        var id = modelReplyId(event.turnId(), callId);
        var message = projection.getMessages().get(id);
        if (message == null) {
            message = createReply(event, id);
            projection.getMessages().put(id, message);
        }
        projection.getActiveReplies().put(event.turnId(), message);
        return message;
    }

    private String modelReplyId(String turnId, String callId) {
        return "assistant:" + turnId + ":" + callId;
    }

    private ChatHistoryMessageVO reply(SessionEvent event, ChatProjectionBO projection) {
        var message = projection.getActiveReplies().get(event.turnId());
        if (message == null) {
            var id = "assistant:" + event.turnId() + ":" + event.executionRunId();
            message = createReply(event, id);
            projection.getMessages().put(id, message);
            projection.getActiveReplies().put(event.turnId(), message);
        }
        return message;
    }

    private ChatHistoryMessageVO createReply(SessionEvent event, String id) {
        var message = new ChatHistoryMessageVO();
        message.setId(id);
        message.setTurnId(event.turnId());
        message.setRole(ChatMessageRole.ASSISTANT);
        message.setStartedAt(event.occurredAt());
        return message;
    }

    private ChatExecutionStatus toolStatus(Map<String, Object> data) {
        if (data.get("result") instanceof Map<?, ?> result) {
            for (var state : ToolResultState.values()) {
                if (state == ToolResultState.RUNNING || !state.getValue().equals(result.get("state"))) {
                    continue;
                }
                return switch (state) {
                    case SUCCESS -> ChatExecutionStatus.COMPLETED;
                    case ERROR, DENIED -> ChatExecutionStatus.FAILED;
                    case INTERRUPTED -> ChatExecutionStatus.INTERRUPTED;
                    case RUNNING -> ChatExecutionStatus.RUNNING;
                };
            }
        }
        if (data.get("observation") instanceof Map<?, ?> observation) {
            for (var state : ActionObservation.Status.values()) {
                if (!state.name().equals(observation.get("status"))) {
                    continue;
                }
                return switch (state) {
                    case RETURNED -> ChatExecutionStatus.COMPLETED;
                    case FAILED, DENIED -> ChatExecutionStatus.FAILED;
                    case SUSPENDED -> ChatExecutionStatus.WAITING;
                    case INTERRUPTED -> ChatExecutionStatus.INTERRUPTED;
                    case STARTED -> ChatExecutionStatus.RUNNING;
                };
            }
        }
        return ChatExecutionStatus.INTERRUPTED;
    }

    private ChatExecutionStatus status(String value) {
        return switch (NativeChatStatus.fromValue(value)) {
            case COMPLETED -> ChatExecutionStatus.COMPLETED;
            case SUSPENDED -> ChatExecutionStatus.WAITING;
            case INTERRUPTED, CANCELLED -> ChatExecutionStatus.INTERRUPTED;
            default -> ChatExecutionStatus.FAILED;
        };
    }
}
