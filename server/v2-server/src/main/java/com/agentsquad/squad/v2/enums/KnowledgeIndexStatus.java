package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 知识库索引状态
 * <p>
 * 文档、切片与异步任务共用同一组状态语义；任务额外有 CANCELLED，由任务状态单独判定。
 */
@Getter
public enum KnowledgeIndexStatus {
    PENDING("PENDING", "待处理"),
    RUNNING("RUNNING", "处理中"),
    SUCCESS("SUCCESS", "成功"),
    FAILED("FAILED", "失败");

    private final String code;

    private final String desc;

    KnowledgeIndexStatus(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
