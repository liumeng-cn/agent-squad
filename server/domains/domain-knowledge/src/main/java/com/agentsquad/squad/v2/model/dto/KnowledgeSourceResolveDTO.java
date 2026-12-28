package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 知识来源预检请求
 * <p>
 * 接收用户粘贴的飞书页面链接，在创建异步任务前验证来源身份和根对象权限。
 */
@Data
public class KnowledgeSourceResolveDTO {
    @NotBlank
    private String url;

    private String authMode = "BOT";

    private String scopeType = "SINGLE";

    private String userAccessToken;
}
