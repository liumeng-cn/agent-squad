package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 飞书来源连接配置
 * <p>
 * 保存服务端调用飞书 Open API 所需的地址和应用身份配置，令牌只用于本地验证和短期缓存。
 */
@Data
@ConfigurationProperties(prefix = "agentsquad.v2.feishu")
public class FeishuProperties {
    private String baseUrl = "https://open.feishu.cn";
    private String tenantAccessToken = "";
    private String appId = "";
    private String appSecret = "";
    private int connectTimeoutSeconds = 8;
    private int readTimeoutSeconds = 15;
}
