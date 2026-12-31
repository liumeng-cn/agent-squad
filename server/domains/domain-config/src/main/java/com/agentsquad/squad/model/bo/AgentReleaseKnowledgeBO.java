package com.agentsquad.squad.model.bo;

import lombok.Data;

/**
 * 发布知识库配置快照
 * <p>
 * 承载版本发布工作区的结构化数据，关联配置与发布快照分别维护。
 */
@Data
public class AgentReleaseKnowledgeBO {
    /**
     * 所属Agent业务ID
     */
    private Long ownerAgentId;

    /**
     * 知识库归属企业ID（0 表示全局共享）
     */
    private Long tenantId;

    /**
     * 知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 知识库编码
     */
    private String knowledgeCode;

    /**
     * 知识库名称
     */
    private String knowledgeName;

    /**
     * 发布时的配置修订号
     */
    private Long revision;

    /**
     * 向量模型业务ID
     */
    private Long embeddingModelId;

    /**
     * 召回条数
     */
    private Integer maxResults;

    /**
     * 最低相似度
     */
    private java.math.BigDecimal minScore;
}
