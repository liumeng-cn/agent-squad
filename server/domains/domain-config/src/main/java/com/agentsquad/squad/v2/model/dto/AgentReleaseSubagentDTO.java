package com.agentsquad.squad.v2.model.dto;

import lombok.Data;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;

/**
 * 子Agent发布关系请求
 * <p>
 * 承载版本发布工作区的结构化数据，关联配置与发布快照分别维护。
 */
@Data
public class AgentReleaseSubagentDTO {
    /**
     * 子Agent业务ID
     */
    @NotNull
    @Pattern(regexp = "[1-9][0-9]{0,18}")
    private String subagentId;

    /**
     * 预期子Agent修订号
     */
    @NotNull
    @PositiveOrZero
    private Long subagentRevision;

    /**
     * 委派关系
     */
    @Valid
    @NotNull
    private AgentDelegationDTO delegation;

    /**
     * 子Agent共享组件配置
     */
    @Valid
    @NotNull
    private AgentReleaseBindingsDTO bindings;
}
