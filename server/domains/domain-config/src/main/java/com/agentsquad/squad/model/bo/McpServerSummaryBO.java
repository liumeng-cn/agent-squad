package com.agentsquad.squad.model.bo;

import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.McpTransport;
import lombok.Data;

import java.time.Instant;

/**
 * MCP 服务列表摘要
 */
@Data
public class McpServerSummaryBO {
    private Long mcpServerId;

    private Long tenantId;

    private String serverCode;

    private String serverName;

    private String description;

    private ConfigStatus status;

    private Long revision;

    private Long latestVersionId;

    private Integer latestVersionNo;

    private ConfigReadiness latestReadiness;

    private McpTransport transportType;

    private String endpoint;

    private Integer usageCount;

    private Instant lastUpdateTime;
}
