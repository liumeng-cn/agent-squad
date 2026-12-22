package com.agentsquad.squad.user.server.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 管理版本校验
 * <p>
 * 所属用户平台管理模块，限定于管理身份与授权，不改变普通聊天账号归属。
 */
@Data
public class RbacVersionDTO {
    /**
     * 当前编辑版本
     */
    @NotNull
    @Min(0)
    private Long version;
}
