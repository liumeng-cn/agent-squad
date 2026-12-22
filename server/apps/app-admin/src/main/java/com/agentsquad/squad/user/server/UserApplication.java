package com.agentsquad.squad.user.server;

import com.agentsquad.squad.common.web.GlobalExceptionHandler;
import com.agentsquad.squad.user.server.config.properties.UserProperties;
import com.agentsquad.squad.v2.filter.TrustedIdentityFilter;
import com.agentsquad.squad.v2.scheduler.KnowledgeIndexWatchdog;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;

/**
 * 低频控制面服务启动入口（app-admin）
 * <p>
 * 统一承载用户/租户/RBAC 授权管理、Agent/Model/Tool/MCP/Skill 配置发布、知识库元数据管理与模型监控查询。
 */
@EnableConfigurationProperties(UserProperties.class)
@Import(GlobalExceptionHandler.class)
@SpringBootApplication
@ComponentScan(
        basePackages = {"com.agentsquad.squad.user.server", "com.agentsquad.squad.v2"},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {TrustedIdentityFilter.class, KnowledgeIndexWatchdog.class}
        )
)
@MapperScan({"com.agentsquad.squad.user.server.mapper", "com.agentsquad.squad.v2.mapper"})
public class UserApplication {
    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
