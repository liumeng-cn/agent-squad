package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 轮次停止原因
 * <p>
 * 在不扩充原生执行状态的前提下区分正常结束、人工停止与各类故障接管；
 * 后续审批与预算原因可在此追加取值，不改变前端状态联合类型。
 */
@Getter
public enum StopReason {
    NORMAL("正常结束"),
    USER_STOP("用户主动停止"),
    CRASH_TAKEOVER("实例崩溃接管"),
    LEASE_LOST("租约丢失"),
    LEASE_CONFLICT("租约冲突"),
    RESUMED("显式恢复");

    /**
     * 中文含义。
     */
    private final String desc;

    StopReason(String desc) {
        this.desc = desc;
    }

    /**
     * 按名称解析停止原因，未登记取值返回空。
     */
    public static StopReason fromValue(String value) {
        for (StopReason item : values()) {
            if (item.name().equals(value)) {
                return item;
            }
        }
        return null;
    }
}
