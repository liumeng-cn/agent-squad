package com.agentsquad.squad.user.api.model.vo;

import com.agentsquad.squad.user.api.enums.TenantStatus;
import lombok.Data;

/**
 * 企业下拉选项
 * <p>
 * 所属user/user-api模块，供用户归属企业选择使用。
 */
@Data
public class TenantOptionVO {
    /**
     * 企业业务ID，按字符串传输
     */
    private String tenantId;
    /**
     * 企业唯一编码
     */
    private String tenantCode;
    /**
     * 企业名称
     */
    private String tenantName;
    /**
     * 企业状态
     */
    private TenantStatus status;
}