package com.agentsquad.squad.user.api.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 用户归属企业入参
 * <p>
 * 所属user/user-api模块，仅承载目标企业业务ID。
 */
@Data
public class UserTenantAssignDTO {
    /**
     * 目标企业业务ID
     */
    @NotNull
    private Long tenantId;
}