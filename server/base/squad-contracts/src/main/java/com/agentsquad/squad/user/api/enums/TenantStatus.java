package com.agentsquad.squad.user.api.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 企业租户状态
 * <p>
 * 表达企业启停有限值，停用企业不再接受新用户分配。
 */
@Getter
@RequiredArgsConstructor
public enum TenantStatus {
    ACTIVE("启用"),
    DISABLED("停用");

    private final String desc;

    /**
     * 按名称解析状态，未登记取值返回 null 由调用方裁决
     */
    public static TenantStatus parse(String value) {
        for (TenantStatus status : values()) {
            if (status.name().equals(value)) {
                return status;
            }
        }
        return null;
    }
}