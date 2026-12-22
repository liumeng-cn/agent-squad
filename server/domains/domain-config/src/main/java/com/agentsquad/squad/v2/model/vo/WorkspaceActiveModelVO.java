package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 工作台生效模型摘要
 * <p>
 * 只暴露展示与能力判断所需字段，不暴露连接参数与密钥。
 */
@Data
public class WorkspaceActiveModelVO {
    /**
     * 模型业务ID，内置兜底模型为空
     */
    private String modelId;

    /**
     * 模型展示名称
     */
    private String modelName;

    /**
     * 是否支持图片输入
     */
    private Boolean supportsImageInput;
}
