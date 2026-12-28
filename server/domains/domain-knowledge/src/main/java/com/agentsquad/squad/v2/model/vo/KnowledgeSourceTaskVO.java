package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.time.Instant;

/**
 * 知识来源任务视图
 * <p>
 * 展示单次来源发现、增量同步或失败重试任务的执行状态、阶段与计数进度。
 */
@Data
public class KnowledgeSourceTaskVO {
    private String taskId;
    private String sourceId;
    private String sourceName;
    private String scopeType;
    private String taskType;
    private String status;
    private String stage;
    private Integer totalCount;
    private Integer successCount;
    private Integer failedCount;
    private String errorMessage;
    private Integer retryCount;
    private Instant startedAt;
    private Instant finishedAt;
    private Instant createTime;
    private Instant lastUpdateTime;
}
