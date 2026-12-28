package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源对象本地状态
 * <p>
 * 追踪单个外部对象在发现、入库、跳过、失权或失败中的状态。
 */
public enum KnowledgeSourceItemStatus {
    DISCOVERED("已发现"),
    INDEXED("已入库"),
    SKIPPED("未变更跳过"),
    FAILED("处理失败"),
    OUT_OF_SCOPE("移出范围"),
    ACCESS_LOST("权限失效");

    private final String desc;

    KnowledgeSourceItemStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析对象状态
     */
    public static KnowledgeSourceItemStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return DISCOVERED;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return DISCOVERED;
        }
    }
}
