package com.agentsquad.squad.model.po;

import com.agentsquad.squad.config.JsonbTypeHandler;
import com.agentsquad.squad.enums.KnowledgeSourceTaskStage;
import com.agentsquad.squad.enums.KnowledgeSourceTaskStatus;
import com.agentsquad.squad.enums.KnowledgeSourceTaskType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识来源异步任务
 * <p>
 * 映射 sq_knowledge_source_task，记录来源发现、增量同步与失败重试的执行状态、进度与断点游标。
 */
@Data
@TableName(value = "sq_kb_source_task", schema = "squad", autoResultMap = true)
public class KnowledgeSourceTaskPO {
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
     * 所属来源业务ID
     */
    private Long sourceId;

    /**
     * 任务类型
     */
    private KnowledgeSourceTaskType taskType;

    /**
     * 任务状态
     */
    private KnowledgeSourceTaskStatus status;

    /**
     * 当前执行阶段
     */
    private KnowledgeSourceTaskStage stage;

    /**
     * 发现总对象数
     */
    private Integer totalCount;

    /**
     * 成功处理数
     */
    private Integer successCount;

    /**
     * 失败处理数
     */
    private Integer failedCount;

    /**
     * 分页遍历与断点恢复游标
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> cursorJson;

    /**
     * 错误摘要
     */
    @TableField("error_msg")
    private String errorMessage;

    /**
     * 已重试次数
     */
    private Integer retryCount;

    /**
     * 领取任务的实例标识
     */
    private String instanceId;

    /**
     * 乐观锁修订号
     */
    private Long revision;

    /**
     * 开始执行时间
     */
    private Instant startedAt;

    /**
     * 结束时间
     */
    private Instant finishedAt;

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
}
