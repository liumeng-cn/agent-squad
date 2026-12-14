package com.agentsquad.squad.v2.dto;

import com.agentsquad.squad.v2.bo.ModelCapabilitiesBO;
import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.enums.ModelProvider;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 模型保存请求
 * <p>
 * 新增与编辑统一提交，编码由系统自动生成；连接地址与模型标识允许暂存为空，由服务端判定就绪状态。
 */
@Data
public class ModelSaveDTO {
    /**
     * 编辑已有模型时的预期修订号，新增时为空
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 归属企业业务ID，仅平台超管新增时可指定，为空归属当前企业
     */
    private Long tenantId;

    /**
     * 后台展示名称
     */
    @NotBlank
    @Size(max = 120)
    private String modelName;

    /**
     * 模型用途说明
     */
    @Size(max = 500)
    private String description = "";

    /**
     * 模型供应商
     */
    @NotNull
    private ModelProvider provider;

    /**
     * OpenAI 兼容接口地址，为空时使用供应商默认地址
     */
    @Size(max = 2048)
    private String baseUrl = "";

    /**
     * 上游真实模型标识
     */
    @Size(max = 160)
    private String modelIdentifier = "";

    /**
     * 模型访问密钥，编辑时为空表示沿用已存密钥
     */
    @Size(max = 512)
    private String apiKey;

    /**
     * 采样温度，为空时使用模型默认值
     */
    @DecimalMin("0")
    @DecimalMax("2")
    private BigDecimal temperature;

    /**
     * 单次最大输出 Token 数，为空时不限
     */
    @Min(1)
    @Max(262144)
    private Integer maxTokens;

    /**
     * 请求超时秒数
     */
    @Min(5)
    @Max(600)
    private Integer timeoutSeconds = 60;

    /**
     * 是否开启深度思考模式
     */
    private Boolean enableThinking = Boolean.FALSE;

    /**
     * 是否显式声明支持图片输入
     */
    private Boolean supportsImageInput = Boolean.FALSE;

    /**
     * 模型能力声明，为空使用平台默认
     */
    private ModelCapabilitiesBO capabilitiesJson;

    /**
     * 多模态调用参数，为空使用平台默认
     */
    private ModelMultimodalParamsBO multimodalParamsJson;
}