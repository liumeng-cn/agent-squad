package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.ModelProvider;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 运行时模型连接参数
 * <p>
 * 供 Agent 运行链路解析默认或指定模型使用，包含明文密钥，仅限服务内部传递，不得投影为接口返参。
 */
@Data
public class ResolvedModelSpecBO {
    /**
     * 模型业务ID
     */
    private Long modelId;

    /**
     * 模型编码
     */
    private String modelCode;

    /**
     * 后台展示名称
     */
    private String modelName;

    /**
     * 模型供应商
     */
    private ModelProvider provider;

    /**
     * OpenAI 兼容接口地址
     */
    private String baseUrl;

    /**
     * 上游真实模型标识
     */
    private String modelIdentifier;

    /**
     * 模型访问密钥明文
     */
    private String apiKey;

    /**
     * 采样温度，为空时使用模型默认值
     */
    private BigDecimal temperature;

    /**
     * 单次最大输出 Token 数，为空时不限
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
}