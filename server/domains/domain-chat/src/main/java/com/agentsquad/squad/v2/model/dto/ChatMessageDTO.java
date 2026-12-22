package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 聊天输入
 * <p>
 * 对话标识由客户端生成并跨轮次复用，首次发送时服务端按该标识幂等建档；
 * 交互标识只标识本次发送，目标轮次用于插话准入；正文与附件至少提供其一。
 */
@Data
public class ChatMessageDTO {
    /**
     * 当前页面对话标识；首次发送时作为建档幂等键，网络重试沿用同一标识。
     */
    @NotBlank
    @Pattern(regexp = "[a-zA-Z0-9-]{1,64}")
    private String convId;

    /**
     * 本次用户交互标识；新任务重试保持一致，插话暂不承诺网络重试幂等。
     */
    @NotBlank
    @Pattern(regexp = "[a-zA-Z0-9-]{1,64}")
    private String interactionId;

    /**
     * 页面观察到的任务轮次；为空时直接提交新任务。
     */
    @Pattern(regexp = "[a-zA-Z0-9-]{1,64}")
    private String observedTurnId;

    /**
     * 用户输入的正文，可与附件同时为空校验由服务层兜底。
     */
    @Size(max = 20000)
    private String message;

    /**
     * 本次消息携带的已上传文件业务ID，允许仅发图片不输文字。
     */
    private List<String> fileIds;
}
