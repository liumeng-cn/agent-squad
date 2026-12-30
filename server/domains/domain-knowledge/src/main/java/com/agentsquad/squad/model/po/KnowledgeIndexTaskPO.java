package com.agentsquad.squad.model.po;

import com.agentsquad.squad.enums.KnowledgeIndexStage;
import com.agentsquad.squad.enums.KnowledgeIndexTaskStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 知识库异步索引任务
 * <p>
 * 映射 sq_knowledge_index_task，作为任务账本支撑领取、阶段推进、失败重试与看门狗回收。
 */
@Data
@TableName(value = "sq_kb_index_task", schema = "squad")
public class KnowledgeIndexTaskPO {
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
     * 任务业务ID
     */
    private Long taskId;

    /**
     * 目标知识库业务ID
     */
    private Long knowledgeId;

    /**
     * 目标文档业务ID
     */
    private Long docId;

    /**
     * 任务状态
     */
    private KnowledgeIndexTaskStatus status;

    /**
     * 当前阶段
     */
    private KnowledgeIndexStage stage;

    /**
     * 已重试次数
     */
    private Integer retryCount;

    /**
     * 失败原因摘要
     */
    @TableField("error_msg")
    private String errorMessage;

    /**
     * 领取任务的应用实例标识
     */
    private String instanceId;

    /**
     * 开始处理时间
     */
    private Instant startedAt;

    /**
     * 结束时间
     */
    private Instant finishedAt;

    /**
     * 状态迁移乐观锁修订号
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
}
