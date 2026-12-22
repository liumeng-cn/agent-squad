package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 知识库索引阶段
 * <p>
 * 任务执行时逐阶段推进并落库，看门狗据此判断卡死位置并决定是否重新领取。
 */
@Getter
public enum KnowledgeIndexStage {
    PARSE("PARSE", "解析"),
    CHUNK("CHUNK", "分段"),
    EMBED("EMBED", "向量化"),
    PERSIST("PERSIST", "落库");

    private final String code;

    private final String desc;

    KnowledgeIndexStage(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
