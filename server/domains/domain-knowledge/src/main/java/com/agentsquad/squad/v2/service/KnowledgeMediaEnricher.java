package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.v2.utils.FeishuWhiteboardParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 知识库多模态内容解析服务
 * <p>
 * 负责将飞书文档正文中的画板与图片占位符解析为结构化文本描述；缺少权限或视觉模型时优雅降级保留占位符。
 */
@Slf4j
@Service
public class KnowledgeMediaEnricher {
    private static final Pattern BOARD_PLACEHOLDER = Pattern.compile("\\[(?:画板|流程图):\\s*([^\\]]+)]");
    private static final Pattern IMAGE_PLACEHOLDER = Pattern.compile("\\[图片:\\s*([^\\]]+)]");
    private static final int MAX_IMAGES_PER_DOC = 6;
    private static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;

    @Resource
    private FeishuApiClient feishuApiClient;

    @Resource
    private TenantChatModelResolver tenantChatModelResolver;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 解析并替换文档中的画板与图片占位符
     */
    public String enrichFeishuMedia(long tenantId, String content, String accessToken) {
        if (content == null || content.isBlank()) {
            return "";
        }
        String withBoards = resolveBoards(tenantId, content, accessToken);
        return resolveImages(tenantId, withBoards, accessToken);
    }

    private String resolveBoards(long tenantId, String content, String accessToken) {
        Matcher matcher = BOARD_PLACEHOLDER.matcher(content);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String token = matcher.group(1).trim();
            List<JsonNode> nodes = feishuApiClient.listWhiteboardNodes(tenantId, token, accessToken);
            String parsed = FeishuWhiteboardParser.parseToMarkdown(nodes);
            String replacement = parsed.isBlank() ? matcher.group(0) : parsed;
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private String resolveImages(long tenantId, String content, String accessToken) {
        Matcher matcher = IMAGE_PLACEHOLDER.matcher(content);
        if (!matcher.find()) {
            return content;
        }
        ResolvedModelSpecBO visionSpec = tenantChatModelResolver.resolveVisionSpec(tenantId);
        if (visionSpec == null) {
            return content;
        }
        matcher.reset();
        StringBuffer buffer = new StringBuffer();
        int processed = 0;
        while (matcher.find()) {
            String token = matcher.group(1).trim();
            String replacement = matcher.group(0);
            if (processed < MAX_IMAGES_PER_DOC) {
                byte[] bytes = feishuApiClient.downloadMediaBytes(tenantId, token, accessToken);
                if (bytes != null && bytes.length <= MAX_IMAGE_BYTES) {
                    String desc = describeImage(visionSpec, bytes);
                    if (!desc.isBlank()) {
                        replacement = "> [图片解析] " + desc.replace("\n", " ");
                        processed++;
                    }
                }
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private String describeImage(ResolvedModelSpecBO spec, byte[] bytes) {
        try {
            String base64 = Base64.getEncoder().encodeToString(bytes);
            String dataUrl = "data:image/png;base64," + base64;
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("model", spec.getModelIdentifier());
            ArrayNode messages = payload.putArray("messages");
            ObjectNode userMsg = messages.addObject();
            userMsg.put("role", "user");
            ArrayNode content = userMsg.putArray("content");
            content.addObject().put("type", "text")
                    .put("text", "请用简洁中文提取这张图片中的核心文字、流程步骤或架构要点，适合作为企业知识库检索内容，不超过200字。");
            ObjectNode imagePart = content.addObject();
            imagePart.put("type", "image_url");
            imagePart.putObject("image_url").put("url", dataUrl);

            String endpoint = normalizeBaseUrl(spec.getBaseUrl()) + "/chat/completions";
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(Math.max(15, spec.getTimeoutSeconds())))
                    .header("Authorization", "Bearer " + spec.getApiKey())
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload),
                            StandardCharsets.UTF_8))
                    .build();
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                return "";
            }
            JsonNode body = objectMapper.readTree(response.body());
            return body.path("choices").path(0).path("message").path("content").asText("").trim();
        } catch (Exception exception) {
            log.warn("视觉模型解析图片降级跳过，msg={}", exception.getMessage());
            return "";
        }
    }

    private String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "https://api.openai.com/v1";
        }
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.endsWith("/v1") ? trimmed : trimmed + "/v1";
    }
}
