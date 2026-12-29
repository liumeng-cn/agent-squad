package com.agentsquad.squad.v2.model.dto;

import lombok.Data;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 发布草稿保存请求
 * <p>
 * 承载版本发布工作区的结构化数据，关联配置与发布快照分别维护。
 */
@Data
public class AgentReleaseDraftDTO {
    /**
     * 预期主Agent修订号
     */
    @NotNull
    @PositiveOrZero
    private Long masterRevision;

    /**
     * 主Agent直接关联
     */
    @Valid
    @NotNull
    private AgentReleaseBindingsDTO masterBindings;

    /**
     * 子Agent委派及组件配置
     */
    @Valid
    @NotNull
    @Size(max = 50)
    private List<@NotNull AgentReleaseSubagentDTO> subagents = List.of();
}
