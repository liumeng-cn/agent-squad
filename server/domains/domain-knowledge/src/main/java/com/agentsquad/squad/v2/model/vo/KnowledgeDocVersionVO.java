package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.time.Instant;

/**
 * 知识库文档版本视图
 * <p>
 * 对外展示版本编号、处理状态与审计时间，不暴露内部存储主键。
 */
@Data
public class KnowledgeDocVersionVO {
    private String docVersionId;
    private String docId;
    private Integer versionNo;
    private String sourceFingerprint;
    private String status;
    private String errorMessage;
    private Instant createTime;
    private Instant lastUpdateTime;
}
