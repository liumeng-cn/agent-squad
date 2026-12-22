package com.agentsquad.squad.user.api.model.vo;

import com.agentsquad.squad.user.api.enums.TenantStatus;
import lombok.Data;

import java.time.Instant;

/**
 * 企业租户响应
 * <p>
 * 所属user/user-api模块，面向管理平台企业列表与详情。
 */
@Data
public class TenantVO {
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
    /**
     * 企业下正常账号数量
     */
    private long userCount;
    /**
     * 创建时间
     */
    private Instant createTime;
    /**
     * 最后更新时间
     */
    private Instant lastUpdateTime;
}