package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 对话事件流帧类型
 * <p>
 * 声明订阅链路首帧与后续帧的有限取值，与 SSE 事件名和前端取值保持一致。
 */
@Getter
public enum ChatFrameType {
    SNAPSHOT("snapshot", "全量快照"),
    DELTA("delta", "增量变化");

    /**
     * SSE 事件名。
     */
    private final String value;

    /**
     * 中文含义。
     */
    private final String desc;

    ChatFrameType(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 按事件名解析帧类型，未登记取值返回空。
     */
    public static ChatFrameType fromValue(String value) {
        for (ChatFrameType item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        return null;
    }
}
