package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.config.properties.FeishuProperties;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceResolveDTO;
import com.agentsquad.squad.v2.model.bo.FeishuTokenBO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceResolveVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 飞书来源预检服务
 * <p>
 * 负责解析飞书链接并同步读取根节点，任务创建和后续分页遍历由来源任务服务承接。
 */
@Service
public class FeishuSourceService {
    private static final Pattern TOKEN_PATTERN = Pattern.compile("/(wiki|docx|docs|sheet|sheets)/([^/?#]+)", Pattern.CASE_INSENSITIVE);

    @Resource
    private FeishuProperties properties;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 预检飞书链接
     */
    public KnowledgeSourceResolveVO resolve(KnowledgeSourceResolveDTO request) {
        FeishuTokenBO token = parseToken(request.getUrl());
        JsonNode node = getNode(token);
        KnowledgeSourceResolveVO result = new KnowledgeSourceResolveVO();
        result.setReadable(Boolean.TRUE);
        result.setAuthMode(normalize(request.getAuthMode(), "BOT"));
        result.setScopeType(normalize(request.getScopeType(), "SINGLE"));
        result.setSpaceId(text(node, "space_id"));
        result.setNodeToken(text(node, "node_token"));
        result.setObjToken(text(node, "obj_token"));
        result.setObjType(text(node, "obj_type"));
        result.setTitle(text(node, "title"));
        result.setSourceUrl(request.getUrl().trim());
        result.setAvailableScopes(List.of("SINGLE", "SUBTREE", "SUBTREE_DEPTH"));
        result.setPermissionHint("");
        return result;
    }

    private JsonNode getNode(FeishuTokenBO token) {
        String accessToken = properties.getTenantAccessToken();
        if (accessToken == null || accessToken.isBlank()) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书应用尚未配置 tenant_access_token");
        }
        try {
            String query = "?token=" + token.getValue() + "&obj_type=" + token.getObjType();
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(properties.getConnectTimeoutSeconds())).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl()
                            + "/open-apis/wiki/v2/spaces/get_node" + query))
                    .timeout(Duration.ofSeconds(properties.getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + accessToken.trim())
                    .header("Content-Type", "application/json; charset=utf-8")
                    .GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode body = objectMapper.readTree(response.body());
            if (response.statusCode() != 200 || body.path("code").asInt(-1) != 0) {
                throw new BusinessException(ApiCode.FORBIDDEN, "飞书页面不可读取：" + body.path("msg").asText("权限或链接无效"));
            }
            return body.path("data").path("node");
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书页面预检失败");
        }
    }

    private FeishuTokenBO parseToken(String sourceUrl) {
        Matcher matcher = TOKEN_PATTERN.matcher(sourceUrl.trim());
        if (!matcher.find()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请输入飞书 docx 或 wiki 页面链接");
        }
        String prefix = matcher.group(1).toLowerCase(Locale.ROOT);
        String objType = "wiki".equals(prefix) ? "wiki" : "docx";
        return new FeishuTokenBO(matcher.group(2), objType);
    }

    private String text(JsonNode node, String field) {
        return node.path(field).asText("");
    }

    private String normalize(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim().toUpperCase(Locale.ROOT);
    }

}
