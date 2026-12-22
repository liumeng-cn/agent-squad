package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 模型消耗排行项
 * <p>
 * 按模型聚合调用量、Token、失败次数与平均耗时。
 */
@Data
public class ModelCallUsageItemVO {
    private String modelId;

    private String modelName;

    private String provider;

    private long callCount;

    private long tokenCount;

    private long errorCount;

    private long avgDuration;
}
