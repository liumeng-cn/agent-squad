package com.agentsquad.squad.model.vo;

import lombok.Data;

/**
 * 可绑定知识库候选项视图
 */
@Data
public class KnowledgeOptionVO {
    private String knowledgeId;

    private String tenantId;

    private String knowledgeCode;

    private String knowledgeName;

    private String description;

    private Long revision;
}
