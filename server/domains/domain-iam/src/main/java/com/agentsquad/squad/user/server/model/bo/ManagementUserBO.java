package com.agentsquad.squad.user.server.model.bo;

import com.agentsquad.squad.user.api.enums.ManagementUserStatus;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * 管理用户查询投影
 * <p>
 * 所属用户平台管理模块，限定于管理身份与授权，不改变普通聊天账号归属。
 */
@Data
public class ManagementUserBO {
    /**
     * 用户业务ID
     */
    private String userId;

    /**
     * 账号名称
     */
    private String username;

    /**
     * 用户昵称
     */
    private String displayName;

    /**
     * 手机号
     */
    private String phone;

    /**
     * 所属企业业务ID
     */
    private String tenantId;

    /**
     * 所属企业名称
     */
    private String tenantName;

    /**
     * 管理授权状态
     */
    private ManagementUserStatus status;

    /**
     * 管理授权版本
     */
    private Long version;

    /**
     * 管理角色名称摘要
     */
    private String roleNames;

    /**
     * 管理角色业务ID
     */
    private List<String> roleIds;

    /**
     * 授权更新时间
     */
    private Instant lastUpdateTime;
}
