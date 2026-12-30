package com.agentsquad.vehiclemcp;

import com.agentsquad.vehiclemcp.config.VehicleMcpProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 车辆管理平台轻量 MCP 服务启动类
 */
@SpringBootApplication
@EnableConfigurationProperties(VehicleMcpProperties.class)
public class VehicleMcpApplication {

    public static void main(String[] args) {
        SpringApplication.run(VehicleMcpApplication.class, args);
    }
}
