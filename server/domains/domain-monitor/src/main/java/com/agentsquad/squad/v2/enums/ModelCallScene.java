package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 模型调用场景
 * <p>
 * 区分同一模型在不同业务链路下的调用，监控报表按场景维度聚合消耗。
 */
@Getter
public enum ModelCallScene {
    AGENT_CHAT("AGENT_CHAT", "Agent 对话"),
    DATA_ANALYSIS("DATA_ANALYSIS", "智能问数"),
    KNOWLEDGE_INDEX("KNOWLEDGE_INDEX", "知识库向量化"),
    KNOWLEDGE_RETRIEVE("KNOWLEDGE_RETRIEVE", "知识库检索召回"),
    SKILL_INVOKE("SKILL_INVOKE", "技能调用"),
    MODEL_PROBE("MODEL_PROBE", "模型连通性探测"),
    IMAGE_GENERATE("IMAGE_GENERATE", "文生图"),
    IMAGE_OCR("IMAGE_OCR", "图像识别"),
    UNKNOWN("UNKNOWN", "未标注");

    private final String code;

    private final String desc;

    ModelCallScene(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析，未知时归为未标注
     */
    public static ModelCallScene fromCode(String code) {
        for (ModelCallScene scene : values()) {
            if (scene.code.equals(code)) {
                return scene;
            }
        }
        return UNKNOWN;
    }
}
