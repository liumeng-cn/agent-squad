package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * Agent 关联知识空间摘要
 *
 * 用于工作台展示和绑定校验。
 */
@Data
public class AgentKnowledgeBindingBO {
    private Long tenantId;
    private Long revision;
    private Long embeddingModelId;
    private java.math.BigDecimal minScore;
    private Long knowledgeId;
    private String knowledgeCode;
    private String knowledgeName;
    private String status;
    private String readiness;
    private Integer maxResults;
    private Boolean usable;
    private String unusableReason;
}
