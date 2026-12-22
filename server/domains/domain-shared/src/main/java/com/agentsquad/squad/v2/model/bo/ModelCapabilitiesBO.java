package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 模型能力声明
 * <p>
 * 作为模型配置 capabilities_json 的结构化模型，描述模型具备的输入输出模态能力。
 */
@Data
public class ModelCapabilitiesBO {
    /**
     * 是否支持图片输入
     */
    private Boolean supportsImageInput = Boolean.FALSE;

    /**
     * 平台默认能力声明，全部关闭
     */
    public static ModelCapabilitiesBO defaults() {
        return new ModelCapabilitiesBO();
    }

    /**
     * 按图片输入支持标记构造能力声明
     */
    public static ModelCapabilitiesBO of(boolean supportsImageInput) {
        ModelCapabilitiesBO capabilities = new ModelCapabilitiesBO();
        capabilities.setSupportsImageInput(supportsImageInput);
        return capabilities;
    }
}
