package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 调用趋势点
 * <p>
 * 按天聚合调用次数与 Token 消耗，缺失日期由后端补零保证图表连续。
 */
@Data
public class ModelCallTrendPointVO {
    /**
     * 日期标签 MM-dd
     */
    private String date;

    /**
     * 当日调用次数
     */
    private long callCount;

    /**
     * 当日 Token 消耗
     */
    private long tokenCount;
}
