package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.ModelProvider;
import com.agentsquad.squad.enums.ModelPurpose;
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
     * 所属企业业务ID（0 为全局共享）
     */
    private String tenantId;

    /**
     * 模型编码
     */
    private String modelCode;

    /**
     * 后台展示名称
     */
    private String modelName;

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
     * 上游真实模型标识
     */
    private String modelIdentifier;

    /**
     * 是否支持图片输入
     */
    private Boolean supportsImageInput;

    /**
     * 是否为平台默认模型
     */
    private Boolean isDefault;
}