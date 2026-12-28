package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.KnowledgeSourceItemStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识来源对象账本
 * <p>
 * 映射 sq_knowledge_source_item，维护来源树中的节点层级、外部标识、本地文档映射与增量指纹。
 */
@Data
@TableName(value = "sq_knowledge_source_item", schema = "squad", autoResultMap = true)
public class KnowledgeSourceItemPO {
    /**
     * 内部存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * 来源对象业务ID
     */
    private Long itemId;

    /**
     * 所属来源业务ID
     */
    private Long sourceId;

    /**
     * 所属知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 关联的本地知识文档业务ID
     */
    private Long docId;

    /**
     * 父来源对象业务ID
     */
    private Long parentItemId;

    /**
     * 来源侧对象唯一标识
     */
    private String sourceObjectId;

    /**
     * 来源侧对象类型
     */
    private String sourceObjectType;

    /**
     * 原始来源链接
     */
    private String sourceUrl;

    /**
     * 对象标题
     */
    private String title;

    /**
     * 内容类型
     */
    private String contentType;

    /**
     * 来源侧更新时间
     */
    private Instant sourceUpdatedAt;

    /**
     * 来源侧修订号
     */
    private String sourceRevision;

    /**
     * 内容摘要指纹
     */
    private String contentFingerprint;

    /**
     * 本地处理状态
     */
    private KnowledgeSourceItemStatus localStatus;

    /**
     * 最近一次失败原因
     */
    private String lastError;

    /**
     * 节点扩展元数据
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> metadataJson;

    /**
     * 创建时间
     */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后修改时间
     */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    /**
     * 软删除时间
     */
    private Instant deletedAt;
}
