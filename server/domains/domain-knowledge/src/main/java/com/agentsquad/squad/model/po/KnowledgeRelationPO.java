package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.KnowledgeRelationVerification;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 知识库业务实体关系
 * <p>
 * 映射 sq_knowledge_relation，借鉴 BKN 关系定义模型保存实体间关联、基数、可信度及证据文档引用。
 */
@Data
@TableName(value = "sq_kb_relation", schema = "squad", autoResultMap = true)
public class KnowledgeRelationPO {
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
     * 关系业务ID
     */
    private Long relationId;

    /**
     * 所属知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 知识库内幂等关系键
     */
    private String relationKey;

    /**
     * 起点实体名称
     */
    private String subjectName;

    /**
     * 起点实体别名列表
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<String> subjectAliases;

    /**
     * 关系谓词
     */
    private String predicate;

    /**
     * 终点实体名称
     */
    private String objectName;

    /**
     * 终点实体别名列表
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<String> objectAliases;

    /**
     * 关联键、粒度与业务条件说明
     */
    private String conditionText;

    /**
     * 基数说明
     */
    private String cardinality;

    /**
     * 可信度等级
     */
    private KnowledgeRelationVerification verification;

    /**
     * 证据文档业务ID列表
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<Long> evidenceDocIds;

    /**
     * 原始证据节点标识列表
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<String> evidenceTokens;

    /**
     * 扩展元数据
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> metaJson;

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
