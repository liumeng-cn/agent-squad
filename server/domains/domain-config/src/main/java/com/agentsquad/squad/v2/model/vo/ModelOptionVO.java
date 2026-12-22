package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.ModelProvider;
import lombok.Data;

/**
 * 模型候选项视图
 * <p>
 * 供 Agent 配置选择模型，仅包含启用且就绪的模型。
 */
@Data
public class ModelOptionVO {
    /**
     * 模型业务ID
     */
    private String modelId;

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
     * 供应商中文名称
     */
    private String providerDesc;

    /**
     * 上游真实模型标识
     */
    private String modelIdentifier;

    /**
     * 是否为平台默认模型
     */
    private Boolean isDefault;
}