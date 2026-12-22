package com.agentsquad.squad.user.server.model.bo;

import com.agentsquad.squad.user.api.enums.TenantStatus;
import lombok.Data;

import java.time.Instant;

/**
 * 企业租户查询投影
 * <p>
 * 所属user/user-server模块，承载企业列表与详情装配结果。
 */
@Data
public class TenantBO {
    /**
     * 企业业务ID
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