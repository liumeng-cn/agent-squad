package com.agentsquad.squad.model.po;

import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库文档切片
 * <p>
 * 映射 sq_knowledge_segment，维护切片正文、文档内序号、内容摘要与索引状态，供关键词检索与向量化使用。
 */
@Data
@TableName(value = "sq_kb_segment", schema = "squad")
public class KnowledgeSegmentPO {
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
     * 切片业务ID
     */
    private Long segmentId;

    /**
     * 所属文档业务ID
     */
    private Long docId;

    /**
     * 所属知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 切片内容摘要，用于增量索引比对
     */
    private String indexHash;

    /**
     * 切片所属文档名称
     */
    private String name;

    /**
     * 文档内切片序号
     */
    @TableField("sort_no")
    private Integer positionNo;

    /**
     * 切片正文
     */
    private String content;

    /**
     * 索引状态
     */
    private KnowledgeIndexStatus status;

    /**
     * 是否参与检索
     */
    private Boolean enabled;

    /**
     * 编辑乐观锁修订号
     */
    private Long revision;

    /**
     * 创建人ID
     */
    private Long creatorId;

    /**
     * 创建人姓名
     */
    private String creatorName;

    /**
     * 创建时间，由数据库填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后更新人ID
     */
    private Long lastUpdaterId;

    /**
     * 最后更新人姓名
     */
    private String lastUpdaterName;

    /**
     * 最后更新时间，由数据库维护
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    /**
     * 逻辑删除时间，未删除为空
     */
    private Instant deletedAt;
}
