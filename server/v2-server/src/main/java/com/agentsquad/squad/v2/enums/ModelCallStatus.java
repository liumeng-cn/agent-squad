package com.agentsquad.squad.v2.enums;

import lombok.Getter;

/**
 * 模型调用结果
 * <p>
 * 成功与失败都落一条明细，供成功率与错误分布统计使用。
 */
@Getter
public enum ModelCallStatus {
    SUCCESS("SUCCESS", "成功"),
    ERROR("ERROR", "失败");

    private final String code;

    private final String desc;

    ModelCallStatus(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
