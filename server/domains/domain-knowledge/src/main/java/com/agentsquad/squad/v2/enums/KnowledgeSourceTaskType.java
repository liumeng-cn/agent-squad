package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源任务类型
 * <p>
 * 区分首次发现导入、增量同步、失败项重试解析与重建索引。
 */
public enum KnowledgeSourceTaskType {
    DISCOVER("发现并导入"),
    SYNC("增量同步"),
    REPARSE("重新解析"),
    REINDEX("重建索引");

    private final String desc;

    KnowledgeSourceTaskType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析任务类型
     */
    public static KnowledgeSourceTaskType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return DISCOVER;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return DISCOVER;
        }
    }
}
