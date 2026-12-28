package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.util.List;

/**
 * 知识来源预检结果
 * <p>
 * 返回已解析的飞书根对象和可用导入范围，不创建来源任务或文档数据。
 */
@Data
public class KnowledgeSourceResolveVO {
    private Boolean readable;
    private String authMode;
    private String scopeType;
    private String spaceId;
    private String nodeToken;
    private String objToken;
    private String objType;
    private String title;
    private String sourceUrl;
    private List<String> availableScopes;
    private String permissionHint;
}
