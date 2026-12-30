package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.KnowledgeDocRole;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识库文档节点
 * <p>
 * 映射 sq_knowledge_doc，维护原始文件、目录、链接与文本节点，以及解析向量化的状态与错误信息。
 */
@Data
@TableName(value = "sq_kb_doc", schema = "squad", autoResultMap = true)
public class KnowledgeDocPO {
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
     * 文档业务ID
     */
    private Long docId;

    /**
     * 所属知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 父目录节点业务ID
     */
    private Long parentId;

    /**
     * 文档或目录名称
     */
    private String name;

    /**
     * 节点类型
     */
    private KnowledgeDocType docType;

    /**
     * 文件扩展名
     */
    private String extension;

    /**
     * 原始文件存储对象键
     */
    private String storageKey;

    /**
     * 链接型文档来源地址
     */
    private String sourceUrl;

    /**
     * 文本型文档正文或解析后内容
     */
    private String content;

    /**
     * 原始文件字节大小
     */
    private Long sizeBytes;

    /**
     * 是否参与检索
     */
    private Boolean enabled;

    /**
     * 索引状态
     */
    private KnowledgeIndexStatus indexingStatus;

    /**
     * 向量化状态
     */
    private KnowledgeIndexStatus embedStatus;

    /**
     * 向量化错误信息
     */
    @TableField("error_msg")
    private String embedError;

    /**
     * 向量化开始时间
     */
    private Instant embedStartTime;

    /**
     * 向量化结束时间
     */
    private Instant embedEndTime;

    /**
     * 分段与解析配置
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> ingestionConfig;

    /**
     * 渐进式披露文档角色
     */
    private KnowledgeDocRole docRole;

    /**
     * 知识包内稳定相对路径或来源键
     */
    private String sourceKey;

    /**
     * 文档精炼摘要
     */
    private String summary;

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
