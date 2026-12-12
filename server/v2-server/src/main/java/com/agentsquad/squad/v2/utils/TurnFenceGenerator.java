package com.agentsquad.squad.v2.utils;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.util.UUID;

/**
 * 租约围栏标识生成
 * <p>
 * 实例标识用于排障定位，围栏标识保证每次获取全局唯一，二者都不含凭据信息。
 */
public final class TurnFenceGenerator {
    private TurnFenceGenerator() {
    }

    /**
     * 优先取配置值，未配置时由主机名与进程标识派生。
     */
    public static String instanceId(String configured) {
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        String host = "unknown-host";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
            // 主机名不可用时保留默认标识，不阻断租约获取
        }
        return host + "/" + ManagementFactory.getRuntimeMXBean().getName();
    }

    /**
     * 生成实例内唯一的围栏标识。
     */
    public static String fenceToken(String instanceId) {
        return instanceId + "/" + UUID.randomUUID().toString().replace("-", "");
    }
}
