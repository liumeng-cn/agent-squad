package com.agentsquad.squad.v2.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 聊天文件登记状态
 * <p>
 * 描述文件从上传到绑定对话、清理删除的生命周期阶段。
 */
@Getter
public enum ChatFileStatus {
    /**
     * 临时文件，已上传但尚未绑定对话
     */
    TEMP("临时文件"),
    /**
     * 已绑定对话，随消息进入模型链路
     */
    BOUND("已绑定对话"),
    /**
     * 已删除，物理文件已回收
     */
    DELETED("已删除");

    private final String desc;

    ChatFileStatus(String desc) {
        this.desc = desc;
    }

    /**
     * 按编码解析文件登记状态
     */
    public static ChatFileStatus fromCode(String code) {
        for (ChatFileStatus status : values()) {
            if (status.name().equals(code)) {
                return status;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的文件状态：" + code);
    }
}
