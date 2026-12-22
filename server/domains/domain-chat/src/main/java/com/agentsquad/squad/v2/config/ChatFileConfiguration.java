package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 聊天文件服务配置
 * <p>
 * 注册文件属性绑定并开启过期清理调度。
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(ChatFileProperties.class)
public class ChatFileConfiguration {
}
