package com.agentsquad.squad.v2.po;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 知识库目录
 * <p>
 * 映射 sq_knowledge，维护召回参数、向量库与向量模型绑定、启停与就绪状态。
 */
@Data
@TableName(value = "sq_knowledge", schema = "squad_chat")
public class KnowledgePO {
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
     * 知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 知识库唯一编码
     */
    private String knowledgeCode;

    /**
     * 知识库名称
     */
    private String knowledgeName;

    /**
     * 知识库描述
     */
    private String description;

    /**
     * 封面地址
     */
    private String coverUrl;

    /**
     * 标签，逗号分隔
     */
    private String tags;

    /**
     * 绑定的向量库业务ID
     */
    private Long vectorStoreId;

    /**
     * 绑定的向量模型业务ID
     */
    private Long embeddingModelId;

    /**
     * 单次召回最大条数
     */
    private Integer maxResults;

    /**
     * 召回最低分数阈值
     */
    private BigDecimal minScore;

    /**
     * 启停状态
     */
    private ConfigStatus status;

    /**
     * 就绪状态
     */
    private ConfigReadiness readiness;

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
