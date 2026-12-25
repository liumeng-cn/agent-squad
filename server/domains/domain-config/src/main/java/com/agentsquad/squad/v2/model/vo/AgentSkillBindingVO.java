package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * Agent 配置版本关联的技能视图
 */
@Data
public class AgentSkillBindingVO {
    private String skillId;

    private String skillCode;

    private String title;

    private String description;

    private Integer versionNo;

    private Boolean usable;

    private String unusableReason;
}
