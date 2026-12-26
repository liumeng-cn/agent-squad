package com.agentsquad.squad.common.model.bo;

import lombok.Data;

/**
 * 当前请求可信用户
 * <p>
 * 所属common模块，按明确职责维护用户身份与数据边界。
 */
@Data
public class CurrentUserBO {
    /**
     * 已验签用户业务ID
     */
    private String userId;
    /**
     * 登录会话标识
     */
    private String sessionId;
    /**
     * 所属企业业务ID，缺省为默认企业
     */
    private String tenantId = "100001";
    /**
     * 是否具备平台超管角色（由认证事实显式签发，不按默认企业ID推断）
     */
    private boolean platformAdmin;
}
