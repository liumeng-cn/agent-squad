package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源任务执行阶段
 * <p>
 * 标识来源任务在连接、发现、抓取、解析与提交索引中的当前位置。
 */
public enum KnowledgeSourceTaskStage {
    CONNECT("连接校验"),
    DISCOVER("目录发现"),
    FETCH("读取内容"),
    PARSE("解析转换"),
    INDEX("提交索引"),
    DONE("已完成");

    private final String desc;

    KnowledgeSourceTaskStage(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析执行阶段
     */
    public static KnowledgeSourceTaskStage fromCode(String code) {
        if (code == null || code.isBlank()) {
            return CONNECT;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return CONNECT;
        }
    }
}
