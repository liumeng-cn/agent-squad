package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 技能编辑请求
 * <p>
 * 仅允许修改展示信息与启停状态，技能标识与包内容由技能包安装流程决定。
 */
@Data
public class SkillSaveDTO {
    /**
     * 预期修订号
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 技能标题
     */
    @NotBlank
    @Size(max = 255)
    private String title;

    /**
     * 技能描述
     */
    @Size(max = 1000)
    private String description = "";

    /**
     * 标签，逗号分隔
     */
    @Size(max = 500)
    private String tags = "";

    /**
     * 是否启用
     */
    private Boolean enabled = Boolean.TRUE;
}
