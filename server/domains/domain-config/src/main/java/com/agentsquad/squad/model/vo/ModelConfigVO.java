package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.model.bo.ModelCapabilitiesBO;
import com.agentsquad.squad.model.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ModelProvider;
import com.agentsquad.squad.enums.ModelPurpose;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 模型配置视图
 * <p>
 * 管理与详情接口共用；密钥仅回显脱敏摘要，绝不返回明文。
 */
@Data
public class ModelConfigVO {
    /**
     * 模型业务ID
     */
    private String modelId;

    /**
     * 所属企业业务ID
     */
    private String tenantId;

    /**
     * 系统自动生成的模型编码
     */
    private String modelCode;

    /**
     * 后台展示名称
     */
    private String modelName;

    /**
     * 模型用途说明
     */
    private String description;

    /**
     * 模型用途分类
     */
    private ModelPurpose modelPurpose;

    /**
     * 模型供应商
     */
    private ModelProvider provider;

    /**
     * 供应商中文名称
     */
    private String providerDesc;

    /**
     * OpenAI 兼容接口地址
     */
    private String baseUrl;

    /**
     * 上游真实模型标识
     */
    private String modelIdentifier;

    /**
     * 密钥脱敏摘要
     */
    private String apiKeyMasked;

    /**
     * 是否已配置密钥
     */
    private Boolean hasApiKey;

    /**
     * 采样温度
     */
    private BigDecimal temperature;

    /**
     * 单次最大输出 Token 数
     */
    private Integer maxTokens;

    /**
     * 请求超时秒数
     */
    private Integer timeoutSeconds;

    /**
     * 是否开启深度思考模式
     */
    private Boolean enableThinking;

    /**
     * 是否显式声明支持图片输入
     */
    private Boolean supportsImageInput;

    /**
     * 模型能力声明
     */
    private ModelCapabilitiesBO capabilitiesJson;

    /**
     * 多模态调用参数
     */
    private ModelMultimodalParamsBO multimodalParamsJson;

    /**
     * 是否为平台默认模型
     */
    private Boolean isDefault;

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
     * 创建时间
     */
    private Instant createTime;

    /**
     * 最后更新时间
     */
    private Instant lastUpdateTime;

    /**
     * 未删除 Agent 最新版本中的引用数
     */
    private Integer usageCount;
}