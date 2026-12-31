package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.McpTransport;
import lombok.Data;

/**
 * 可选 MCP 服务视图
 */
@Data
public class McpServerOptionVO {
    private String mcpServerId;

    private String tenantId;

    private String serverCode;

    private String serverName;

    private String description;

    private String latestVersionId;

    private Integer latestVersionNo;

    private McpTransport transportType;

    private String endpoint;
}
