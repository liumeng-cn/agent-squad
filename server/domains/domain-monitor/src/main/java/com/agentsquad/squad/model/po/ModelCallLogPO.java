package com.agentsquad.squad.model.po;

import com.agentsquad.squad.enums.ModelCallStatus;
import com.agentsquad.squad.enums.ModelCallType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 模型调用监控明细
 * <p>
 * 映射 sq_mon_model_call_log，只追加不修改，记录模型、场景、Token、耗时与结果供监控总览聚合。
 */
@Data
@TableName(value = "sq_mon_model_call", schema = "squad")
public class ModelCallLogPO {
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
     * 日志业务ID
     */
    private Long logId;

    /**
     * 模型配置业务ID
     */
    private Long modelId;

    /**
     * 模型编码
     */
    private String modelCode;

    /**
     * 上游真实模型标识
     */
    private String modelName;

    /**
     * 模型供应商
     */
    private String provider;

    /**
     * 调用类型
     */
    private ModelCallType callType;

    /**
     * 调用场景
     */
    private String scene;

    /**
     * 调用结果
     */
    private ModelCallStatus status;

    /**
     * 输入 Token 数
     */
    private Integer inputToken;

    /**
     * 输出 Token 数
     */
    private Integer outputToken;

    /**
     * 总 Token 数
     */
    private Integer totalToken;

    /**
     * 调用耗时毫秒
     */
    private Long durationMs;

    /**
     * 批量调用处理条目数
     */
    private Integer itemCount;

    /**
     * 错误信息摘要
     */
    @TableField("error_msg")
    private String errorMessage;

    /**
     * 原生会话ID
     */
    private String sessionId;

    /**
     * 交互ID
     */
    private String interactionId;

    /**
     * 触发用户ID
     */
    private Long creatorId;

    /**
     * 触发用户姓名
     */
    private String creatorName;

    /**
     * 调用发生时间，由数据库填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;
}
