package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 监控指标卡片
 * <p>
 * 指标文案与提示由后端统一给出，前端按已知枚举值做本地化映射。
 */
@Data
public class ModelCallMetricCardVO {
    /**
     * 指标名称
     */
    private String label;

    /**
     * 格式化后的指标值
     */
    private String value;

    /**
     * 辅助说明
     */
    private String hint;

    /**
     * 展示色调
     */
    private String tone;
}
