package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.AgentBindingTargetType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Map;

/**
 * Agent 统一关联记录
 * <p>
 * 映射 sq_cfg_agent_binding，直接挂在 Agent 主表下（工具、子 Agent 委派、技能、知识库）。
 */
@Data
@TableName(value = "sq_cfg_agent_binding", schema = "squad", autoResultMap = true)
public class AgentBindingPO {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long tenantId = 100001L;

    private Long masterAgentId;

    private Long agentId;

    private AgentBindingTargetType targetType;

    private Long targetId;

    private String bindingName;

    @TableField(value = "meta_json", typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> bindingMeta;

    private Integer sortNo;

    private Long creatorId;

    private Long lastUpdaterId;
}
