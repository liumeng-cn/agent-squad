package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 模型调用监控配置
 * <p>
 * 控制旁路落库开关、异步写入线程池与监控总览的统计窗口上限。
 */
@Data
@ConfigurationProperties(prefix = "agentsquad.v2.model-call-log")
public class ModelCallLogProperties {
    /**
     * 是否启用模型调用记录
     */
    private boolean enabled = true;

    /**
     * 异步写入线程数
     */
    private int poolSize = 2;

    /**
     * 异步写入队列容量
     */
    private int queueCapacity = 2048;

    /**
     * 监控总览默认窗口天数
     */
    private int defaultWindowDays = 7;

    /**
     * 监控总览最大窗口天数
     */
    private int maxWindowDays = 90;
}
