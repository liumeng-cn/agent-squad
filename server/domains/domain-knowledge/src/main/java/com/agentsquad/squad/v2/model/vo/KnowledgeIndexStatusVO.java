package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.KnowledgeIndexStage;
import com.agentsquad.squad.v2.enums.KnowledgeIndexTaskStatus;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库索引任务状态视图
 * <p>
 * 供前端轮询任务进度与展示失败原因。
 */
@Data
public class KnowledgeIndexStatusVO {
    private String taskId;

    private String docId;

    private String knowledgeId;

    private KnowledgeIndexTaskStatus status;

    private KnowledgeIndexStage stage;

    private Integer retryCount;

    private String errorMessage;

    private Instant startedAt;

    private Instant finishedAt;

    private int segmentCount;
}
