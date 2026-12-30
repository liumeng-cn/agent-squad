package com.agentsquad.squad.config;

import com.agentsquad.squad.config.properties.ChatFileProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 聊天文件服务配置
 * <p>
 * 注册文件属性绑定并开启过期清理调度。
 */
@Configuration
@EnableConfigurationProperties(ChatFileProperties.class)
public class ChatFileConfiguration {
}
