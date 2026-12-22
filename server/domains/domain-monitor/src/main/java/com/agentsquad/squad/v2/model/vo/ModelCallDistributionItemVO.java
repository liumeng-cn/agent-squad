package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 分布项
 * <p>
 * 供应商、调用类型与场景三类分布共用，按调用次数降序输出。
 */
@Data
public class ModelCallDistributionItemVO {
    /**
     * 分布名称
     */
    private String name;

    /**
     * 调用次数
     */
    private long callCount;

    /**
     * Token 消耗
     */
    private long tokenCount;
}
