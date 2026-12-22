package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 模型引用计数
 * <p>
 * 批量统计未删除 Agent 最新版本对模型的引用数，供列表页一次性回填。
 */
@Data
public class ModelUsageCountBO {
    /**
     * 模型业务ID
     */
    private Long modelId;

    /**
     * 去重 Agent 引用数
     */
    private Integer usageCount;
}