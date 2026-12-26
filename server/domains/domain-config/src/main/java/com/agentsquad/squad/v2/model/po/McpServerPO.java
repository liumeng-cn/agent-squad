package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.McpTransport;
import com.agentsquad.squad.v2.model.bo.KeyValueBO;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * MCP 服务配置
 * <p>
 * 映射 sq_cfg_mcp_server，单表维护服务基础信息、连接参数、启停状态与乐观锁修订号。
 */
@Data
@TableName(value = "sq_cfg_mcp_server", schema = "squad", autoResultMap = true)
public class McpServerPO {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long mcpServerId;

    private Long tenantId = 100001L;

    private String serverCode;

    private String serverName;

    private String description;

    private ConfigStatus status;

    private ConfigReadiness readiness;

    private McpTransport transportType;

    private String endpoint;

    private String credentialRef;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<KeyValueBO> requestHeaders;

    private Integer timeoutMs;

    private Long revision;

    private Instant deletedAt;

    private Long creatorId;

    private Long lastUpdaterId;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;
}
