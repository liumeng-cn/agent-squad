package com.agentsquad.squad.converter;

import com.agentsquad.squad.agent.tool.AskUserTool;
import com.agentsquad.squad.enums.ChatExecutionStatus;
import com.agentsquad.squad.enums.ChatInputStatus;
import com.agentsquad.squad.enums.ChatMessageRole;
import com.agentsquad.squad.enums.NativeChatContentType;
import com.agentsquad.squad.enums.NativeChatEventType;
import com.agentsquad.squad.enums.NativeChatInteractionKind;
import com.agentsquad.squad.enums.NativeChatModelPurpose;
import com.agentsquad.squad.enums.NativeChatCommandType;
import com.agentsquad.squad.enums.NativeChatStatus;
import com.agentsquad.squad.model.bo.ChatProjectionBO;
import com.agentsquad.squad.model.vo.ChatActivityVO;
import com.agentsquad.squad.model.vo.ChatDeltaVO;
import com.agentsquad.squad.model.vo.ChatHistoryMessageVO;
import com.agentsquad.squad.model.vo.ChatInputVO;
import com.agentsquad.squad.model.vo.ChatInteractionVO;
import com.agentsquad.squad.model.vo.ChatSessionVO;
import com.agentsquad.squad.model.vo.ChatThinkingVO;
import com.agentsquad.squad.utils.ChatContentBlocks;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentStartEvent;
import io.agentscope.core.event.ModelCallStartEvent;
import io.agentscope.core.event.RequireExternalExecutionEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.observation.ActionObservation;
import io.agentscope.core.session.SessionEvent;
import io.agentscope.core.session.SessionInbox;
import io.agentscope.core.session.SessionLog;
import io.agentscope.core.util.JsonUtils;
import org.springframework.beans.BeanUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 原生会话公开投影器
 * <p>
 * 按已提交事件与输入收据维护一个对话的公开状态：建立时全量重放一次，之后每次推进只处理新增事件并产出增量变化。
 * 只解析协议载荷，不公开提示词、工具参数或原始结果；快照与增量共用投影中的消息对象，后续变化由更新的增量覆盖。
 */
public final class ChatSessionProjector {
    private final SessionLog log;
    private final String sessionId;
    private final Map<String, String> activityAliases;
    private final ChatProjectionBO projection = new ChatProjectionBO();
    private final Map<String, ChatInputVO> inputs = new LinkedHashMap<>();
    private final Set<String> acceptedCommands = new LinkedHashSet<>();
    private final List<String> answeredRequestIds = new ArrayList<>();
    private final List<ChatInteractionVO> interactions = new ArrayList<>();
    private final List<SessionInbox.Command> pendingSubmits = new ArrayList<>();
    private final Map<String, StringBuilder> committedTextByReply = new LinkedHashMap<>();
    private final Map<String, StringBuilder> committedThinkingByKey = new LinkedHashMap<>();
    private final Set<String> liveClearedStages = new LinkedHashSet<>();
    private final Deque<String> unadoptedLiveThinkingKeys = new ArrayDeque<>();
    private final Map<String, String> liveToCommittedThinkingKey = new LinkedHashMap<>();
    private Map<String, String> rejectedCommands = Map.of();
    private String turnId;
    private String runId;
    private ChatExecutionStatus status = ChatExecutionStatus.IDLE;
    private boolean leaseActive;
    private String queuedCommandId;
    private boolean interactionsChanged;
    private long eventSeq;
    private long inputSeq;
    private int liveThinkingSeq;
    private int liveReplySeq;
    private String currentLiveThinkingKey;

    public ChatSessionProjector(SessionLog log, String sessionId, Map<String, String> activityAliases) {
        this.log = log;
        this.sessionId = sessionId;
        this.activityAliases = activityAliases == null ? Map.of() : activityAliases;
        advance();
    }

    /**
     * 当前是否处于执行或排队中，决定订阅链路的轮询间隔。
     */
    public synchronized boolean executing() {
        return leaseActive || status == ChatExecutionStatus.RUNNING || status == ChatExecutionStatus.QUEUED;
    }

    /**
     * 读取完整公开快照，供首次读取与订阅首帧使用。
     */
    public synchronized ChatSessionVO snapshot() {
        var result = new ChatSessionVO();
        result.setSessionId(sessionId);
        result.setCursor(eventSeq);
        result.setInputCursor(inputSeq);
        result.setTurnId(turnId);
        result.setRunId(runId);
        result.setStatus(status);
        for (ChatHistoryMessageVO message : projection.getMessages().values()) {
            result.getMessages().add(copy(message));
        }
        result.setInputs(new ArrayList<>(inputs.values()));
        result.setInteractions(new ArrayList<>(interactions));
        result.setAcceptedInputIds(new ArrayList<>(acceptedCommands));
        result.setAnsweredRequestIds(new ArrayList<>(answeredRequestIds));
        return result;
    }

    /**
     * 处理新增事件与输入收据，返回本次变化；日志与租约均未变化时返回空。
     */
    public synchronized ChatDeltaVO advance() {
        var head = log.head();
        boolean leaseActive = head.owner() != null && head.leaseUntil() > System.currentTimeMillis();
        long inputHead = log.inbox().head().seq();
        if (head.seq() == eventSeq && inputHead == inputSeq && leaseActive == this.leaseActive) {
            return null;
        }
        this.leaseActive = leaseActive;
        projection.getTouched().clear();

        var delta = new ChatDeltaVO();
        applyEvents(head.seq());
        applyInbox(inputHead, delta);
        applyLease();
        promotePendingSubmit();

        delta.setCursor(eventSeq);
        delta.setInputCursor(inputSeq);
        delta.setTurnId(turnId);
        delta.setRunId(runId);
        delta.setStatus(status);
        for (String id : projection.getTouched()) {
            delta.getMessages().add(copy(projection.getMessages().get(id)));
        }
        if (interactionsChanged) {
            delta.setInteractions(new ArrayList<>(interactions));
            interactionsChanged = false;
        }
        return delta;
    }

    /**
     * 仅推进输入收件箱（发送/停止/恢复/回答后异步触发），不扫描执行事件日志。
     */
    public synchronized ChatDeltaVO advanceInbox() {
        long inputHead = log.inbox().head().seq();
        if (inputHead == inputSeq) {
            return null;
        }
        projection.getTouched().clear();
        var delta = new ChatDeltaVO();
        applyInbox(inputHead, delta);
        promotePendingSubmit();
        return finalizeDelta(delta);
    }

    /**
     * 直接应用底座已提交事件（来自 SessionExportSink），推进权威游标且不产生任何数据库查询。
     */
    public synchronized ChatDeltaVO applyCommittedEvent(SessionEvent event) {
        if (event == null || event.seq() <= eventSeq) {
            return null;
        }
        projection.getTouched().clear();
        var delta = new ChatDeltaVO();
        if (NativeChatEventType.fromValue(event.type()) == NativeChatEventType.INPUT_STARTED) {
            projection.getStartedCommands().add(String.valueOf(event.data().get("commandId")));
        }
        apply(event);
        eventSeq = event.seq();
        leaseActive = status == ChatExecutionStatus.RUNNING;
        var reply = projection.getActiveReplies().get(event.turnId());
        if (reply != null) {
            projection.getTouched().add(reply.getId());
        }
        refreshInputs(delta);
        settleQueued();
        promotePendingSubmit();
        return finalizeDelta(delta);
    }

    /**
     * 直接应用智能体实时流式事件（来自 MiddlewareBase.onAgent），毫秒级产出增量且零查库。
     */
    public synchronized ChatDeltaVO applyLiveEvent(String liveTurnId, String liveRunId, AgentEvent event) {
        if (event == null) {
            return null;
        }
        String effectiveTurnId = (liveTurnId != null && !liveTurnId.isBlank()) ? liveTurnId : turnId;
        String effectiveRunId = (liveRunId != null && !liveRunId.isBlank()) ? liveRunId : runId;
        if (isSubagentLiveEvent(event, effectiveRunId)
                && !(event instanceof ToolCallStartEvent)
                && !(event instanceof ToolResultEndEvent)) {
            return null;
        }
        projection.getTouched().clear();
        boolean changed = false;

        if (event instanceof AgentStartEvent) {
            if (effectiveTurnId != null) {
                turnId = effectiveTurnId;
                projection.getFinishedTurns().remove(effectiveTurnId);
                projection.getActiveReplies().remove(effectiveTurnId);
            }
            if (effectiveRunId != null) {
                runId = effectiveRunId;
            }
            status = ChatExecutionStatus.RUNNING;
            leaseActive = true;
            currentLiveThinkingKey = null;
            if (effectiveTurnId != null) {
                var reply = liveReply(effectiveTurnId, effectiveRunId, System.currentTimeMillis());
                projection.getTouched().add(reply.getId());
            }
            changed = true;
        } else if (event instanceof ModelCallStartEvent) {
            if (effectiveTurnId != null) {
                var current = projection.getActiveReplies().get(effectiveTurnId);
                if (current != null && current.getStatus() == ChatExecutionStatus.RUNNING
                        && !current.getActivities().isEmpty()) {
                    current.setContent("");
                    committedTextByReply.remove(current.getId());
                    liveClearedStages.add(current.getId() + ":" + current.getActivities().size());
                    projection.getTouched().add(current.getId());
                    changed = true;
                }
                currentLiveThinkingKey = null;
            }
        } else if (event instanceof TextBlockDeltaEvent textDelta) {
            String chunk = textDelta.getDelta();
            if (chunk != null && !chunk.isEmpty() && effectiveTurnId != null) {
                var reply = liveReply(effectiveTurnId, effectiveRunId, System.currentTimeMillis());
                reply.setContent((reply.getContent() == null ? "" : reply.getContent()) + chunk);
                projection.getTouched().add(reply.getId());
                changed = true;
            }
        } else if (event instanceof ThinkingBlockDeltaEvent thinkingDelta) {
            String chunk = thinkingDelta.getDelta();
            if (chunk != null && !chunk.isEmpty() && effectiveTurnId != null) {
                var reply = liveReply(effectiveTurnId, effectiveRunId, System.currentTimeMillis());
                if (currentLiveThinkingKey == null) {
                    currentLiveThinkingKey = "live-thinking:" + (++liveThinkingSeq);
                    unadoptedLiveThinkingKeys.addLast(currentLiveThinkingKey);
                }
                String resolvedKey = liveToCommittedThinkingKey.getOrDefault(
                        currentLiveThinkingKey, currentLiveThinkingKey);
                var block = thinkingBlock(reply, resolvedKey);
                block.setContent((block.getContent() == null ? "" : block.getContent()) + chunk);
                projection.getTouched().add(reply.getId());
                changed = true;
            }
        } else if (event instanceof ToolCallStartEvent toolStart) {
            if (effectiveTurnId != null && toolStart.getToolCallId() != null) {
                var reply = liveReply(effectiveTurnId, effectiveRunId, System.currentTimeMillis());
                boolean exists = reply.getActivities().stream()
                        .anyMatch(item -> toolStart.getToolCallId().equals(item.getId()));
                if (!exists) {
                    var activity = new ChatActivityVO();
                    activity.setId(toolStart.getToolCallId());
                    String name = toolStart.getToolCallName() == null ? "工具调用" : toolStart.getToolCallName();
                    activity.setTitle(activityAliases.getOrDefault(name, name));
                    activity.setStartedAt(System.currentTimeMillis());
                    reply.getActivities().add(activity);
                    projection.getTouched().add(reply.getId());
                    changed = true;
                }
            }
        } else if (event instanceof ToolResultEndEvent toolEnd) {
            if (effectiveTurnId != null && toolEnd.getToolCallId() != null) {
                var reply = projection.getActiveReplies().get(effectiveTurnId);
                if (reply != null) {
                    for (var activity : reply.getActivities()) {
                        if (toolEnd.getToolCallId().equals(activity.getId())) {
                            activity.setStatus(mapToolResultState(toolEnd.getState()));
                            activity.setFinishedAt(System.currentTimeMillis());
                            projection.getTouched().add(reply.getId());
                            changed = true;
                        }
                    }
                }
            }
        } else if (event instanceof RequireExternalExecutionEvent externalReq) {
            if (effectiveTurnId != null && externalReq.getToolCalls() != null) {
                for (ToolUseBlock call : externalReq.getToolCalls()) {
                    if (call != null && AskUserTool.NAME.equals(call.getName())
                            && call.getInput() != null
                            && call.getInput().get("question") instanceof String question) {
                        var interaction = new ChatInteractionVO();
                        interaction.setRequestId(call.getId());
                        interaction.setTurnId(effectiveTurnId);
                        interaction.setQuestion(question);
                        if (call.getInput().get("options") instanceof Iterable<?> options) {
                            for (var option : options) {
                                if (option instanceof String text) {
                                    interaction.getOptions().add(text);
                                }
                            }
                        }
                        interactions.removeIf(item -> item.getRequestId().equals(interaction.getRequestId()));
                        interactions.add(interaction);
                        interactionsChanged = true;
                        status = ChatExecutionStatus.WAITING;
                        changed = true;
                    }
                }
            }
        } else if (event instanceof AgentEndEvent) {
            if (status == ChatExecutionStatus.RUNNING || status == ChatExecutionStatus.QUEUED) {
                long now = System.currentTimeMillis();
                status = ChatExecutionStatus.COMPLETED;
                leaseActive = false;
                if (effectiveTurnId != null) {
                    projection.getFinishedTurns().add(effectiveTurnId);
                    var reply = projection.getActiveReplies().get(effectiveTurnId);
                    if (reply != null && reply.getStatus() == ChatExecutionStatus.RUNNING) {
                        reply.setStatus(ChatExecutionStatus.COMPLETED);
                        reply.setFinishedAt(now);
                        for (var activity : reply.getActivities()) {
                            if (activity.getStatus() == ChatExecutionStatus.RUNNING) {
                                activity.setStatus(ChatExecutionStatus.COMPLETED);
                                activity.setFinishedAt(now);
                            }
                        }
                        projection.getTouched().add(reply.getId());
                    }
                }
                changed = true;
            }
        }

        if (!changed) {
            return null;
        }
        return finalizeDelta(new ChatDeltaVO());
    }

    private boolean isSubagentLiveEvent(AgentEvent event, String masterRunId) {
        Map<String, Object> metadata = event.getMetadata();
        if (metadata != null
                && (metadata.containsKey(AgentEvent.METADATA_PARENT_SESSION_ID)
                || metadata.containsKey(AgentEvent.METADATA_TASK_ID))) {
            return true;
        }
        var execution = event.getExecution();
        if (execution == null) {
            return false;
        }
        if (execution.sessionId() != null && !execution.sessionId().isBlank()
                && !execution.sessionId().equals(sessionId)) {
            return true;
        }
        return execution.runId() != null && !execution.runId().isBlank()
                && masterRunId != null && !masterRunId.isBlank()
                && !execution.runId().equals(masterRunId);
    }

    private ChatDeltaVO finalizeDelta(ChatDeltaVO delta) {
        delta.setCursor(eventSeq);
        delta.setInputCursor(inputSeq);
        delta.setTurnId(turnId);
        delta.setRunId(runId);
        delta.setStatus(status);
        for (String id : projection.getTouched()) {
            ChatHistoryMessageVO msg = projection.getMessages().get(id);
            if (msg != null) {
                delta.getMessages().add(copy(msg));
            }
        }
        if (interactionsChanged) {
            delta.setInteractions(new ArrayList<>(interactions));
            interactionsChanged = false;
        }
        return delta;
    }

    private ChatHistoryMessageVO liveReply(String targetTurnId, String targetRunId, long startedAt) {
        var existing = projection.getActiveReplies().get(targetTurnId);
        if (existing != null && existing.getStatus() == ChatExecutionStatus.RUNNING) {
            return existing;
        }
        String runKey = targetRunId != null ? targetRunId : "live";
        String id = "assistant:" + targetTurnId + ":" + runKey;
        var message = projection.getMessages().get(id);
        // 插话或问答回复结束后旧段已收口，继续输出时需创建新气泡，避免混回旧气泡上方。
        if (message != null && message.getStatus() != ChatExecutionStatus.RUNNING) {
            id = "assistant:" + targetTurnId + ":" + runKey + ":" + (++liveReplySeq);
            message = projection.getMessages().get(id);
        }
        if (message == null) {
            message = new ChatHistoryMessageVO();
            message.setId(id);
            message.setTurnId(targetTurnId);
            message.setRole(ChatMessageRole.ASSISTANT);
            message.setStartedAt(startedAt);
            publish(message);
        }
        projection.getActiveReplies().put(targetTurnId, message);
        return message;
    }

    private ChatExecutionStatus mapToolResultState(ToolResultState state) {
        if (state == null) {
            return ChatExecutionStatus.COMPLETED;
        }
        return switch (state) {
            case SUCCESS -> ChatExecutionStatus.COMPLETED;
            case ERROR, DENIED -> ChatExecutionStatus.FAILED;
            case INTERRUPTED -> ChatExecutionStatus.INTERRUPTED;
            case RUNNING -> ChatExecutionStatus.RUNNING;
        };
    }

    /**
     * 下发前拷贝消息，避免后台推进与 JSON 序列化同时访问内部列表
     */
    private ChatHistoryMessageVO copy(ChatHistoryMessageVO source) {
        var target = new ChatHistoryMessageVO();
        BeanUtils.copyProperties(source, target);
        target.setActivities(new ArrayList<>(source.getActivities()));
        target.setThinkingBlocks(new ArrayList<>(source.getThinkingBlocks()));
        target.setAttachments(new ArrayList<>(source.getAttachments()));
        return target;
    }

    private void applyEvents(long through) {
        for (var event : log.scan(eventSeq, through)) {
            if (NativeChatEventType.fromValue(event.type()) == NativeChatEventType.INPUT_STARTED) {
                projection.getStartedCommands().add(String.valueOf(event.data().get("commandId")));
            }
            apply(event);
            eventSeq = event.seq();
            // 回复正文、思考块与工具状态都直接改在当前回复上，推进后统一标记为已变化
            var reply = projection.getActiveReplies().get(event.turnId());
            if (reply != null) {
                projection.getTouched().add(reply.getId());
            }
        }
    }

    private void applyInbox(long through, ChatDeltaVO delta) {
        if (through != inputSeq) {
            inputSeq = through;
            var inbox = new SessionInbox(log).snapshot();
            rejectedCommands = inbox.rejected();
            for (var command : inbox.commands()) {
                if (!acceptedCommands.add(command.id())) {
                    continue;
                }
                delta.getAcceptedInputIds().add(command.id());
                var kind = NativeChatCommandType.fromValue(command.kind());
                if (kind == NativeChatCommandType.RESPOND) {
                    applyAnswer(command, delta);
                } else if (kind == NativeChatCommandType.SUBMIT) {
                    applySubmit(command);
                } else if (kind == NativeChatCommandType.STEER) {
                    applySteer(command);
                } else if (kind == NativeChatCommandType.RESUME) {
                    applyResume(command);
                }
            }
        }
        refreshInputs(delta);
        settleQueued();
    }

    /**
     * 继续命令受理后、首个事件写入前，原生恢复会长时间持有写入租约，期间按排队中展示，避免页面仍提示可继续。
     */
    private void applyResume(SessionInbox.Command command) {
        boolean pending = !projection.getStartedCommands().contains(command.id()) && !rejectedCommands.containsKey(command.id());
        if (pending && command.turnId().equals(turnId)
                && (status == ChatExecutionStatus.INTERRUPTED || status == ChatExecutionStatus.FAILED)) {
            status = ChatExecutionStatus.QUEUED;
            queuedCommandId = command.id();
        }
    }

    /**
     * 仅因写入租约排队而租约已释放，或排队命令被原生拒绝时，回到中断态。
     */
    private void settleQueued() {
        if (status != ChatExecutionStatus.QUEUED) {
            return;
        }
        boolean abandoned = queuedCommandId == null ? !leaseActive : rejectedCommands.containsKey(queuedCommandId);
        if (abandoned) {
            status = ChatExecutionStatus.INTERRUPTED;
            queuedCommandId = null;
        }
    }

    private void applyAnswer(SessionInbox.Command command, ChatDeltaVO delta) {
        if (rejectedCommands.containsKey(command.id())) {
            return;
        }
        answeredRequestIds.addAll(command.requestIds());
        delta.getAnsweredRequestIds().addAll(command.requestIds());
        if (interactions.removeIf(item -> command.requestIds().contains(item.getRequestId()))) {
            interactionsChanged = true;
        }
        if (!projection.getStartedCommands().contains(command.id()) && status == ChatExecutionStatus.WAITING) {
            status = ChatExecutionStatus.QUEUED;
            queuedCommandId = command.id();
        }
    }

    private void applySubmit(SessionInbox.Command command) {
        addUserMessages(command.messages(), command.turnId());
        boolean rejected = rejectedCommands.containsKey(command.id());
        boolean started = projection.getStartedCommands().contains(command.id());
        if (rejected || started) {
            return;
        }
        if (turnId == null || status == ChatExecutionStatus.COMPLETED) {
            turnId = command.turnId();
            status = ChatExecutionStatus.QUEUED;
            queuedCommandId = command.id();
        } else {
            // 上一轮尚未结束时先记录，待其结束后再排入执行
            pendingSubmits.add(command);
        }
    }

    private void applySteer(SessionInbox.Command command) {
        var input = new ChatInputVO();
        input.setId(command.id());
        input.setTurnId(command.turnId());
        StringBuilder content = new StringBuilder();
        var messageIds = new ArrayList<String>();
        for (var message : command.messages()) {
            messageIds.add(message.getId());
            content.append(message.getTextContent());
        }
        input.setMessageIds(messageIds);
        input.setContent(content.toString());
        inputs.put(input.getId(), input);
        addUserMessages(command.messages(), command.turnId());
    }

    private void refreshInputs(ChatDeltaVO delta) {
        for (var input : inputs.values()) {
            var next = inputStatus(input);
            if (input.getStatus() == next) {
                continue;
            }
            input.setStatus(next);
            delta.getInputs().add(input);
        }
    }

    private ChatInputStatus inputStatus(ChatInputVO input) {
        String commandId = input.getId();
        if (projection.getAppliedInputs().contains(commandId)) {
            return ChatInputStatus.APPLIED;
        }
        if (projection.getFinishedTurns().contains(input.getTurnId()) || rejectedCommands.containsKey(commandId)) {
            return ChatInputStatus.UNAPPLIED;
        }
        return ChatInputStatus.ACCEPTED;
    }

    /**
     * 执行租约失效后把运行中的轮次判为中断，恢复执行时由新事件重新置为运行中；
     * 中断或失败的轮次若又有活跃写入租约，说明原生正在收尾或恢复，按排队中展示。
     */
    private void applyLease() {
        if (status == ChatExecutionStatus.RUNNING) {
            if (leaseActive) {
                return;
            }
            status = ChatExecutionStatus.INTERRUPTED;
            var reply = projection.getActiveReplies().get(turnId);
            if (reply != null) {
                reply.setStatus(ChatExecutionStatus.INTERRUPTED);
                projection.getTouched().add(reply.getId());
            }
        } else if (leaseActive && (status == ChatExecutionStatus.INTERRUPTED || status == ChatExecutionStatus.FAILED)) {
            status = ChatExecutionStatus.QUEUED;
            queuedCommandId = null;
        }
    }

    private void promotePendingSubmit() {
        if (pendingSubmits.isEmpty() || turnId != null && status != ChatExecutionStatus.COMPLETED) {
            return;
        }
        var iterator = pendingSubmits.iterator();
        while (iterator.hasNext()) {
            var command = iterator.next();
            boolean abandoned = rejectedCommands.containsKey(command.id())
                    || projection.getStartedCommands().contains(command.id());
            if (abandoned) {
                iterator.remove();
                continue;
            }
            turnId = command.turnId();
            status = ChatExecutionStatus.QUEUED;
            queuedCommandId = command.id();
            iterator.remove();
            return;
        }
    }

    private void apply(SessionEvent event) {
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
        if (eventType == NativeChatEventType.USER_MESSAGE && data.get("message") != null) {
            var message = JsonUtils.getJsonCodec().convertValue(data.get("message"), Msg.class);
            if (!isInternalSdkUserMessage(message)) {
                addUserMessages(List.of(message), event.turnId());
                if (event.turnId() != null) {
                    finishActiveReplyBeforeNewUserInput(event);
                }
            }
        }
        if (event.turnId() == null) {
            return;
        }
        if (eventType == NativeChatEventType.RUN_START) {
            boolean sameLiveRun = event.turnId().equals(turnId)
                    && event.executionRunId() != null
                    && event.executionRunId().equals(runId)
                    && projection.getActiveReplies().containsKey(event.turnId());
            turnId = event.turnId();
            runId = event.executionRunId();
            status = ChatExecutionStatus.RUNNING;
            projection.getFinishedTurns().remove(event.turnId());
            // 恢复执行使用新的回复段，旧执行的中断状态和正文保留；同一次实时执行已建段时直接复用。
            if (!sameLiveRun) {
                projection.getActiveReplies().remove(event.turnId());
            }
        }
        switch (eventType) {
            case INTERACTION_REQUESTED -> addQuestion(event);
            case INTERACTION_RESOLVED -> resolveQuestion(event);
            case MODEL_PREPARED -> {
                if (NativeChatModelPurpose.fromValue(data.get("purpose")) == NativeChatModelPurpose.REASONING) {
                    startModelReply(event, String.valueOf(data.get("modelCallId")));
                }
            }
            case MODEL_CHUNK -> appendChunk(event);
            case TURN_OUTPUT -> {
                if (data.get("message") != null) {
                    var message = JsonUtils.getJsonCodec().convertValue(data.get("message"), Msg.class);
                    var reply = reply(event);
                    // 中断兜底输出不覆盖已经流式展示的正文
                    boolean incomplete = "incomplete".equals(String.valueOf(data.get("status")));
                    if (!incomplete || reply.getContent() == null || reply.getContent().isEmpty()) {
                        reply.setContent(message.getTextContent());
                    }
                }
            }
            case TOOL_REQUESTED -> {
                String toolCallId = String.valueOf(data.get("toolCallId"));
                String title = resolveActivityTitle(data.get("call"));
                var reply = reply(event);
                var existing = reply.getActivities().stream()
                        .filter(item -> toolCallId.equals(item.getId()))
                        .findFirst()
                        .orElse(null);
                if (existing != null) {
                    existing.setTitle(title);
                } else {
                    var activity = new ChatActivityVO();
                    activity.setId(toolCallId);
                    activity.setTitle(title);
                    activity.setStartedAt(event.occurredAt());
                    reply.getActivities().add(activity);
                }
            }
            case ACTION_END -> {
                var id = String.valueOf(data.get("toolCallId"));
                for (var activity : reply(event).getActivities()) {
                    if (activity.getId().equals(id)) {
                        activity.setStatus(toolStatus(data));
                        activity.setFinishedAt(event.occurredAt());
                    }
                }
            }
            case RUN_END, TURN_CANCELLED -> finishTurn(event, eventType == NativeChatEventType.TURN_CANCELLED);
            default -> {
            }
        }
    }

    /**
     * 取消事件晚于执行结束时，终态与结束时间以 RUN_END 为准，避免计时漂移。
     */
    private void finishTurn(SessionEvent event, boolean cancelled) {
        var reply = reply(event);
        var outcome = status(String.valueOf(event.data().get("status")));
        boolean finalized = cancelled && reply.getFinishedAt() != null;
        if (!finalized) {
            reply.setStatus(outcome);
            reply.setFinishedAt(event.occurredAt());
        }
        for (var activity : reply.getActivities()) {
            if (activity.getStatus() == ChatExecutionStatus.RUNNING) {
                activity.setStatus(outcome == ChatExecutionStatus.WAITING
                        ? ChatExecutionStatus.WAITING : ChatExecutionStatus.INTERRUPTED);
                activity.setFinishedAt(event.occurredAt());
            }
        }
        projection.getFinishedTurns().add(event.turnId());
        if (!finalized && event.turnId().equals(turnId)) {
            status = outcome;
        }
    }

    private void publish(ChatHistoryMessageVO message) {
        projection.getMessages().put(message.getId(), message);
        projection.getTouched().add(message.getId());
    }

    private String resolveActivityTitle(Object rawCall) {
        if (!(rawCall instanceof Map<?, ?> callMap)) {
            return "工具调用";
        }
        String name = String.valueOf(callMap.get("name"));
        if ("agent_spawn".equals(name) && callMap.get("input") instanceof Map<?, ?> inputMap) {
            for (String key : List.of("agent_id", "subagent_type", "agent", "name", "role", "label")) {
                Object target = inputMap.get(key);
                if (target != null) {
                    String targetKey = String.valueOf(target).trim();
                    if (!targetKey.isEmpty()) {
                        String alias = activityAliases.getOrDefault(targetKey, targetKey);
                        return "委派：" + alias;
                    }
                }
            }
        }
        return activityAliases.getOrDefault(name, name);
    }

    private void addQuestion(SessionEvent event) {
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
        interactions.removeIf(item -> item.getRequestId().equals(interaction.getRequestId()));
        interactions.add(interaction);
        interactionsChanged = true;
    }

    private void resolveQuestion(SessionEvent event) {
        String requestId = String.valueOf(event.data().get("requestId"));
        var interaction = interactions.stream()
                .filter(item -> item.getRequestId().equals(requestId)).findFirst().orElse(null);
        if (interaction == null) {
            return;
        }
        interactions.remove(interaction);
        interactionsChanged = true;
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
        publish(message);
        finishActiveReplyBeforeNewUserInput(event);
    }

    private void appendChunk(SessionEvent event) {
        var data = event.data();
        if (NativeChatModelPurpose.fromValue(data.get("purpose")) != NativeChatModelPurpose.REASONING || data.get("chunk") == null) {
            return;
        }
        if (!(data.get("chunk") instanceof Map<?, ?> chunk)
                || !(chunk.get("content") instanceof Iterable<?> blocks)) {
            return;
        }
        String callId = String.valueOf(data.get("modelCallId"));
        var reply = activeModelReply(event, callId);
        var committedText = committedTextByReply.computeIfAbsent(reply.getId(), ignored -> new StringBuilder());
        for (var raw : blocks) {
            if (!(raw instanceof Map<?, ?> block)) {
                continue;
            }
            var type = NativeChatContentType.fromValue(block.get("type"));
            if (type == NativeChatContentType.TEXT && block.get("text") instanceof String text) {
                committedText.append(text);
                // 实时流已抢先追加过同段正文时不重复拼接，仅当已提交文本更长时追平
                String current = reply.getContent() == null ? "" : reply.getContent();
                if (committedText.length() > current.length()) {
                    reply.setContent(committedText.toString());
                }
            } else if (type == NativeChatContentType.THINKING
                    && block.get("thinking") instanceof String thinking && !thinking.isEmpty()) {
                var target = adoptOrCreateThinkingBlock(reply, callId);
                var committedThinking = committedThinkingByKey.computeIfAbsent(
                        reply.getId() + ":" + callId, ignored -> new StringBuilder());
                committedThinking.append(thinking);
                String current = target.getContent() == null ? "" : target.getContent();
                if (committedThinking.length() > current.length()) {
                    target.setContent(committedThinking.toString());
                }
            }
        }
    }

    /**
     * 已提交思考块到达时，优先认领尚未绑定的实时思考块并对齐为权威 modelCallId，避免页面出现两条重复思考。
     */
    private ChatThinkingVO adoptOrCreateThinkingBlock(ChatHistoryMessageVO reply, String callId) {
        for (var block : reply.getThinkingBlocks()) {
            if (callId.equals(block.getModelCallId())) {
                return block;
            }
        }
        while (!unadoptedLiveThinkingKeys.isEmpty()) {
            String liveKey = unadoptedLiveThinkingKeys.pollFirst();
            for (var block : reply.getThinkingBlocks()) {
                if (liveKey.equals(block.getModelCallId())) {
                    block.setModelCallId(callId);
                    liveToCommittedThinkingKey.put(liveKey, callId);
                    return block;
                }
            }
        }
        return thinkingBlock(reply, callId);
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

    private void addUserMessages(Iterable<Msg> messages, String turnId) {
        for (var message : messages) {
            if (isInternalSdkUserMessage(message) || projection.getMessages().containsKey(message.getId())) {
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
            publishUserBeforeTurnReply(item, turnId);
        }
    }

    /**
     * 若同轮次实时助手占位气泡先于用户消息到达，将用户消息插入到首个同轮次助手消息之前，保证展示顺序始终为先问后答。
     */
    private void publishUserBeforeTurnReply(ChatHistoryMessageVO userMessage, String targetTurnId) {
        if (targetTurnId == null || targetTurnId.isBlank()) {
            publish(userMessage);
            return;
        }
        Map<String, ChatHistoryMessageVO> current = projection.getMessages();
        boolean hasUserForTurn = current.values().stream()
                .anyMatch(msg -> targetTurnId.equals(msg.getTurnId()) && msg.getRole() == ChatMessageRole.USER);
        boolean hasAssistantForTurn = current.values().stream()
                .anyMatch(msg -> targetTurnId.equals(msg.getTurnId()) && msg.getRole() == ChatMessageRole.ASSISTANT);
        if (hasUserForTurn || !hasAssistantForTurn) {
            publish(userMessage);
            return;
        }
        Map<String, ChatHistoryMessageVO> reordered = new LinkedHashMap<>();
        boolean inserted = false;
        for (Map.Entry<String, ChatHistoryMessageVO> entry : current.entrySet()) {
            ChatHistoryMessageVO existing = entry.getValue();
            if (!inserted && targetTurnId.equals(existing.getTurnId())
                    && existing.getRole() == ChatMessageRole.ASSISTANT) {
                reordered.put(userMessage.getId(), userMessage);
                inserted = true;
            }
            reordered.put(entry.getKey(), existing);
        }
        if (!inserted) {
            reordered.put(userMessage.getId(), userMessage);
        }
        current.clear();
        current.putAll(reordered);
        projection.getTouched().add(userMessage.getId());
    }

    /**
     * 过滤 AgentScope SDK 内部注入的上下文压缩摘要和系统提醒消息，避免伪装成用户气泡展示到右侧。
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
    private void startModelReply(SessionEvent event, String callId) {
        var current = projection.getActiveReplies().get(event.turnId());
        if (current != null && current.getStatus() == ChatExecutionStatus.RUNNING) {
            // 工具调用后的新一轮推理开始前清空上一轮模型附带的过渡文本，避免最终正文与过渡文本重复拼接
            if (!current.getActivities().isEmpty()) {
                committedTextByReply.remove(current.getId());
                if (!liveClearedStages.remove(current.getId() + ":" + current.getActivities().size())) {
                    current.setContent("");
                }
            }
            return;
        }
        modelReply(event, callId);
    }

    private ChatHistoryMessageVO activeModelReply(SessionEvent event, String callId) {
        var current = projection.getActiveReplies().get(event.turnId());
        if (current != null && current.getStatus() == ChatExecutionStatus.RUNNING) {
            return current;
        }
        return modelReply(event, callId);
    }

    private void finishActiveReplyBeforeNewUserInput(SessionEvent event) {
        var previous = projection.getActiveReplies().remove(event.turnId());
        if (previous != null && previous.getStatus() == ChatExecutionStatus.RUNNING) {
            previous.setStatus(ChatExecutionStatus.COMPLETED);
            previous.setFinishedAt(event.occurredAt());
            committedTextByReply.remove(previous.getId());
            projection.getTouched().add(previous.getId());
        }
    }

    private ChatHistoryMessageVO modelReply(SessionEvent event, String callId) {
        var id = "assistant:" + event.turnId() + ":" + callId;
        var message = projection.getMessages().get(id);
        if (message == null) {
            message = createReply(event, id);
            publish(message);
        }
        projection.getActiveReplies().put(event.turnId(), message);
        return message;
    }

    private ChatHistoryMessageVO reply(SessionEvent event) {
        var message = projection.getActiveReplies().get(event.turnId());
        if (message == null) {
            message = createReply(event, "assistant:" + event.turnId() + ":" + event.executionRunId());
            publish(message);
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
