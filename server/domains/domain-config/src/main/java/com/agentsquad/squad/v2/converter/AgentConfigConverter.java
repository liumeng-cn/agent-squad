package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.model.dto.PromptSectionsDTO;
import com.agentsquad.squad.v2.model.po.AgentVersionPO;
import com.agentsquad.squad.v2.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Agent 配置转换
 * <p>
 * 把 Agent 目录、配置版本、发布快照、绑定、引用关系和可委派选项投影为管理接口模型。
 */
@Mapper(componentModel = "spring")
public interface AgentConfigConverter {
    @Mapping(target = "activeForTenant", source = "activeForTenant", defaultValue = "false")
    AgentConfigVO toView(AgentSummaryBO summary);

    @Mapping(target = "tools", ignore = true)
    @Mapping(target = "subagents", ignore = true)
    @Mapping(target = "modelName", ignore = true)
    AgentConfigVersionVO toView(AgentVersionPO version);

    PromptSectionsVO toView(PromptSectionsBO sections);

    PromptSectionsBO toSections(PromptSectionsDTO dto);

    AgentToolBindingVO toView(AgentToolBindingBO binding);

    AgentDelegationVO toView(AgentDelegationBO delegation);

    AgentReleaseSummaryVO toView(AgentReleaseSummaryBO release);

    VersionSummaryVO toView(VersionSummaryBO summary);

    ConfigUsageVO toView(ConfigUsageBO usage);

    SubagentOptionVO toView(SubagentOptionBO option);
}
