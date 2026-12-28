package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源类型
 * <p>
 * 区分飞书知识库、飞书云文档、本地上传与网页来源，便于后续扩展多类型采集适配器。
 */
public enum KnowledgeSourceType {
    FEISHU_WIKI("飞书知识库"),
    FEISHU_DOC("飞书云文档"),
    FILE_UPLOAD("文件上传"),
    WEB_PAGE("网页抓取"),
    HTTP_API("HTTP接口");

    private final String desc;

    KnowledgeSourceType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析来源类型
     */
    public static KnowledgeSourceType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return FEISHU_WIKI;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return FEISHU_WIKI;
        }
    }
}
