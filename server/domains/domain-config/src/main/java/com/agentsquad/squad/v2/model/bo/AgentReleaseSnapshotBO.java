package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.ToolType;
import com.agentsquad.squad.v2.model.po.McpServerPO;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Master 发布自包含不可变快照
 * <p>
 * 整体序列化至 {@code sq_cfg_agent_release.snapshot_json}，运行时仅需读取单行即可编译完整智能体树。
 */
@Data
public class AgentReleaseSnapshotBO {
    private MasterSnapshot master;

    private List<SubagentSnapshot> subagents = new ArrayList<>();

    private List<ToolSnapshot> tools = new ArrayList<>();

    private List<SkillSnapshot> skills = new ArrayList<>();

    private List<AgentReleaseKnowledgeBO> knowledges = new ArrayList<>();

    @Data
    public static class MasterSnapshot {
        private Long agentId;
        private String agentCode;
        private String agentName;
        private String displayAlias;
        private String description;
        private PromptSectionsBO promptSections;
        private String systemPrompt;
        private Integer maxIters;
        private Long modelId;
        private Map<String, Object> modelSnapshot;
    }

    @Data
    public static class SubagentSnapshot {
        private Long agentId;
        private String agentCode;
        private String agentName;
        private String displayAlias;
        private String delegationName;
        private String delegationDescription;
        private String description;
        private PromptSectionsBO promptSections;
        private String systemPrompt;
        private Integer maxIters;
        private Long modelId;
        private Map<String, Object> modelSnapshot;
        private int sortNo;
    }

    @Data
    public static class ToolSnapshot {
        private Long ownerAgentId;
        private Long toolId;
        private String toolCode;
        private String toolName;
        private String displayAlias;
        private ToolType toolType;
        private String exposedName;
        private String description;
        private Map<String, Object> inputSchema;
        private Boolean readOnly;
        private String implementationKey;
        private HttpToolSpecBO httpSpec;
        private Long mcpServerId;
        private String mcpServerName;
        private String remoteToolName;
        private McpServerPO mcpServer;
        private int sortNo;
    }

    @Data
    public static class SkillSnapshot {
        private Long ownerAgentId;
        private Long skillId;
        private String skillCode;
        private String title;
        private String description;
        private String entryFile;
        private String storageKey;
        private int sortNo;
    }
}
