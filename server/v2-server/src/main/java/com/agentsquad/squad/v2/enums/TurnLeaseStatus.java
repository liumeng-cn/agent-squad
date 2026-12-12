package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 分布式 Turn 租约状态
 * <p>
 * 声明准入层账本的有限取值，与接口和前端取值保持一致。
 */
@Getter
public enum TurnLeaseStatus {
    ACTIVE("租用中"),
    RELEASED("已释放"),
    EXPIRED("已过期"),
    TAKEN_OVER("已接管");

    /**
     * 中文含义。
     */
    private final String desc;

    TurnLeaseStatus(String desc) {
        this.desc = desc;
    }

    /**
     * 按名称解析租约状态，未登记取值返回空。
     */
    public static TurnLeaseStatus fromValue(String value) {
        for (TurnLeaseStatus item : values()) {
            if (item.name().equals(value)) {
                return item;
            }
        }
        return null;
    }
}
