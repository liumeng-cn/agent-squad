package com.agentsquad.vehiclemcp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 车辆平台 MCP 服务配置项
 */
@Data
@ConfigurationProperties(prefix = "vehicle.mcp")
public class VehicleMcpProperties {

    /**
     * 车辆平台统一网关基础地址（如 https://4pltest.10000da.vip/gateway）
     */
    private String baseUrl = "https://4pltest.10000da.vip/gateway";

    /**
     * 平台编排层路由前缀
     */
    private String platformPrefix = "/vfl-orch-platform";

    /**
     * 车辆平台临时固定访问令牌（不带 Bearer 前缀）
     */
    private String token = "";

    /**
     * 网关系统类型标识
     */
    private String sysType = "31";

    /**
     * 单次 HTTP 请求超时毫秒数
     */
    private int timeoutMs = 15000;

    /**
     * 分页查询最大每页条数
     */
    private int maxPageSize = 20;
}
