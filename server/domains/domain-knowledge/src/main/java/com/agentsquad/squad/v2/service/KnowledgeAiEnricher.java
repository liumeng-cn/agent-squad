package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.KnowledgeAiEnrichResultBO;
import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;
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

/**
 * 知识库 AI 加工服务
 * <p>
 * 在文档入库前按需调用企业默认对话模型生成文档摘要并提炼核心规则与问答要点，模型不可用时自动降级保留原文。
 */
@Slf4j
@Service
public class KnowledgeAiEnricher {
    private static final int MAX_INPUT_CHARS = 12000;

    @Resource
    private TenantChatModelResolver tenantChatModelResolver;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 执行文档摘要生成与知识提炼
     */
    public KnowledgeAiEnrichResultBO enrich(long tenantId, String title, String content) {
        KnowledgeAiEnrichResultBO fallback = new KnowledgeAiEnrichResultBO();
        fallback.setContent(content == null ? "" : content);
        fallback.setSummary("");
        fallback.setEnriched(false);
        if (content == null || content.isBlank()) {
            return fallback;
        }
        ResolvedModelSpecBO spec = tenantChatModelResolver.resolveDefaultChatSpec(tenantId);
        if (spec == null) {
            return fallback;
        }
        try {
            String clipped = content.length() > MAX_INPUT_CHARS ? content.substring(0, MAX_INPUT_CHARS) : content;
            String prompt = "你是企业知识库加工助手。请阅读以下文档，输出 JSON（仅返回合法 JSON，不要 Markdown 代码块）：\n"
                    + "{\"summary\": \"不超过150字的文档核心概览\", \"keyPoints\": [\"核心规则或常见问答要点1\", \"要点2\"]}\n\n"
                    + "文档标题：" + (title == null ? "" : title) + "\n\n文档正文：\n" + clipped;
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("model", spec.getModelIdentifier());
            payload.put("temperature", 0.2);
            ArrayNode messages = payload.putArray("messages");
            messages.addObject().put("role", "user").put("content", prompt);

            String endpoint = normalizeBaseUrl(spec.getBaseUrl()) + "/chat/completions";
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(Math.max(20, spec.getTimeoutSeconds())))
                    .header("Authorization", "Bearer " + spec.getApiKey())
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload),
                            StandardCharsets.UTF_8))
                    .build();
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                return fallback;
            }
            JsonNode body = objectMapper.readTree(response.body());
            String rawReply = body.path("choices").path(0).path("message").path("content").asText("").trim();
            return parseReply(rawReply, content, fallback);
        } catch (Exception exception) {
            log.warn("AI 知识加工降级保留原文，tenantId={}，title={}，msg={}", tenantId, title, exception.getMessage());
            return fallback;
        }
    }

    private KnowledgeAiEnrichResultBO parseReply(String rawReply, String originalContent,
                                                 KnowledgeAiEnrichResultBO fallback) {
        try {
            String jsonText = stripCodeFence(rawReply);
            JsonNode node = objectMapper.readTree(jsonText);
            String summary = node.path("summary").asText("").trim();
            StringBuilder enriched = new StringBuilder();
            if (!summary.isBlank()) {
                enriched.append("## 文档摘要\n").append(summary).append("\n\n");
            }
            JsonNode points = node.path("keyPoints");
            if (points.isArray() && !points.isEmpty()) {
                enriched.append("## 核心要点\n");
                for (JsonNode point : points) {
                    String text = point.asText("").trim();
                    if (!text.isBlank()) {
                        enriched.append("- ").append(text).append("\n");
                    }
                }
                enriched.append("\n");
            }
            enriched.append(originalContent);
            KnowledgeAiEnrichResultBO result = new KnowledgeAiEnrichResultBO();
            result.setSummary(summary);
            result.setContent(enriched.toString().trim());
            result.setEnriched(!summary.isBlank());
            return result;
        } catch (Exception exception) {
            return fallback;
        }
    }

    private String stripCodeFence(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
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
