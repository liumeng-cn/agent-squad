package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 创建知识来源导入任务入参
 * <p>
 * 接收目标知识库、来源链接、采集范围与授权模式，创建来源配置并启动异步采集任务。
 */
@Data
public class KnowledgeSourceCreateDTO {
    /**
     * 目标知识库业务ID
     */
    @NotNull(message = "知识库ID不能为空")
    private Long knowledgeId;

    /**
     * 来源页面链接
     */
    @NotBlank(message = "来源链接不能为空")
    private String url;

    /**
     * 自定义来源名称，为空时使用根页面标题
     */
    private String sourceName;

    /**
     * 采集范围，支持 SINGLE、SUBTREE、SUBTREE_DEPTH、SPACE
     */
    private String scopeType = "SINGLE";

    /**
     * 限深子树最大深度，仅 SUBTREE_DEPTH 生效
     */
    private Integer maxDepth = 2;

    /**
     * 授权模式，支持 BOT 或 USER
     */
    private String authMode = "BOT";

    /**
     * 用户授权访问令牌，仅 USER 模式传入
     */
    private String userAccessToken;

    /**
     * 解析入库后是否自动发布文档版本
     */
    private Boolean autoPublish = Boolean.TRUE;

    /**
     * 是否开启 AI 知识加工（摘要生成与要点提炼）
     */
    private Boolean aiEnrich = Boolean.FALSE;
}
