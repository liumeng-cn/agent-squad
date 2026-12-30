package com.agentsquad.squad.model.po;

import com.agentsquad.squad.enums.TurnLeaseStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 分布式 Turn 租约持久化模型
 * <p>
 * 保存准入层权威账本，唯一索引裁决同一会话的并发获取；执行事实仍由 SDK 原生日志保存。
 */
@Data
@TableName(value = "sq_chat_lease", schema = "squad")
public class TurnLeasePO {
    /**
     * 内部存储主键，不对外暴露。
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID。
     */
    private Long tenantId;

    /**
     * 原生会话ID。
     */
    private String sessionId;

    /**
     * 业务对话ID。
     */
    private String convId;

    /**
     * 目标轮次ID。
     */
    private String turnId;

    /**
     * 目标执行标识，提交时尚未生成可为空。
     */
    private String runId;

    /**
     * 唯一持有人围栏标识。
     */
    private String fenceToken;

    /**
     * 持有实例标识。
     */
    private String instanceId;

    /**
     * 租约状态。
     */
    private TurnLeaseStatus status;

    /**
     * 租约到期时刻，以数据库时钟为准。
     */
    private Instant leaseUntil;

    /**
     * 最近心跳时刻。
     */
    private Instant heartbeatAt;

    /**
     * 乐观锁版本号。
     */
    @TableField("revision")
    private Long version;

    /**
     * 创建人ID。
     */
    private Long creatorId;

    /**
     * 创建人姓名。
     */
    private String creatorName;

    /**
     * 建档时间。
     */
    private Instant createTime;

    /**
     * 最后更新人ID。
     */
    private Long lastUpdaterId;

    /**
     * 最后更新人姓名。
     */
    private String lastUpdaterName;

    /**
     * 最后更新时间。
     */
    private Instant lastUpdateTime;
}
