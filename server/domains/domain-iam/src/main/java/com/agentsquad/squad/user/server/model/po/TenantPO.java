package com.agentsquad.squad.user.server.model.po;

import com.agentsquad.squad.user.api.enums.TenantStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 企业租户记录
 * <p>
 * 所属user/user-server模块，维护企业目录与启停状态。
 */
@Data
@TableName(value = "sq_iam_tenant", schema = "squad")
public class TenantPO {
    /**
     * 存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 企业业务ID
     */
    private Long tenantId;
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
     * 乐观锁版本号
     */
    private Long revision;
    /**
     * 创建人ID
     */
    private Long creatorId;
    /**
     * 创建人名称
     */
    private String creatorName = "";
    /**
     * 创建时间
     */
    private Instant createTime;
    /**
     * 最后更新人ID
     */
    private Long lastUpdaterId;
    /**
     * 最后更新人名称
     */
    private String lastUpdaterName = "";
    /**
     * 最后更新时间
     */
    private Instant lastUpdateTime;
}