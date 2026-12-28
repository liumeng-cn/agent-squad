package com.agentsquad.squad.v2.enums;

import java.util.Locale;

/**
 * 知识来源采集范围
 * <p>
 * 决定同步任务仅读取根节点还是沿父子层级展开页面树。
 */
public enum KnowledgeSourceScopeType {
    SINGLE("仅当前页"),
    SUBTREE("当前页及全部子页"),
    SUBTREE_DEPTH("指定深度子树"),
    SPACE("整个知识空间");

    private final String desc;

    KnowledgeSourceScopeType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 按编码解析采集范围
     */
    public static KnowledgeSourceScopeType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return SINGLE;
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return SINGLE;
        }
    }
}
