package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.util.List;

/**
 * 模型调用监控总览
 * <p>
 * 与前端图表结构一一对应的聚合结果，应用侧聚合而非数据库分组，便于扩展与调试。
 */
@Data
public class ModelCallOverviewVO {
    /**
     * 统计窗口天数
     */
    private int windowDays;

    /**
     * 指标卡片
     */
    private List<ModelCallMetricCardVO> metrics;

    /**
     * 每日趋势
     */
    private List<ModelCallTrendPointVO> trend;

    /**
     * 供应商分布
     */
    private List<ModelCallDistributionItemVO> providerDistribution;

    /**
     * 调用类型分布
     */
    private List<ModelCallDistributionItemVO> callTypeDistribution;

    /**
     * 场景分布
     */
    private List<ModelCallDistributionItemVO> sceneDistribution;

    /**
     * 模型消耗排行
     */
    private List<ModelCallUsageItemVO> topModels;

    /**
     * 最近调用记录
     */
    private List<ModelCallRecentItemVO> recentCalls;
}
