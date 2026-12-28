package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.time.Instant;

/**
 * 知识来源对象视图
 * <p>
 * 展示来源树中单个文档或节点的父子关系、入库文档ID与最近处理状态。
 */
@Data
public class KnowledgeSourceItemVO {
    private String itemId;
    private String sourceId;
    private String docId;
    private String parentItemId;
    private String sourceObjectId;
    private String sourceObjectType;
    private String sourceUrl;
    private String title;
    private String contentType;
    private String localStatus;
    private String lastError;
    private Instant createTime;
    private Instant lastUpdateTime;
}
