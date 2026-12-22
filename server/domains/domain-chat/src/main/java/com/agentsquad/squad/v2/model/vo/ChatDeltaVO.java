package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.ChatExecutionStatus;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天会话增量变化
 * <p>
 * 事件流在首帧全量快照之后只下发变化部分：消息与补充要求按标识合并，待答问题整表替换，受理与答案标识只含新增项。
 */
@Data
public class ChatDeltaVO {
    /**
     * 执行日志已提交游标。
     */
    private long cursor;
    /**
     * 输入日志已提交游标。
     */
    private long inputCursor;
    /**
     * 当前轮次，没有轮次时为空。
     */
    private String turnId;
    /**
     * 当前执行，恢复后可变化。
     */
    private String runId;
    /**
     * 原生状态投影。
     */
    private ChatExecutionStatus status;
    /**
     * 本次发生变化的消息。
     */
    private List<ChatHistoryMessageVO> messages = new ArrayList<>();
    /**
     * 本次新增或状态变化的补充要求。
     */
    private List<ChatInputVO> inputs = new ArrayList<>();
    /**
     * 待答问题发生变化时携带当前全部待答问题，未变化时为空。
     */
    private List<ChatInteractionVO> interactions;
    /**
     * 本次新增的已受理输入标识。
     */
    private List<String> acceptedInputIds = new ArrayList<>();
    /**
     * 本次新增的已受理答案标识。
     */
    private List<String> answeredRequestIds = new ArrayList<>();
}
