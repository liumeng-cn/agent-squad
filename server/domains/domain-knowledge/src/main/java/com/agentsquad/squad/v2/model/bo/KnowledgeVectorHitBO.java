package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 向量检索命中
 * <p>
 * pgvector 余弦距离换算后的相似度与切片定位，用于与关键词召回做融合排序。
 */
@Data
public class KnowledgeVectorHitBO {
    /**
     * 切片业务ID
     */
    private Long segmentId;

    /**
     * 文档业务ID
     */
    private Long docId;

    /**
     * 知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 文档名称
     */
    private String name;

    /**
     * 切片正文
     */
    private String content;

    /**
     * 余弦相似度，1 为完全一致
     */
    private double score;
}
