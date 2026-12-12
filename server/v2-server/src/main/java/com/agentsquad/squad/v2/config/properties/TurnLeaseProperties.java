package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 分布式 Turn 租约配置
 * <p>
 * 面向本地开发与多实例验证，租约时长、心跳间隔与实例标识由配置绑定；
 * 生产与共享环境的 Redis 凭据按项目规范另行注入。
 */
@Data
@ConfigurationProperties("agentsquad.v2.turn-lease")
public class TurnLeaseProperties {
    /**
     * 是否启用租约准入，关闭时退回原有进程内执行路径。
     */
    private boolean enabled = true;

    /**
     * 租约时长（秒），到期时刻以数据库时钟为准。
     */
    private long leaseTtlSeconds = 30;

    /**
     * 心跳间隔（秒），建议不大于租约时长的三分之一。
     */
    private long heartbeatIntervalSeconds = 10;

    /**
     * Redis 键前缀，便于多环境隔离。
     */
    private String redisKeyPrefix = "squad:v2";

    /**
     * 实例标识，未配置时由进程信息派生。
     */
    private String instanceId = "";
}
