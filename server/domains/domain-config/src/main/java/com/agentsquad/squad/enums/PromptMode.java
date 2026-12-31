package com.agentsquad.squad.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Agent 提示词编辑模式
 * <p>
 * 支持结构化分块填写或整体 Markdown 全自主编辑两种模式。
 */
@Getter
@AllArgsConstructor
public enum PromptMode {
    /**
     * 结构化分块模式
     */
    STRUCTURED("结构化分块"),

    /**
     * 整体 Markdown 编辑模式
     */
    MARKDOWN("整体 Markdown");

    /**
     * 中文展示名称
     */
    private final String desc;
}
