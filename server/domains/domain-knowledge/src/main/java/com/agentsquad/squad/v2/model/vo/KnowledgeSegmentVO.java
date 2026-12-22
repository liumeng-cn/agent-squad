package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.KnowledgeIndexStatus;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库切片视图
 * <p>
 * 供切片管理页查看与人工修正正文，附带内容摘要与索引状态。
 */
@Data
public class KnowledgeSegmentVO {
    private String segmentId;

    private String docId;

    private String knowledgeId;

    private String indexHash;

    private String name;

    private Integer positionNo;

    private String content;

    private KnowledgeIndexStatus status;

    private Boolean enabled;

    private Long revision;

    private Instant createTime;
}
