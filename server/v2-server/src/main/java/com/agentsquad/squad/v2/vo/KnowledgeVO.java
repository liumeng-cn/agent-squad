package com.agentsquad.squad.v2.vo;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 知识库管理视图
 * <p>
 * 附带文档与切片数量，便于列表页展示规模，不返回向量库连接凭据。
 */
@Data
public class KnowledgeVO {
    private String knowledgeId;

    private String tenantId;

    private String knowledgeCode;

    private String knowledgeName;

    private String description;

    private String coverUrl;

    private String tags;

    private String vectorStoreId;

    private String embeddingModelId;

    private Integer maxResults;

    private BigDecimal minScore;

    private ConfigStatus status;

    private ConfigReadiness readiness;

    private Long revision;

    private int docCount;

    private int segmentCount;

    private Instant createTime;

    private Instant lastUpdateTime;
}
