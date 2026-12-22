package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 知识库索引任务状态
 * <p>
 * 任务账本的状态迁移只允许 PENDING→RUNNING→SUCCESS/FAILED，以及 RUNNING→PENDING 的看门狗回收。
 */
@Getter
public enum KnowledgeIndexTaskStatus {
    PENDING("PENDING", "待处理"),
    RUNNING("RUNNING", "处理中"),
    SUCCESS("SUCCESS", "成功"),
    FAILED("FAILED", "失败"),
    CANCELLED("CANCELLED", "已取消");

    private final String code;

    private final String desc;

    KnowledgeIndexTaskStatus(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
