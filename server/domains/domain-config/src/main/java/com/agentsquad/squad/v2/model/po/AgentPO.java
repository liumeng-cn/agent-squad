package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.AgentType;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.model.bo.PromptSectionsBO;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.Instant;

/**
 * Agent 配置
 * <p>
 * 映射 sq_cfg_agent，单表维护 Master/Sub 基础信息、提示词、模型绑定及 Master 生效发布指针。
 */
@Data
@TableName(value = "sq_cfg_agent", schema = "squad", autoResultMap = true)
public class AgentPO {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long agentId;

    private Long tenantId = 100001L;

    private String agentCode;

    private String agentName;

    private String displayAlias;

    private AgentType agentType;

    private ConfigStatus status;

    private ConfigReadiness readiness;

    private String description;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private PromptSectionsBO promptSections;

    private String systemPrompt;

    private Integer maxIters;

    private Long modelId;

    private Long currentReleaseId;

    private Boolean isActiveForTenant = Boolean.FALSE;

    private Long revision;

    private Instant deletedAt;

    private Long creatorId;

    private Long lastUpdaterId;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;
}
