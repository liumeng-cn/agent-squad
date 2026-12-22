package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 租约获取命令
 * <p>
 * 集中准入层所需的业务标识与审计信息，避免方法参数散落。
 */
@Data
public class TurnLeaseAcquireBO {
    /**
     * 归属企业业务ID。
     */
    private Long tenantId;

    /**
     * 原生会话ID。
     */
    private String sessionId;

    /**
     * 业务对话ID。
     */
    private String convId;

    /**
     * 目标轮次ID。
     */
    private String turnId;

    /**
     * 目标执行标识，提交时尚未生成可为空。
     */
    private String runId;

    /**
     * 创建人ID。
     */
    private Long creatorId;

    /**
     * 创建人姓名。
     */
    private String creatorName;
}
