package com.agentsquad.squad.v2.dto;

import com.agentsquad.squad.v2.enums.ModelProvider;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 模型连通性探测请求
 * <p>
 * 使用当前未保存表单参数发起极小对话请求；编辑已有模型时可携带模型ID沿用已存密钥。
 */
@Data
public class ModelProbeDTO {
    /**
     * 编辑已有模型时的模型业务ID，用于沿用已存密钥，新增时为空
     */
    @Positive
    private Long modelId;

    /**
     * 模型供应商
     */
    @NotNull
    private ModelProvider provider;

    /**
     * OpenAI 兼容接口地址
     */
    @NotBlank
    @Size(max = 2048)
    private String baseUrl;

    /**
     * 上游真实模型标识
     */
    @NotBlank
    @Size(max = 160)
    private String modelIdentifier;

    /**
     * 模型访问密钥，为空且携带模型ID时沿用已存密钥
     */
    @Size(max = 512)
    private String apiKey;

    /**
     * 探测超时秒数，服务端按上限 15 秒收敛
     */
    @Min(1)
    @Max(600)
    private Integer timeoutSeconds = 10;
}