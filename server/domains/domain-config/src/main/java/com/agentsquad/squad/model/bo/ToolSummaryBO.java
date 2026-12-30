package com.agentsquad.squad.model.bo;

import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ToolType;
import lombok.Data;

import java.time.Instant;

/**
 * 工具列表摘要
 */
@Data
public class ToolSummaryBO {
    private Long toolId;

    private Long tenantId;

    private String toolCode;

    private String toolName;

    private String displayAlias;

    private ToolType toolType;

    private ConfigStatus status;

    private Long revision;

    private Long latestVersionId;

    private Integer latestVersionNo;

    private ConfigReadiness latestReadiness;

    private String exposedName;

    private String description;

    private Boolean readOnly;

    private Integer usageCount;

    private Instant lastUpdateTime;
}
