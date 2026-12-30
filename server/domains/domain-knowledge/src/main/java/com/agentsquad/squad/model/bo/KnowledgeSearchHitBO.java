package com.agentsquad.squad.model.bo;

import lombok.Data;

/**
 * 知识库检索命中
 * <p>
 * 检索工具与监控埋点共用的内部传递模型，携带切片定位信息与匹配分数。
 */
@Data
public class KnowledgeSearchHitBO {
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
     * 文档渐进式披露角色
     */
    private String docRole;

    /**
     * 文档来源键
     */
    private String sourceKey;

    /**
     * 文档精炼摘要
     */
    private String summary;

    /**
     * 匹配分数
     */
    private double score;
}
