package com.agentsquad.vehiclemcp.config;

import com.agentsquad.vehiclemcp.tool.VehicleMcpToolProvider;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * 无状态 Streamable HTTP MCP 服务端装配配置
 */
@Slf4j
@Configuration
public class McpServerConfig {

    private static final String MCP_ENDPOINT = "/mcp";

    @Bean
    public McpJsonMapper mcpJsonMapper() {
        return McpJsonMapper.createDefault();
    }

    @Bean
    public HttpServletStatelessServerTransport mcpStatelessTransport(McpJsonMapper mcpJsonMapper) {
        return HttpServletStatelessServerTransport.builder()
                .jsonMapper(mcpJsonMapper)
                .messageEndpoint(MCP_ENDPOINT)
                .build();
    }

    @Bean(destroyMethod = "closeGracefully")
    public McpStatelessSyncServer mcpStatelessSyncServer(
            HttpServletStatelessServerTransport mcpStatelessTransport,
            McpJsonMapper mcpJsonMapper,
            List<VehicleMcpToolProvider> vehicleMcpToolProviders) {
        List<McpStatelessServerFeatures.SyncToolSpecification> allTools = new ArrayList<>();
        for (VehicleMcpToolProvider provider : vehicleMcpToolProviders) {
            allTools.addAll(provider.toolSpecifications(mcpJsonMapper));
        }
        log.info("车辆平台 MCP Server 启动完成，endpoint={}，已注册工具数={}", MCP_ENDPOINT, allTools.size());
        return McpServer.sync(mcpStatelessTransport)
                .serverInfo("vehicle-mcp", "1.0.0")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(true).build())
                .tools(allTools)
                .build();
    }

    @Bean
    public ServletRegistrationBean<HttpServletStatelessServerTransport> mcpServletRegistration(
            HttpServletStatelessServerTransport mcpStatelessTransport) {
        ServletRegistrationBean<HttpServletStatelessServerTransport> registration =
                new ServletRegistrationBean<>(mcpStatelessTransport, MCP_ENDPOINT);
        registration.setName("vehicleMcpServlet");
        registration.setLoadOnStartup(1);
        return registration;
    }
}
