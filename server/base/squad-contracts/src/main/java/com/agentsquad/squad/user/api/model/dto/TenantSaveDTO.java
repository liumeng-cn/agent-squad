package com.agentsquad.squad.user.api.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 企业保存入参
 * <p>
 * 所属user/user-api模块，新增与修改企业共用。
 */
@Data
public class TenantSaveDTO {
    /**
     * 企业唯一编码
     */
    @NotBlank
    @Pattern(regexp = "[a-z][a-z0-9-]{1,63}")
    private String tenantCode;

    /**
     * 企业名称
     */
    @NotBlank
    @Size(max = 120)
    private String tenantName;
}