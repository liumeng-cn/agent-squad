package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源连接状态
 * <p>
 * 表示来源配置是否可用，异常时仍保留历史记录以便重新同步。
 */
public enum KnowledgeSourceStatus {
    ENABLED("启用"),
    DISABLED("禁用"),
    ERROR("异常");

    private final String desc;

    KnowledgeSourceStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析来源状态
     */
    public static KnowledgeSourceStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return ENABLED;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return ENABLED;
        }
    }
}
