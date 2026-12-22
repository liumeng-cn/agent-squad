package com.agentsquad.squad.user.api.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 管理状态定义
 * <p>
 * 表达管理授权有限值，与普通账号登录状态分开维护。
 */
@Getter
@RequiredArgsConstructor
public enum ManagementUserStatus {
    UNASSIGNED("未授权"),
    ACTIVE("启用"),
    DISABLED("禁用");

    private final String desc;
}
