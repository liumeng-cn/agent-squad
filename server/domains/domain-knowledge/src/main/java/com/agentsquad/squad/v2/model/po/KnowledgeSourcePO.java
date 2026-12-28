package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.KnowledgeSourceAuthMode;
import com.agentsquad.squad.v2.enums.KnowledgeSourceScopeType;
import com.agentsquad.squad.v2.enums.KnowledgeSourceStatus;
import com.agentsquad.squad.v2.enums.KnowledgeSourceType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识来源配置
 * <p>
 * 映射 sq_knowledge_source，保存外部知识来源连接信息、根定位器、授权模式与同步范围。
 */
@Data
@TableName(value = "sq_knowledge_source", schema = "squad", autoResultMap = true)
public class KnowledgeSourcePO {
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
     * 来源业务ID
     */
    private Long sourceId;

    /**
     * 所属知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 来源类型
     */
    private KnowledgeSourceType sourceType;

    /**
     * 来源显示名称
     */
    private String sourceName;

    /**
     * 采集范围
     */
    private KnowledgeSourceScopeType scopeType;

    /**
     * 根对象定位信息
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> rootLocator;

    /**
     * 授权模式
     */
    private KnowledgeSourceAuthMode authMode;

    /**
     * 扩展配置
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> configJson;

    /**
     * 来源状态
     */
    private KnowledgeSourceStatus status;

    /**
     * 乐观锁修订号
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
     * 创建时间
     */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后修改人ID
     */
    private Long lastUpdaterId;

    /**
     * 最后修改人姓名
     */
    private String lastUpdaterName;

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
