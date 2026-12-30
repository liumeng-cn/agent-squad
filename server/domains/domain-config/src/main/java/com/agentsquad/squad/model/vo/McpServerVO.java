package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.McpTransport;
import lombok.Data;

import java.time.Instant;

/**
 * MCP 服务列表视图
 */
@Data
public class McpServerVO {
    private String mcpServerId;

    /**
     * 所属企业业务ID
     */
    private String tenantId;

    private String serverCode;

    private String serverName;

    private String description;

    private ConfigStatus status;

    private Long revision;

    private String latestVersionId;

    private Integer latestVersionNo;

    private ConfigReadiness latestReadiness;

    private McpTransport transportType;

    private String endpoint;

    private Integer usageCount;

    private Instant lastUpdateTime;
}
