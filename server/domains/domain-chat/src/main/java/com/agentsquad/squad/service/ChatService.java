package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.model.bo.TurnLeaseAcquireBO;
import com.agentsquad.squad.model.bo.TurnLeaseBO;
import com.agentsquad.squad.config.properties.TurnLeaseProperties;
import com.agentsquad.squad.model.dto.ChatInterruptDTO;
import com.agentsquad.squad.model.dto.ChatMessageDTO;
import com.agentsquad.squad.model.dto.ChatResumeDTO;
import com.agentsquad.squad.enums.ChatDisposition;
import com.agentsquad.squad.enums.NativeChatStatus;
import com.agentsquad.squad.enums.SteeringRejection;
import com.agentsquad.squad.model.po.ChatConvPO;
import com.agentsquad.squad.utils.ChatContentBlocks;
import com.agentsquad.squad.model.vo.ChatFileVO;
import com.agentsquad.squad.model.vo.ChatReceiptVO;
import io.agentscope.core.message.Msg;
import io.agentscope.core.session.SessionInbox;
import io.agentscope.core.session.SessionRecovery;
import io.agentscope.core.session.SessionTurns;
import io.agentscope.harness.agent.session.AgentSession;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 持续对话服务
 * <p>
 * 通过原生持久命令执行、补充和停止；执行由 SDK 持有，与页面订阅生命周期分离。
 * 新轮次提交前先获取分布式准入租约，冲突由权威账本裁决，不再依赖进程内对象锁。
 */
@Slf4j
@Service
public class ChatService {
    /**
     * 纯图片消息的对话建档标题
     */
    private static final String IMAGE_ONLY_TITLE = "[图片]";

    private static final int STEER_MAX_ATTEMPTS = 4;

    private static final long STEER_RETRY_INTERVAL_MS = 250L;

    @Resource
    private ChatRuntimeService sessionService;

    @Resource
    private ChatConvService convs;

    @Resource
    private ChatFileService chatFileService;

    @Resource
    private TurnLeaseService turnLeases;

    @Resource
    private TurnLeaseProperties leaseProperties;

    /**
     * 优先向页面指定的运行轮次插话；停止后发送新问题时，通过原生恢复接口结束旧轮次。
     * 网络或存储失败不转为提交，防止不确定结果导致重复执行。
     */
    public ChatReceiptVO send(ChatMessageDTO request) {
        requireSendable(request);
        // 按对话标识幂等建档，重试沿用既有目录和原生会话
        String text = textOf(request);
        ChatConvPO conv = convs.register(request.getConvId(), titleOf(text));
        AgentSession session = sessionService.open(conv.getConvId(), request.getInteractionId());

        // 单一路径：正文与已绑定文件统一组装为一条用户消息，无附件时自然只有文本块
        List<ChatFileVO> boundFiles = chatFileService.bindToMessage(
                conv.getTenantId(), conv.getUserId(), conv.getConvId(), conv.getSessionId(),
                request.getInteractionId(), request.getFileIds());
        Msg userMsg = ChatContentBlocks.userMessage(text, boundFiles);

        // 优先补充页面观察到的轮次，成功后不再提交新任务
        if (request.getObservedTurnId() != null) {
            ChatReceiptVO steered = trySteer(conv, session, request, userMsg);
            if (steered != null) {
                return steered;
            }
        }

        if (!leaseProperties.isEnabled()) {
            return submitNewTurn(conv, session, request, userMsg);
        }
        // 轮次已结束时按原生日志终态释放残留租约，避免连续对话被未到期的旧租约挡住
        releaseCompletedLease(conv, session);
        // 准入租约在提交成功后保留至到期，失败时按围栏立即释放
        TurnLeaseBO lease = turnLeases.acquire(leaseCommand(conv, request));
        try {
            ChatReceiptVO receipt = submitNewTurn(conv, session, request, userMsg);
            turnLeases.bindTurn(lease.getFenceToken(), lease.getVersion(), receipt.getTurnId());
            return receipt;
        } catch (RuntimeException exception) {
            turnLeases.release(conv.getSessionId(), lease.getFenceToken(), lease.getVersion());
            throw exception;
        }
    }

    /**
     * 停止请求交给原生 Inbox，返回值只表示接收，不代表工具已停止。
     */
    public boolean interrupt(ChatInterruptDTO request) {
        boolean accepted = sessionService.open(request.getConvId()).interrupt(request.getRunId());
        log.info("聊天停止请求，convId={}，runId={}，accepted={}",
                request.getConvId(), request.getRunId(), accepted);
        return accepted;
    }

    /**
     * 显式继续原轮次；不自动恢复结果未知的工具调用。
     */
    public String resume(ChatResumeDTO request) {
        AgentSession session = sessionService.open(request.getConvId());
        if (!leaseProperties.isEnabled()) {
            return session.resume(request.getTurnId()).commandId();
        }
        ChatConvPO conv = convs.require(request.getConvId());
        releaseCompletedLease(conv, session);
        releaseResumableLease(conv, request.getTurnId());
        TurnLeaseAcquireBO command = leaseCommand(conv, null);
        command.setTurnId(request.getTurnId());
        TurnLeaseBO lease = turnLeases.acquire(command);
        try {
            return session.resume(request.getTurnId()).commandId();
        } catch (RuntimeException exception) {
            turnLeases.release(conv.getSessionId(), lease.getFenceToken(), lease.getVersion());
            throw exception;
        }
    }

    /**
     * 收尾未结束轮次并提交新任务，重试沿用原交互标识。
     */
    /**
     * 尝试向观察到的轮次插话：若上一轮刚入队尚未进入 RUNNING，短重试等待启动；
     * 若期间该轮已结束则返回 null 回落到新轮次提交，超时仍未就绪则返回 409 避免触发前端 500 未决锁定。
     */
    private ChatReceiptVO trySteer(ChatConvPO conv, AgentSession session, ChatMessageDTO request, Msg userMsg) {
        String observedTurnId = request.getObservedTurnId();
        for (int attempt = 1; attempt <= STEER_MAX_ATTEMPTS; attempt++) {
            try {
                var input = session.steer(List.of(userMsg));
                return receipt(conv, request, input.turnId(), input.inputId(), ChatDisposition.STEERING);
            } catch (IllegalStateException e) {
                log.warn("插话失败，convId={}，attempt={}，msg={}", conv.getConvId(), attempt, e.getMessage());
                var rejection = SteeringRejection.fromMessage(e.getMessage());
                if (rejection == SteeringRejection.UNKNOWN) {
                    throw e;
                }
                if (ended(session, observedTurnId)) {
                    return null;
                }
                if (attempt < STEER_MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(STEER_RETRY_INTERVAL_MS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new BusinessException(ApiCode.CONFLICT, "上一条消息正在启动，请稍候片刻再补充要求");
                    }
                }
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "上一条消息正在启动，请稍候片刻再补充要求");
    }

    private ChatReceiptVO submitNewTurn(ChatConvPO conv, AgentSession session, ChatMessageDTO request, Msg userMsg) {
        boolean accepted = hasAcceptedTask(session, request.getInteractionId());
        var latest = SessionTurns.read(session.log()).latest();
        if (!accepted && latest != null) {
            var status = NativeChatStatus.fromValue(latest.status());
            if (status == NativeChatStatus.INTERRUPTED || status == NativeChatStatus.FAILED) {
                SessionRecovery.cancelPending(session.log(), latest.turnId());
            }
        }

        var task = session.submit(request.getInteractionId(), List.of(userMsg));
        return receipt(conv, request, task.turnId(), task.commandId(), ChatDisposition.NEW_TURN);
    }

    /**
     * 正文与附件至少提供其一
     */
    private void requireSendable(ChatMessageDTO request) {
        boolean hasText = request.getMessage() != null && !request.getMessage().isBlank();
        boolean hasFiles = request.getFileIds() != null && !request.getFileIds().isEmpty();
        if (!hasText && !hasFiles) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "消息正文与附件至少填写一个");
        }
    }

    /**
     * 提取正文文本，空时返回空供附件块单独组装
     */
    private String textOf(ChatMessageDTO request) {
        if (request.getMessage() == null || request.getMessage().isBlank()) {
            return null;
        }
        return request.getMessage().trim();
    }

    /**
     * 建档标题：纯图片消息使用固定占位标题
     */
    private String titleOf(String text) {
        return text != null && !text.isBlank() ? text : IMAGE_ONLY_TITLE;
    }

    /**
     * 封装准入租约命令，提交前轮次标识尚未生成时以交互标识占位。
     */
    private TurnLeaseAcquireBO leaseCommand(ChatConvPO conv, ChatMessageDTO request) {
        TurnLeaseAcquireBO command = new TurnLeaseAcquireBO();
        command.setTenantId(conv.getTenantId());
        command.setSessionId(conv.getSessionId());
        command.setConvId(conv.getConvId());
        command.setTurnId(request == null ? null : request.getInteractionId());
        command.setCreatorId(conv.getUserId());
        command.setCreatorName(conv.getCreatorName() == null ? "" : conv.getCreatorName());
        return command;
    }

    /**
     * 原生日志确认租约轮次已结束时主动释放；刚获取未绑定轮次的租约不受影响
     */
    private void releaseCompletedLease(ChatConvPO conv, AgentSession session) {
        TurnLeaseBO active = turnLeases.activeLease(conv.getSessionId());
        if (active == null || active.getTurnId() == null || !ended(session, active.getTurnId())) {
            return;
        }
        log.info("释放已完成轮次的残留租约，convId={}，turnId={}", conv.getConvId(), active.getTurnId());
        turnLeases.release(conv.getSessionId(), active.getFenceToken(), active.getVersion());
    }

    /**
     * 继续本轮前接管本实例残留租约，避免停止后日志未落终态时旧租约挡住恢复
     */
    private void releaseResumableLease(ChatConvPO conv, String turnId) {
        TurnLeaseBO active = turnLeases.activeLease(conv.getSessionId());
        if (active == null || !turnId.equals(active.getTurnId())
                || !turnLeases.getInstanceId().equals(active.getInstanceId())) {
            return;
        }
        log.info("继续本轮前释放本实例残留租约，convId={}，turnId={}", conv.getConvId(), turnId);
        turnLeases.release(conv.getSessionId(), active.getFenceToken(), active.getVersion());
    }

    /**
     * 判断本次发送是否已被接收，避免重试时取消其他轮次
     * <p>
     * 只读输入收件箱命令，不使用 session.tasks()：后者对每个命令都全量扫描原生日志，
     * 长会话下发送耗时会随命令数与日志规模快速放大。
     */
    private boolean hasAcceptedTask(AgentSession session, String interactionId) {
        var inbox = new SessionInbox(session.log()).snapshot();
        for (var command : inbox.commands()) {
            if (command.execution() && command.id().equals(interactionId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从日志确认目标轮次已经结束，未知状态不转为新任务
     */
    private boolean ended(AgentSession session, String turnId) {
        for (var turn : SessionTurns.read(session.log()).turns()) {
            if (turn.turnId().equals(turnId) && turn.ended()) {
                return true;
            }
        }
        return false;
    }

    private ChatReceiptVO receipt(ChatConvPO conv, ChatMessageDTO request, String turnId, String inputId,
                                  ChatDisposition disposition) {
        var receipt = new ChatReceiptVO();
        receipt.setConvId(conv.getConvId());
        receipt.setSessionId(conv.getSessionId());
        receipt.setInteractionId(request.getInteractionId());
        receipt.setTurnId(turnId);
        receipt.setInputId(inputId);
        receipt.setDisposition(disposition);
        log.info("聊天输入已接收，convId={}，interactionId={}，turnId={}，disposition={}",
                conv.getConvId(), request.getInteractionId(), turnId, disposition);
        return receipt;
    }
}
