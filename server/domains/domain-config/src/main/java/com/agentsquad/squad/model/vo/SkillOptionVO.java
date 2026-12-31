package com.agentsquad.squad.model.vo;

import lombok.Data;

/**
 * 可绑定技能候选项视图
 */
@Data
public class SkillOptionVO {
    private String skillId;

    private String tenantId;

    private String skillCode;

    private String packageName;

    private String title;

    private String description;

    private Long revision;
}
