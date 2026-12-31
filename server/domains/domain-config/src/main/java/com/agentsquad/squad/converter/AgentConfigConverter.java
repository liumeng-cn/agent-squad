package com.agentsquad.squad.converter;

import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.model.dto.PromptSectionsDTO;
import com.agentsquad.squad.model.po.AgentPO;
import com.agentsquad.squad.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Agent 配置转换
 */
@Mapper(componentModel = "spring")
public interface AgentConfigConverter {
    @Mapping(target = "activeForTenant", source = "activeForTenant", defaultValue = "false")
    AgentConfigVO toView(AgentSummaryBO summary);

    @Mapping(target = "agentVersionId", source = "agentId")
    @Mapping(target = "versionNo", expression = "java(agent.getRevision() == null ? 1 : agent.getRevision().intValue() + 1)")
    @Mapping(target = "tools", ignore = true)
    @Mapping(target = "subagents", ignore = true)
    @Mapping(target = "skills", ignore = true)
    @Mapping(target = "knowledges", ignore = true)
    @Mapping(target = "modelName", ignore = true)
    AgentConfigVersionVO toView(AgentPO agent);

    PromptSectionsVO toView(PromptSectionsBO sections);

    PromptSectionsBO toSections(PromptSectionsDTO dto);

    AgentToolBindingVO toView(AgentToolBindingBO binding);

    AgentDelegationVO toView(AgentDelegationBO delegation);

    AgentReleaseSummaryVO toView(AgentReleaseSummaryBO release);

    ConfigUsageVO toView(ConfigUsageBO usage);

    SubagentOptionVO toView(SubagentOptionBO option);
}
