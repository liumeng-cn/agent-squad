package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.AgentType;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.PromptMode;
import com.agentsquad.squad.model.bo.PromptSectionsBO;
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

    private PromptMode promptMode = PromptMode.STRUCTURED;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private PromptSectionsBO promptSections;

    private String systemPrompt;

    private Integer maxIters;

    private Long modelId;

    private Long currentReleaseId;

    @TableField("is_active")
    private Boolean isActiveForTenant = Boolean.FALSE;

    private Long revision;

    private Instant deletedAt;

    private Long creatorId;

    private Long lastUpdaterId;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;
}
