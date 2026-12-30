package com.agentsquad.vehiclemcp.tool;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;

import java.util.List;

/**
 * 车辆平台 MCP 工具提供者接口
 * <p>
 * 后续扩展车辆档案、轨迹、订单、线索等业务域时，只需新增实现类并注册为 Spring Bean 即可自动暴露为 MCP 工具。
 */
@FunctionalInterface
public interface VehicleMcpToolProvider {

    /**
     * 声明本业务域对外提供的 MCP 工具列表
     */
    List<McpStatelessServerFeatures.SyncToolSpecification> toolSpecifications(McpJsonMapper mcpJsonMapper);
}
