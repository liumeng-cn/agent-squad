package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 知识库召回测试结果
 *
 * 返回切片正文和来源标识，供管理台检查召回质量。
 */
@Data
public class KnowledgeRetrieveHitVO {
    private String segmentId;
    private String docId;
    private String knowledgeId;
    private String name;
    private String content;
    private Double score;
}
