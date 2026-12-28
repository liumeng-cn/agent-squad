package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * Agent 关联知识空间视图
 *
 * 展示知识空间状态和召回条数。
 */
@Data
public class AgentKnowledgeBindingVO {
    private String knowledgeId;
    private String knowledgeCode;
    private String knowledgeName;
    private String status;
    private String readiness;
    private Integer maxResults;
    private Boolean usable;
    private String unusableReason;
}
