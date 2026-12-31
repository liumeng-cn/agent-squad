package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ToolType;
import com.agentsquad.squad.model.bo.HttpToolSpecBO;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 工具配置
 * <p>
 * 映射 sq_cfg_tool，单表维护内置、HTTP 与 MCP 三类工具的完整定义、启停状态与乐观锁修订号。
 */
@Data
@TableName(value = "sq_cfg_tool", schema = "squad", autoResultMap = true)
public class ToolPO {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long toolId;

    private Long tenantId = 100001L;

    private String toolCode;

    private String toolName;

    private String displayAlias;

    private ToolType toolType;

    private ConfigStatus status;

    private ConfigReadiness readiness;

    private String exposedName;

    private String description;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> inputSchema;

    private Boolean readOnly;

    private Boolean isInternal = Boolean.FALSE;

    private String implementationKey;

    private Long mcpServerId;

    private String remoteToolName;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private HttpToolSpecBO httpSpec;

    private Long revision;

    private Instant deletedAt;

    private Long creatorId;

    private Long lastUpdaterId;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;
}
