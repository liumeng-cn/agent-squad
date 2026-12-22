package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * SKILL.md 前置元数据
 * <p>
 * 由技能包解析出的扁平 frontmatter 字段，name 为必填并作为技能唯一标识。
 */
@Data
public class SkillFrontmatterBO {
    /**
     * 技能标识，必填
     */
    private String name;

    /**
     * 技能标题
     */
    private String title;

    /**
     * 技能描述
     */
    private String description;

    /**
     * 技能版本
     */
    private String version;

    /**
     * 开源协议
     */
    private String license;

    /**
     * 标签，逗号分隔
     */
    private String tags;

    /**
     * 是否解析到 frontmatter 块
     */
    private boolean present;
}
