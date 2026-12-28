package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 知识来源视图
 * <p>
 * 返回已登记外部来源的基础信息、范围配置与当前连接状态。
 */
@Data
public class KnowledgeSourceVO {
    private String sourceId;
    private String knowledgeId;
    private String sourceType;
    private String sourceName;
    private String scopeType;
    private String authMode;
    private String status;
    private Map<String, Object> rootLocator;
    private Instant createTime;
    private Instant lastUpdateTime;
}
