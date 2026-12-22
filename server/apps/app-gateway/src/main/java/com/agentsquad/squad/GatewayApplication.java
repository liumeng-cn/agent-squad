package com.agentsquad.squad;

import com.agentsquad.squad.config.UserFeignConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * 网关服务启动入口，所属 app-gateway 模块
 * 提供服务路由、JWT登录、Redis会话和接口准入，用户持久化由 app-admin 维护
 */
@SpringBootApplication
@ComponentScan(
        basePackages = "com.agentsquad.squad",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.REGEX,
                pattern = "com\\.agentsquad\\.squad\\.common\\..*"
        )
)
@EnableFeignClients(basePackages = "com.agentsquad.squad.user.api.client", defaultConfiguration = UserFeignConfiguration.class)
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
