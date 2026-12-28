package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.enums.KnowledgeSourceAuthMode;
import com.agentsquad.squad.v2.enums.KnowledgeSourceScopeType;
import com.agentsquad.squad.v2.model.bo.FeishuNodeBO;
import com.agentsquad.squad.v2.model.bo.FeishuTokenBO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceResolveDTO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceResolveVO;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 飞书来源预检服务
 * <p>
 * 负责解析飞书链接并同步读取根节点验证权限，任务创建和后续分页遍历由来源任务服务承接。
 */
@Service
public class FeishuSourceService {
    private static final Pattern TOKEN_PATTERN =
            Pattern.compile("/(wiki|docx|docs|sheet|sheets)/([^/?#]+)", Pattern.CASE_INSENSITIVE);

    @Resource
    private FeishuApiClient feishuApiClient;

    /**
     * 预检飞书链接
     */
    public KnowledgeSourceResolveVO resolve(KnowledgeSourceResolveDTO request) {
        FeishuTokenBO token = parseToken(request.getUrl());
        KnowledgeSourceAuthMode authMode = KnowledgeSourceAuthMode.fromCode(request.getAuthMode());
        KnowledgeSourceScopeType scopeType = KnowledgeSourceScopeType.fromCode(request.getScopeType());
        long tenantId = TenantContextUtils.currentTenantId();
        String accessToken = feishuApiClient.resolveAccessToken(tenantId, authMode, request.getUserAccessToken());
        FeishuNodeBO node = "wiki".equals(token.getObjType())
                ? feishuApiClient.getWikiNode(tenantId, token.getValue(), "wiki", accessToken)
                : feishuApiClient.getDocxDocument(tenantId, token.getValue(), accessToken);

        KnowledgeSourceResolveVO result = new KnowledgeSourceResolveVO();
        result.setReadable(Boolean.TRUE);
        result.setAuthMode(authMode.name());
        result.setScopeType(scopeType.name());
        result.setSpaceId(node.getSpaceId());
        result.setNodeToken(node.getNodeToken());
        result.setObjToken(node.getObjToken());
        result.setObjType(node.getObjType());
        result.setTitle(node.getTitle());
        result.setSourceUrl(request.getUrl().trim());
        result.setAvailableScopes("wiki".equals(token.getObjType())
                ? List.of("SINGLE", "SUBTREE", "SUBTREE_DEPTH", "SPACE")
                : List.of("SINGLE"));
        result.setPermissionHint("");
        return result;
    }

    /**
     * 解析飞书链接中的类型与令牌
     */
    public FeishuTokenBO parseToken(String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请输入飞书 docx 或 wiki 页面链接");
        }
        Matcher matcher = TOKEN_PATTERN.matcher(sourceUrl.trim());
        if (!matcher.find()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请输入飞书 docx 或 wiki 页面链接");
        }
        String prefix = matcher.group(1).toLowerCase(Locale.ROOT);
        String objType = "wiki".equals(prefix) ? "wiki" : "docx";
        return new FeishuTokenBO(matcher.group(2), objType);
    }
}
