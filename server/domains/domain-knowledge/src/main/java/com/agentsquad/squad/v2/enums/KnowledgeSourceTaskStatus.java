package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源任务状态
 * <p>
 * 支持页面树导入场景下的部分成功状态，允许对失败子项发起单独重试。
 */
public enum KnowledgeSourceTaskStatus {
    PENDING("待处理"),
    RUNNING("运行中"),
    PARTIAL_SUCCESS("部分成功"),
    SUCCESS("成功"),
    FAILED("失败"),
    CANCELLED("已取消");

    private final String desc;

    KnowledgeSourceTaskStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析任务状态
     */
    public static KnowledgeSourceTaskStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return PENDING;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return PENDING;
        }
    }
}
