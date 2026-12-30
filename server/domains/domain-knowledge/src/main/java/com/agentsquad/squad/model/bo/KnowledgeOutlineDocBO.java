package com.agentsquad.squad.model.bo;

import lombok.Data;

/**
 * 知识库大纲文档摘要
 * <p>
 * 用于渐进式披露入口和主题目录层，仅返回定位标识与精炼摘要，避免一次注入大量原文。
 */
@Data
public class KnowledgeOutlineDocBO {
    /**
     * 文档业务ID
     */
    private String docId;

    /**
     * 所属知识库业务ID
     */
    private String knowledgeId;

    /**
     * 文档名称
     */
    private String name;

    /**
     * 文档角色编码
     */
    private String docRole;

    /**
     * 文档来源键
     */
    private String sourceKey;

    /**
     * 精炼摘要
     */
    private String summary;
}
