package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.enums.ModelCallStatus;
import com.agentsquad.squad.v2.enums.ModelCallType;
import lombok.Data;

/**
 * 模型调用记录
 * <p>
 * 监控埋点的统一入参，由中间件或业务调用点组装，交给记录器异步落库。
 */
@Data
public class ModelCallRecordBO {
    /**
     * 归属企业业务ID（在调用线程显式捕获，避免异步落库丢失租户上下文）
     */
    private Long tenantId;

    /**
     * 模型配置业务ID
     */
    private Long modelId;

    /**
     * 模型编码
     */
    private String modelCode = "";

    /**
     * 上游真实模型标识
     */
    private String modelName = "";

    /**
     * 模型供应商
     */
    private String provider = "";

    /**
     * 调用类型
     */
    private ModelCallType callType = ModelCallType.CHAT;

    /**
     * 调用场景
     */
    private ModelCallScene scene = ModelCallScene.AGENT_CHAT;

    /**
     * 调用结果
     */
    private ModelCallStatus status = ModelCallStatus.SUCCESS;

    /**
     * 输入 Token 数
     */
    private int inputToken;

    /**
     * 输出 Token 数
     */
    private int outputToken;

    /**
     * 总 Token 数，为 0 时由输入输出补齐
     */
    private int totalToken;

    /**
     * 调用耗时毫秒
     */
    private long durationMs;

    /**
     * 批量处理条目数
     */
    private int itemCount;

    /**
     * 错误信息摘要
     */
    private String errorMessage = "";

    /**
     * 原生会话ID
     */
    private String sessionId = "";

    /**
     * 交互ID
     */
    private String interactionId = "";
}
