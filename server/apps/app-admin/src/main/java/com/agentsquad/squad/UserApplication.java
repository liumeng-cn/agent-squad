package com.agentsquad.squad;

import com.agentsquad.squad.user.server.config.properties.UserProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 低频控制面服务启动入口（app-admin）
 * <p>
 * 统一承载用户/租户/RBAC 授权管理、Agent/Model/Tool/MCP/Skill 配置发布、知识库元数据管理与模型监控查询。
 */
@EnableConfigurationProperties(UserProperties.class)
@SpringBootApplication
public class UserApplication {
    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
