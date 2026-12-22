package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * Agent 关联目标类型
 * <p>
 * 统一区分 Agent 配置版本绑定表（sq_cfg_agent_version_binding）与发布定格明细表（sq_cfg_agent_release_item）中的目标资源类型。
 */
@Getter
public enum AgentBindingTargetType {
    TOOL("工具"),
    SUB_AGENT("子 Agent"),
    SKILL("技能"),
    KNOWLEDGE("知识库");

    private final String desc;

    AgentBindingTargetType(String desc) {
        this.desc = desc;
    }
}
