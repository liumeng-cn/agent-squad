package com.agentsquad.squad.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 模型用途分类
 * <p>
 * 区分对话模型与向量模型，分别用于 Agent 对话下拉与知识库向量模型下拉筛选。
 */
@Getter
@AllArgsConstructor
public enum ModelPurpose {
    /**
     * 对话与推理模型
     */
    CHAT("对话模型"),

    /**
     * 文本向量 Embedding 模型
     */
    EMBEDDING("向量模型");

    /**
     * 中文展示名称
     */
    private final String desc;
}
