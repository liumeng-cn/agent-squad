package com.agentsquad.squad.v2.model.dto;

import lombok.Data;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

/**
 * 发布组件关联请求
 * <p>
 * 承载版本发布工作区的结构化数据，关联配置与发布快照分别维护。
 */
@Data
public class AgentReleaseBindingsDTO {
    /**
     * 工具业务ID
     */
    @NotNull
    @Size(max = 100)
    private List<@Pattern(regexp = "[1-9][0-9]{0,18}") @NotNull String> toolIds = List.of();

    /**
     * 技能业务ID
     */
    @NotNull
    @Size(max = 100)
    private List<@Pattern(regexp = "[1-9][0-9]{0,18}") @NotNull String> skillIds = List.of();

    /**
     * 知识库业务ID
     */
    @NotNull
    @Size(max = 50)
    private List<@Pattern(regexp = "[1-9][0-9]{0,18}") @NotNull String> knowledgeIds = List.of();
}
