package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.model.bo.AgentReleaseSnapshotBO;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.Instant;

/**
 * Master 发布定格快照
 * <p>
 * 映射 sq_cfg_agent_release，单表以 JSONB 存储不可变的完整依赖快照（Master/Sub/Tool/MCP/Skill）。
 */
@Data
@TableName(value = "sq_cfg_agent_release", schema = "squad", autoResultMap = true)
public class AgentReleasePO {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long tenantId = 100001L;

    private Long releaseId;

    private Long masterAgentId;

    private Integer releaseNo;

    private String masterName;

    private String masterDisplayAlias;

    private String dependencyDigest;

    private String publishOperationId;

    private Long modelId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private AgentReleaseSnapshotBO snapshotJson;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant publishedAt;

    private Long creatorId;

    private Long lastUpdaterId;
}
