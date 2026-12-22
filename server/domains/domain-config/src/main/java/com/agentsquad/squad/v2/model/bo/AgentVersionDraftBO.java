package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import lombok.Data;

/**
 * Agent 配置版本落库草稿
 * <p>
 * 承载一次保存解析出的版本字段，供写入不可变配置版本时统一传递，避免长参数列表。
 */
@Data
public class AgentVersionDraftBO {
    /**
     * 所属 Agent 业务ID
     */
    private Long agentId;

    /**
     * 配置版本号
     */
    private Integer versionNo;

    /**
     * 版本就绪状态
     */
    private ConfigReadiness readiness;

    /**
     * 职责描述
     */
    private String description;

    /**
     * 结构化提示词分块
     */
    private PromptSectionsBO sections;

    /**
     * 最大执行步数，空值使用平台默认值
     */
    private Integer maxIters;

    /**
     * 指定模型业务ID，为空时沿用平台默认模型
     */
    private Long modelId;
}