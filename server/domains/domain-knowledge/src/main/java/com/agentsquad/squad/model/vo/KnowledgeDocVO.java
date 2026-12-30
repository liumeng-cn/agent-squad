package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.KnowledgeDocRole;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识库文档视图
 * <p>
 * 返回索引与向量化状态、错误摘要及分段配置，不返回原始文件二进制。
 */
@Data
public class KnowledgeDocVO {
    private String docId;

    private String knowledgeId;

    private String parentId;

    private String name;

    private KnowledgeDocType docType;

    private String extension;

    private String storageKey;

    private String sourceUrl;

    private String content;

    private Long sizeBytes;

    private Boolean enabled;

    private KnowledgeIndexStatus indexingStatus;

    private KnowledgeIndexStatus embedStatus;

    private String embedError;

    private Instant embedStartTime;

    private Instant embedEndTime;

    private Map<String, Object> ingestionConfig;

    private KnowledgeDocRole docRole;

    private String sourceKey;

    private String summary;

    private Map<String, Object> metaJson;

    private Long revision;

    private Instant createTime;

    private Instant lastUpdateTime;
}
