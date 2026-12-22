package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 对话事件流轮询配置
 * <p>
 * 订阅链路按原生日志游标发现变化：执行中按执行间隔轮询，终态后按空闲间隔轮询，页面自身操作后仍立即补读快照。
 */
@Data
@ConfigurationProperties("agentsquad.v2.chat-stream")
public class ChatStreamProperties {
    /**
     * 执行中的轮询间隔（毫秒），决定流式输出的刷新粒度。
     */
    private long pollIntervalMs = 1000;

    /**
     * 空闲时的轮询间隔（毫秒），按执行间隔的整数倍生效。
     */
    private long idlePollIntervalMs = 10000;
}
