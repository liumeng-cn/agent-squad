package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.model.dto.AgentDelegationDTO;
import lombok.Data;

import java.util.List;

/**
 * Agent 配置保存时校验通过的绑定结果
 */
@Data
public class AgentDraftBindingsBO {
    private List<Long> toolIds = List.of();

    private List<Long> skillIds = List.of();

    private List<Long> knowledgeIds = List.of();

    private List<AgentDelegationDTO> delegations = List.of();
}
