package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 最近调用记录
 * <p>
 * 监控总览的最近调用表格行，不含任何请求正文与密钥信息。
 */
@Data
public class ModelCallRecentItemVO {
    private String modelName;

    private String provider;

    private String callType;

    private String scene;

    private String status;

    private Integer totalToken;

    private Long duration;

    private Long createTime;
}
