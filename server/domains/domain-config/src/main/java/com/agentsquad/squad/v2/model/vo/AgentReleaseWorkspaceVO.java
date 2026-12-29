package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.util.List;

/**
 * 版本发布工作区
 * <p>
 * 承载版本发布工作区的结构化数据，关联配置与发布快照分别维护。
 */
@Data
public class AgentReleaseWorkspaceVO {
    /**
     * 主Agent及其当前关联
     */
    private AgentDetailVO master;

    /**
     * 子Agent当前配置，包含共享配置引用信息
     */
    private List<AgentDetailVO> subagents = List.of();
}
