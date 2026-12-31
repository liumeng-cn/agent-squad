package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.PromptMode;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * Agent 配置版本详情视图
 */
@Data
public class AgentConfigVersionVO {
    private String agentVersionId;

    private String agentId;

    private Integer versionNo;

    private ConfigReadiness readiness;

    private String description;

    private PromptMode promptMode = PromptMode.STRUCTURED;

    private PromptSectionsVO promptSections = new PromptSectionsVO();

    private String systemPrompt;

    private Integer maxIters;

    private String modelId;

    private String modelName;

    private Instant lastUpdateTime;

    private List<AgentToolBindingVO> tools = List.of();

    private List<AgentSkillBindingVO> skills = List.of();

    private List<AgentKnowledgeBindingVO> knowledges = List.of();

    private List<AgentDelegationVO> subagents = List.of();
}
