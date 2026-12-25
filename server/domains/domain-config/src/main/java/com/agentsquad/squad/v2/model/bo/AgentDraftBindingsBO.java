package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.model.po.AgentVersionBindingPO;
import lombok.Data;

import java.util.List;

/**
 * Agent 配置保存时校验通过的绑定结果
 */
@Data
public class AgentDraftBindingsBO {
    /**
     * 校验通过的工具业务ID列表
     */
    private List<Long> toolIds = List.of();

    /**
     * 校验通过的技能业务ID列表
     */
    private List<Long> skillIds = List.of();

    /**
     * 校验通过的子 Agent 委派绑定行
     */
    private List<AgentVersionBindingPO> delegations = List.of();
}
