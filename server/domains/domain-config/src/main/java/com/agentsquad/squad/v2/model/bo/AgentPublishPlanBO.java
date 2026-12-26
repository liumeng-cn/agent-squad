package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.model.po.AgentPO;
import com.agentsquad.squad.v2.model.vo.AgentPublishDependencyVO;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Master 发布解析计划
 * <p>
 * 承载一次发布预检或发布提交解析出的自包含快照树、摘要指纹与阻断原因。
 */
@Data
public class AgentPublishPlanBO {
    private AgentPO master;

    private Integer currentReleaseNo;

    private String dependencyDigest;

    private AgentReleaseSnapshotBO snapshot = new AgentReleaseSnapshotBO();

    private List<String> errors = new ArrayList<>();

    private List<AgentPublishDependencyVO> dependencies = new ArrayList<>();

    private Set<Long> toolIds = new TreeSet<>();

    private Set<Long> mcpServerIds = new TreeSet<>();

    private Set<Long> subagentIds = new TreeSet<>();

    public boolean isPublishable() {
        return errors.isEmpty();
    }
}
