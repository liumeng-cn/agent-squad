package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.ChatDisposition;
import lombok.Data;

/**
 * 聊天输入接收收据
 * <p>
 * 用于聊天接口公开传输，不暴露原始 SDK 状态和执行载荷。
 */
@Data
public class ChatReceiptVO {
    /**
     * 业务对话ID。
     */
    private String convId;

    /**
     * 对话关联的原生会话ID。
     */
    private String sessionId;

    /**
     * 本次用户交互标识。
     */
    private String interactionId;

    /**
     * 实际归属的原生任务轮次。
     */
    private String turnId;

    /**
     * 原生提交命令或插话输入标识。
     */
    private String inputId;

    /**
     * 输入开启新轮次还是补充已有轮次。
     */
    private ChatDisposition disposition;

    /**
     * 租约冲突时的持有实例标识，供结构化占用提示使用。
     */
    private String holderInstanceId;

    /**
     * 租约冲突时正在执行的轮次标识。
     */
    private String activeTurnId;

    /**
     * 租约冲突时是否建议改用补充要求。
     */
    private Boolean suggestSteer;
}
