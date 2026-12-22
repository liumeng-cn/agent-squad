package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 模型连通性探测结果
 * <p>
 * 探测失败不抛异常，统一以 success=false 携带可读中文原因返回。
 */
@Data
public class ModelProbeVO {
    /**
     * 是否探测成功
     */
    private Boolean success;

    /**
     * 探测耗时毫秒数
     */
    private Long durationMs;

    /**
     * 结果说明，失败时为可读中文原因
     */
    private String message;

    /**
     * 成功时的回复片段
     */
    private String replyPreview;
}