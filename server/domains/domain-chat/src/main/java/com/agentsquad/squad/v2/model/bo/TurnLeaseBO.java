package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.TurnLeaseStatus;
import lombok.Data;

import java.time.Instant;

/**
 * 分布式 Turn 租约视图
 * <p>
 * 业务内部传递的租约快照，不暴露存储主键与审计字段。
 */
@Data
public class TurnLeaseBO {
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
     * 目标执行标识。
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
     * 租约到期时刻。
     */
    private Instant leaseUntil;

    /**
     * 乐观锁版本号。
     */
    private Long version;
}
