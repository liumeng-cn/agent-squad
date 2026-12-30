package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.config.properties.FeishuProperties;
import com.agentsquad.squad.enums.KnowledgeSourceAuthMode;
import com.agentsquad.squad.model.bo.CachedFeishuTokenBO;
import com.agentsquad.squad.model.bo.FeishuBlockPageBO;
import com.agentsquad.squad.model.bo.FeishuConfigBO;
import com.agentsquad.squad.model.bo.FeishuNodeBO;
import com.agentsquad.squad.model.bo.FeishuNodePageBO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞书 Open API HTTP 客户端
 * <p>
 * 按企业维度读取飞书应用凭据并隔离缓存 tenant_access_token，封装 Wiki 节点、子节点分页与 Docx 块读取。
 */
@Slf4j
@Service
public class FeishuApiClient {
    private static final long TOKEN_REFRESH_BUFFER_SECONDS = 120L;
    private static final int MAX_HTTP_ATTEMPTS = 3;
    private static final long[] RETRY_BACKOFF_MS = {500L, 1500L};

    @Resource
    private FeishuProperties feishuProperties;

    @Resource
    private TenantFeishuConfigResolver tenantFeishuConfigResolver;

    @Resource
    private ObjectMapper objectMapper;

    private final Map<String, CachedFeishuTokenBO> tenantTokenCache = new ConcurrentHashMap<>();

    private volatile HttpClient sharedHttpClient;

    /**
     * 按企业解析本次请求使用的飞书访问令牌
     */
    public String resolveAccessToken(long tenantId, KnowledgeSourceAuthMode authMode, String userAccessToken) {
        if (authMode == KnowledgeSourceAuthMode.USER) {
            if (userAccessToken == null || userAccessToken.isBlank()) {
                throw new BusinessException(ApiCode.UNAUTHORIZED, "用户授权模式需要提供有效的 user_access_token");
            }
            return userAccessToken.trim();
        }
        FeishuConfigBO tenantConfig = tenantFeishuConfigResolver.resolveFeishuConfig(tenantId);
        if (tenantConfig != null && Boolean.TRUE.equals(tenantConfig.getEnabled())
                && isNotBlank(tenantConfig.getAppId()) && isNotBlank(tenantConfig.getAppSecret())) {
            String baseUrl = normalizeBaseUrl(tenantConfig.getBaseUrl());
            return getOrRefreshTenantToken(tenantId, baseUrl,
                    tenantConfig.getAppId().trim(), tenantConfig.getAppSecret().trim());
        }
        if (isNotBlank(feishuProperties.getAppId()) && isNotBlank(feishuProperties.getAppSecret())) {
            return getOrRefreshTenantToken(tenantId, normalizeBaseUrl(feishuProperties.getBaseUrl()),
                    feishuProperties.getAppId().trim(), feishuProperties.getAppSecret().trim());
        }
        if (isNotBlank(feishuProperties.getTenantAccessToken())) {
            return feishuProperties.getTenantAccessToken().trim();
        }
        throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE,
                "当前企业尚未配置飞书应用凭据，请前往「企业能力配置」开启飞书集成并填写 App ID 与 App Secret");
    }

    /**
     * 查询单个 Wiki 节点信息
     */
    public FeishuNodeBO getWikiNode(long tenantId, String token, String objType, String accessToken) {
        String query = "?token=" + encode(token) + "&obj_type=" + encode(objType);
        JsonNode data = getJson(resolveBaseUrl(tenantId), "/open-apis/wiki/v2/spaces/get_node" + query, accessToken);
        return parseNode(data.path("node"));
    }

    /**
     * 查询单个新版云文档元信息
     */
    public FeishuNodeBO getDocxDocument(long tenantId, String documentId, String accessToken) {
        JsonNode data = getJson(resolveBaseUrl(tenantId),
                "/open-apis/docx/v1/documents/" + encode(documentId), accessToken);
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
    public FeishuNodePageBO listWikiChildNodes(long tenantId, String spaceId, String parentNodeToken,
                                               String pageToken, int pageSize, String accessToken) {
        StringBuilder query = new StringBuilder("?page_size=").append(Math.max(1, Math.min(pageSize, 50)));
        if (isNotBlank(parentNodeToken)) {
            query.append("&parent_node_token=").append(encode(parentNodeToken));
        }
        if (isNotBlank(pageToken)) {
            query.append("&page_token=").append(encode(pageToken));
        }
        JsonNode data = getJson(resolveBaseUrl(tenantId),
                "/open-apis/wiki/v2/spaces/" + encode(spaceId) + "/nodes" + query, accessToken);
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
    public FeishuBlockPageBO listDocxBlocks(long tenantId, String documentId, String pageToken,
                                            int pageSize, String accessToken) {
        StringBuilder query = new StringBuilder("?page_size=").append(Math.max(1, Math.min(pageSize, 500)));
        if (isNotBlank(pageToken)) {
            query.append("&page_token=").append(encode(pageToken));
        }
        JsonNode data = getJson(resolveBaseUrl(tenantId),
                "/open-apis/docx/v1/documents/" + encode(documentId) + "/blocks" + query, accessToken);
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
     * 读取飞书画板节点列表，无权限或画板不可读时降级返回空列表
     */
    public List<JsonNode> listWhiteboardNodes(long tenantId, String whiteboardId, String accessToken) {
        if (!isNotBlank(whiteboardId)) {
            return List.of();
        }
        try {
            JsonNode data = getJson(resolveBaseUrl(tenantId),
                    "/open-apis/board/v1/whiteboards/" + encode(whiteboardId) + "/nodes", accessToken);
            List<JsonNode> nodes = new ArrayList<>();
            JsonNode raw = data.path("nodes");
            if (raw.isArray()) {
                for (JsonNode node : raw) {
                    nodes.add(node);
                }
            }
            return nodes;
        } catch (RuntimeException exception) {
            log.warn("读取飞书画板节点降级跳过，tenantId={}，whiteboardId={}，msg={}",
                    tenantId, whiteboardId, exception.getMessage());
            return List.of();
        }
    }

    /**
     * 下载飞书图片或附件二进制，无权限或失败时降级返回 null
     */
    public byte[] downloadMediaBytes(long tenantId, String fileToken, String accessToken) {
        if (!isNotBlank(fileToken)) {
            return null;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(resolveBaseUrl(tenantId)
                            + "/open-apis/drive/v1/medias/" + encode(fileToken) + "/download"))
                    .timeout(Duration.ofSeconds(feishuProperties.getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + accessToken)
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body() == null || response.body().length == 0) {
                String detail = response.body() == null ? "" : new String(response.body(), StandardCharsets.UTF_8);
                if (detail.length() > 260) {
                    detail = detail.substring(0, 260);
                }
                log.warn("下载飞书素材降级跳过，tenantId={}，fileToken={}，status={}，detail={}",
                        tenantId, fileToken, response.statusCode(), detail);
                return null;
            }
            return response.body();
        } catch (Exception exception) {
            log.warn("下载飞书素材异常降级跳过，tenantId={}，fileToken={}，msg={}",
                    tenantId, fileToken, exception.getMessage());
            return null;
        }
    }

    /**
     * 按企业隔离换取并缓存 tenant_access_token
     */
    protected String getOrRefreshTenantToken(long tenantId, String baseUrl, String appId, String appSecret) {
        String cacheKey = tenantId + "|" + baseUrl + "|" + appId;
        Instant now = Instant.now();
        CachedFeishuTokenBO cached = tenantTokenCache.get(cacheKey);
        if (cached != null && isNotBlank(cached.getToken()) && now.isBefore(cached.getExpireAt())) {
            return cached.getToken();
        }
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("app_id", appId);
        payload.put("app_secret", appSecret);
        try {
            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl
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
            long ttl = Math.max(60L, expireSeconds - TOKEN_REFRESH_BUFFER_SECONDS);
            tenantTokenCache.put(cacheKey, new CachedFeishuTokenBO(token, now.plusSeconds(ttl)));
            log.info("已刷新租户飞书应用令牌，tenantId={}，ttlSeconds={}", tenantId, ttl);
            return token;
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
        return httpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpClient httpClient() {
        HttpClient current = sharedHttpClient;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (sharedHttpClient == null) {
                sharedHttpClient = HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(feishuProperties.getConnectTimeoutSeconds()))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
            }
            return sharedHttpClient;
        }
    }

    private String resolveBaseUrl(long tenantId) {
        FeishuConfigBO tenantConfig = tenantFeishuConfigResolver.resolveFeishuConfig(tenantId);
        if (tenantConfig != null && isNotBlank(tenantConfig.getBaseUrl())) {
            return normalizeBaseUrl(tenantConfig.getBaseUrl());
        }
        return normalizeBaseUrl(feishuProperties.getBaseUrl());
    }

    private JsonNode getJson(String baseUrl, String pathWithQuery, String accessToken) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + pathWithQuery))
                .timeout(Duration.ofSeconds(feishuProperties.getReadTimeoutSeconds()))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json; charset=utf-8")
                .GET()
                .build();
        JsonNode body = executeAndParse(request);
        return body.path("data");
    }

    private JsonNode executeAndParse(HttpRequest request) {
        for (int attempt = 1; attempt <= MAX_HTTP_ATTEMPTS; attempt++) {
            try {
                HttpResponse<String> response = sendHttp(request);
                JsonNode body = objectMapper.readTree(response.body());
                int status = response.statusCode();
                int code = body.path("code").asInt(-1);
                if (status == 429 || code == 99991400) {
                    if (attempt < MAX_HTTP_ATTEMPTS) {
                        log.warn("飞书接口触发限流，准备重试，attempt={}，uri={}", attempt, request.uri().getPath());
                        sleepBeforeRetry(attempt);
                        continue;
                    }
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
            } catch (IOException exception) {
                if (attempt < MAX_HTTP_ATTEMPTS) {
                    log.warn("飞书接口连接瞬断，准备重试，attempt={}，uri={}，error={}",
                            attempt, request.uri().getPath(), describeError(exception));
                    sleepBeforeRetry(attempt);
                    continue;
                }
                throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口请求异常：" + describeError(exception));
            } catch (Exception exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口请求异常：" + describeError(exception));
            }
        }
        throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口请求异常：重试次数耗尽");
    }

    private void sleepBeforeRetry(int attempt) {
        long backoffMs = RETRY_BACKOFF_MS[Math.min(attempt - 1, RETRY_BACKOFF_MS.length - 1)];
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "飞书接口请求被中断");
        }
    }

    private String describeError(Exception exception) {
        String message = exception.getMessage();
        return (message == null || message.isBlank()) ? exception.getClass().getSimpleName() : message;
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

    private String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return FeishuConfigBO.DEFAULT_BASE_URL;
        }
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value.trim(), StandardCharsets.UTF_8);
    }

    private String text(JsonNode node, String field) {
        return node.path(field).asText("");
    }
}
