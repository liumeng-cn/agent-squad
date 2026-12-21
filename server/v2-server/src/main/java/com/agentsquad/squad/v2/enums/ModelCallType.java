package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 模型调用类型
 * <p>
 * 监控总览按此维度聚合消耗；当前运行时链路只产生 CHAT 与 EMBEDDING 两类记录。
 */
@Getter
public enum ModelCallType {
    CHAT("CHAT", "对话"),
    EMBEDDING("EMBEDDING", "向量"),
    IMAGE("IMAGE", "文生图"),
    OCR("OCR", "图像识别");

    private final String code;

    private final String desc;

    ModelCallType(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析，未知时按对话处理
     */
    public static ModelCallType fromCode(String code) {
        for (ModelCallType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return CHAT;
    }
}
