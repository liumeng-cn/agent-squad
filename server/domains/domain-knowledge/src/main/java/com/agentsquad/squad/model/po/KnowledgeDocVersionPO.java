package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识库文档版本
 * <p>
 * 记录文档内容在解析、索引和发布过程中的独立版本，供回滚和审计使用。
 */
@Data
@TableName(value = "sq_kb_doc_ver", schema = "squad", autoResultMap = true)
public class KnowledgeDocVersionPO {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId = 100001L;
    private Long docVersionId;
    private Long docId;
    private Integer versionNo;
    @TableField("fingerprint")
    private String sourceFingerprint;
    private String content;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> ingestionConfig;

    private String status;
    @TableField("error_msg")
    private String errorMessage;
    private Long creatorId;
    private String creatorName;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    private Long lastUpdaterId;
    private String lastUpdaterName;

    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    private Instant deletedAt;
}
