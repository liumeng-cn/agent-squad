package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.config.properties.FeishuProperties;
import com.agentsquad.squad.v2.enums.KnowledgeSourceAuthMode;
import com.agentsquad.squad.v2.model.bo.FeishuBlockPageBO;
import com.agentsquad.squad.v2.model.bo.FeishuNodeBO;
import com.agentsquad.squad.v2.model.bo.FeishuNodePageBO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 飞书 Open API HTTP 客户端
 * <p>
 * 封装应用令牌自动换取与缓存、Wiki 节点查询、子节点分页遍历以及 Docx 文档块分页读取。
 */
@Slf4j
@Service
public class FeishuApiClient {
    private static final long TOKEN_REFRESH_BUFFER_SECONDS = 120L;

    @Resource
    private FeishuProperties feishuProperties;

    @Resource
    private ObjectMapper objectMapper;

    private volatile String cachedTenantToken = "";

    private volatile Instant cachedTokenExpireAt = Instant.EPOCH;

    /**
     * 解析本次请求使用的飞书访问令牌
     */
    public String resolveAccessToken(KnowledgeSourceAuthMode authMode, String userAccessToken) {
        if (authMode == KnowledgeSourceAuthMode.USER) {
            if (userAccessToken == null || userAccessToken.isBlank()) {
                throw new BusinessException(ApiCode.UNAUTHORIZED, "用户授权模式需要提供有效的 user_access_token");
            }
            return userAccessToken.trim();
        }
        if (hasAppCredentials()) {
            return getOrRefreshTenantToken();
        }
        String configured = feishuProperties.getTenantAccessToken();
        if (configured == null || configured.isBlank()) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE,
                    "飞书应用尚未配置 appId/appSecret 或 tenantAccessToken");
        }
        return configured.trim();
    }

    /**
     * 查询单个 Wiki 节点信息
     */
    public FeishuNodeBO getWikiNode(String token, String objType, String accessToken) {
        String query = "?token=" + encode(token) + "&obj_type=" + encode(objType);
        JsonNode data = getJson("/open-apis/wiki/v2/spaces/get_node" + query, accessToken);
        return parseNode(data.path("node"));
    }

    /**
     * 查询单个新版云文档元信息
     */
    public FeishuNodeBO getDocxDocument(String documentId, String accessToken) {
        JsonNode data = getJson("/open-apis/docx/v1/documents/" + encode(documentId), accessToken);
        JsonNode doc = data.path("document");
        FeishuNodeBO node = new FeishuNodeBO();
        node.setObjToken(text(doc, "document_id").isBlank() ? documentId : text(doc, "document_id"));
        node.setNodeToken(node.getObjToken());
        node.setObjType("docx");
        node.setTitle(text(doc, "title"));
        node.setHasChild(false);
        return node;
    }

    /**
     * 分页查询 Wiki 子节点列表
     */
    public FeishuNodePageBO listWikiChildNodes(String spaceId, String parentNodeToken,
                                               String pageToken, int pageSize, String accessToken) {
        StringBuilder query = new StringBuilder("?page_size=").append(Math.max(1, Math.min(pageSize, 50)));
        if (parentNodeToken != null && !parentNodeToken.isBlank()) {
            query.append("&parent_node_token=").append(encode(parentNodeToken));
        }
        if (pageToken != null && !pageToken.isBlank()) {
            query.append("&page_token=").append(encode(pageToken));
        }
        JsonNode data = getJson("/open-apis/wiki/v2/spaces/" + encode(spaceId) + "/nodes" + query, accessToken);
        FeishuNodePageBO page = new FeishuNodePageBO();
        page.setHasMore(data.path("has_more").asBoolean(false));
        page.setPageToken(text(data, "page_token"));
        List<FeishuNodeBO> items = new ArrayList<>();
        JsonNode rawItems = data.path("items");
        if (rawItems.isArray()) {
            for (JsonNode item : rawItems) {
                items.add(parseNode(item));
            }
        }
        page.setItems(items);
        return page;
    }

    /**
     * 分页查询 Docx 文档块列表
     */
    public FeishuBlockPageBO listDocxBlocks(String documentId, String pageToken, int pageSize, String accessToken) {
        StringBuilder query = new StringBuilder("?page_size=").append(Math.max(1, Math.min(pageSize, 500)));
        if (pageToken != null && !pageToken.isBlank()) {
            query.append("&page_token=").append(encode(pageToken));
        }
        JsonNode data = getJson("/open-apis/docx/v1/documents/" + encode(documentId) + "/blocks" + query, accessToken);
        FeishuBlockPageBO page = new FeishuBlockPageBO();
        page.setHasMore(data.path("has_more").asBoolean(false));
        page.setPageToken(text(data, "page_token"));
        List<JsonNode> blocks = new ArrayList<>();
        JsonNode rawItems = data.path("items");
        if (rawItems.isArray()) {
            for (JsonNode block : rawItems) {
                blocks.add(block);
            }
        }
        page.setBlocks(blocks);
        return page;
    }

    /**
     * 换取并缓存企业应用 tenant_access_token
     */
    protected synchronized String getOrRefreshTenantToken() {
        Instant now = Instant.now();
        if (!cachedTenantToken.isBlank() && now.isBefore(cachedTokenExpireAt)) {
            return cachedTenantToken;
        }
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("app_id", feishuProperties.getAppId().trim());
        payload.put("app_secret", feishuProperties.getAppSecret().trim());
        try {
            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl()
                            + "/open-apis/auth/v3/tenant_access_token/internal"))
                    .timeout(Duration.ofSeconds(feishuProperties.getReadTimeoutSeconds()))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();
            JsonNode response = executeAndParse(request);
            String token = text(response, "tenant_access_token");
            long expireSeconds = response.path("expire").asLong(7200L);
            if (token.isBlank()) {
                throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书换取应用令牌失败：返回令牌为空");
            }
            cachedTenantToken = token;
            long ttl = Math.max(60L, expireSeconds - TOKEN_REFRESH_BUFFER_SECONDS);
            cachedTokenExpireAt = now.plusSeconds(ttl);
            log.info("已刷新飞书 tenant_access_token，有效缓冲秒数={}", ttl);
            return cachedTenantToken;
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书换取应用令牌失败");
        }
    }

    /**
     * 执行 HTTP 请求，保留受保护入口便于单测隔离网络
     */
    protected HttpResponse<String> sendHttp(HttpRequest request) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(feishuProperties.getConnectTimeoutSeconds()))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private JsonNode getJson(String pathWithQuery, String accessToken) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + pathWithQuery))
                .timeout(Duration.ofSeconds(feishuProperties.getReadTimeoutSeconds()))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json; charset=utf-8")
                .GET()
                .build();
        JsonNode body = executeAndParse(request);
        return body.path("data");
    }

    private JsonNode executeAndParse(HttpRequest request) {
        try {
            HttpResponse<String> response = sendHttp(request);
            JsonNode body = objectMapper.readTree(response.body());
            int status = response.statusCode();
            int code = body.path("code").asInt(-1);
            if (status == 429 || code == 99991400) {
                throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口触发限流，请稍后重试");
            }
            if (status == 401 || status == 403) {
                throw new BusinessException(ApiCode.FORBIDDEN,
                        "飞书页面无访问权限：" + body.path("msg").asText("请检查应用权限与空间成员授权"));
            }
            if (status != 200 || code != 0) {
                String msg = body.path("msg").asText("飞书接口返回异常");
                throw new BusinessException(ApiCode.FORBIDDEN, "飞书接口调用失败：" + msg);
            }
            return body;
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口请求异常：" + exception.getMessage());
        }
    }

    private FeishuNodeBO parseNode(JsonNode node) {
        FeishuNodeBO result = new FeishuNodeBO();
        result.setSpaceId(text(node, "space_id"));
        result.setNodeToken(text(node, "node_token"));
        result.setObjToken(text(node, "obj_token"));
        result.setObjType(text(node, "obj_type"));
        result.setParentNodeToken(text(node, "parent_node_token"));
        result.setTitle(text(node, "title"));
        result.setHasChild(node.path("has_child").asBoolean(false));
        return result;
    }

    private boolean hasAppCredentials() {
        return feishuProperties.getAppId() != null && !feishuProperties.getAppId().isBlank()
                && feishuProperties.getAppSecret() != null && !feishuProperties.getAppSecret().isBlank();
    }

    private String baseUrl() {
        String raw = feishuProperties.getBaseUrl();
        if (raw == null || raw.isBlank()) {
            return "https://open.feishu.cn";
        }
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value.trim(), StandardCharsets.UTF_8);
    }

    private String text(JsonNode node, String field) {
        return node.path(field).asText("");
    }
}
