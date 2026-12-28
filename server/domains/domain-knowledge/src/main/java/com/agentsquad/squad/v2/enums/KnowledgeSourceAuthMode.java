package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源授权模式
 * <p>
 * 团队知识默认使用企业应用身份，个人私有页面可使用用户授权令牌。
 */
public enum KnowledgeSourceAuthMode {
    BOT("应用身份"),
    USER("用户授权");

    private final String desc;

    KnowledgeSourceAuthMode(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析授权模式
     */
    public static KnowledgeSourceAuthMode fromCode(String code) {
        if (code == null || code.isBlank()) {
            return BOT;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return BOT;
        }
    }
}
