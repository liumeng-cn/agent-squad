package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.EmbeddingResultBO;
import com.agentsquad.squad.v2.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.enums.ModelCallStatus;
import com.agentsquad.squad.v2.enums.ModelCallType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 向量模型客户端
 * <p>
 * 按知识库绑定的模型配置调用 OpenAI 兼容 /v1/embeddings，分批生成切片或查询向量，
 * 同时把真实 Token、耗时与失败明细写入模型监控；不依赖任何外部运行时框架。
 */
@Slf4j
@Service
public class EmbeddingClient {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Resource
    private EmbeddingModelResolver modelConfigService;

    @Resource
    private KnowledgeIndexProperties properties;

    @Resource
    private ModelCallRecorder recorder;

    /**
     * 批量生成向量
     *
     * @param modelId   知识库绑定的向量模型业务ID
     * @param tenantId  显式企业ID，后台索引任务不在请求线程，不能依赖上下文推断
     * @param inputs    待向量化文本，返回顺序与输入一致
     * @param scene     监控场景
     * @param sessionId 关联的会话或任务标识
     */
    public EmbeddingResultBO embed(Long modelId, long tenantId, List<String> inputs,
                                   ModelCallScene scene, String sessionId) {
        if (inputs == null || inputs.isEmpty()) {
            return EmbeddingResultBO.empty();
        }
        if (modelId == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "知识库未绑定向量模型，无法生成向量");
        }
        long started = System.currentTimeMillis();
        ResolvedModelSpecBO spec;
        try {
            spec = modelConfigService.resolveEmbeddingSpec(modelId, tenantId);
        } catch (RuntimeException failure) {
            recordFailure(modelId, tenantId, scene, sessionId, inputs.size(), started, failure.getMessage());
            throw failure;
        }
        try {
            List<float[]> vectors = new ArrayList<>(inputs.size());
            int promptTokens = 0;
            int batchSize = Math.max(1, properties.getEmbedding().getBatchSize());
            int maxChars = Math.max(1, properties.getEmbedding().getMaxInputChars());
            for (int from = 0; from < inputs.size(); from += batchSize) {
                List<String> batch = new ArrayList<>();
                for (int index = from; index < Math.min(from + batchSize, inputs.size()); index++) {
                    String text = inputs.get(index) == null ? "" : inputs.get(index);
                    batch.add(text.length() > maxChars ? text.substring(0, maxChars) : text);
                }
                BatchResult result = callBatch(spec, batch);
                vectors.addAll(result.vectors);
                promptTokens += result.promptTokens > 0
                        ? result.promptTokens
                        : batch.stream().mapToInt(String::length).sum() / 2;
            }
            if (vectors.size() != inputs.size()) {
                throw new BusinessException(ApiCode.INTERNAL_ERROR, "向量模型返回条数与输入不一致");
            }
            EmbeddingResultBO result = new EmbeddingResultBO();
            result.setVectors(vectors);
            result.setPromptTokens(promptTokens);
            result.setDurationMs(System.currentTimeMillis() - started);
            result.setModelId(spec.getModelId());
            result.setModelCode(spec.getModelCode());
            result.setModelName(spec.getModelName());
            result.setProvider(spec.getProvider() == null ? "" : spec.getProvider().getCode());
            recordSuccess(result, tenantId, scene, sessionId, inputs.size());
            return result;
        } catch (RuntimeException failure) {
            recordFailure(modelId, tenantId, scene, sessionId, inputs.size(), started, failure.getMessage());
            throw failure;
        }
    }

    /**
     * 调用一批 /v1/embeddings
     */
    private BatchResult callBatch(ResolvedModelSpecBO spec, List<String> batch) {
        ObjectNode body = JSON.createObjectNode();
        body.put("model", spec.getModelIdentifier());
        ArrayNode input = body.putArray("input");
        batch.forEach(input::add);
        int timeout = Math.max(5, properties.getEmbedding().getTimeoutSeconds());
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(spec.getBaseUrl().replaceAll("/+$", "") + "/embeddings"))
                .timeout(Duration.ofSeconds(timeout))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (spec.getApiKey() != null && !spec.getApiKey().isBlank()) {
            builder.header("Authorization", "Bearer " + spec.getApiKey());
        }
        HttpResponse<String> response;
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeout)).build();
            response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException | InterruptedException failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "向量模型请求失败：" + failure.getMessage());
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR,
                    "向量模型返回 HTTP " + response.statusCode() + "：" + abbreviate(response.body()));
        }
        try {
            JsonNode root = JSON.readTree(response.body());
            List<JsonNode> items = new ArrayList<>();
            root.path("data").forEach(items::add);
            items.sort(Comparator.comparingInt(node -> node.path("index").asInt()));
            List<float[]> vectors = new ArrayList<>(items.size());
            int expected = properties.getEmbedding().getDimension();
            for (JsonNode item : items) {
                JsonNode array = item.path("embedding");
                float[] vector = new float[array.size()];
                for (int index = 0; index < array.size(); index++) {
                    vector[index] = (float) array.get(index).asDouble();
                }
                if (vector.length != expected) {
                    throw new BusinessException(ApiCode.INTERNAL_ERROR,
                            "向量维度不匹配：模型返回 " + vector.length + "，配置要求 " + expected);
                }
                vectors.add(vector);
            }
            BatchResult result = new BatchResult();
            result.vectors = vectors;
            result.promptTokens = root.path("usage").path("prompt_tokens").asInt(0);
            return result;
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "向量模型响应解析失败：" + failure.getMessage());
        }
    }

    /**
     * 成功明细
     */
    private void recordSuccess(EmbeddingResultBO result, long tenantId, ModelCallScene scene,
                               String sessionId, int itemCount) {
        ModelCallRecordBO record = baseRecord(result.getModelId(), tenantId, result.getModelCode(), result.getModelName(),
                result.getProvider(), scene, sessionId, itemCount);
        record.setStatus(ModelCallStatus.SUCCESS);
        record.setInputToken(result.getPromptTokens());
        record.setTotalToken(result.getPromptTokens());
        record.setDurationMs(result.getDurationMs());
        recorder.record(record);
    }

    /**
     * 失败明细
     */
    private void recordFailure(Long modelId, long tenantId, ModelCallScene scene, String sessionId, int itemCount,
                               long started, String error) {
        ModelCallRecordBO record = baseRecord(modelId, tenantId, "", "", "", scene, sessionId, itemCount);
        record.setStatus(ModelCallStatus.ERROR);
        record.setDurationMs(System.currentTimeMillis() - started);
        record.setErrorMessage(abbreviate(error));
        recorder.record(record);
    }

    /**
     * 组装监控记录公共字段
     */
    private ModelCallRecordBO baseRecord(Long modelId, long tenantId, String modelCode, String modelName,
                                        String provider, ModelCallScene scene, String sessionId, int itemCount) {
        ModelCallRecordBO record = new ModelCallRecordBO();
        record.setTenantId(tenantId);
        record.setModelId(modelId);
        record.setModelCode(modelCode);
        record.setModelName(modelName);
        record.setProvider(provider);
        record.setCallType(ModelCallType.EMBEDDING);
        record.setScene(scene);
        record.setItemCount(itemCount);
        record.setSessionId(sessionId == null ? "" : sessionId);
        return record;
    }

    /**
     * 把向量转成 pgvector 可识别的字面量
     */
    public static String vectorLiteral(float[] vector) {
        StringBuilder literal = new StringBuilder(vector.length * 12 + 2).append('[');
        for (int index = 0; index < vector.length; index++) {
            if (index > 0) {
                literal.append(',');
            }
            literal.append(String.format(Locale.ROOT, "%.8f", vector[index]));
        }
        return literal.append(']').toString();
    }

    /**
     * 截断错误信息
     */
    private static String abbreviate(String message) {
        if (message == null) {
            return "";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    /**
     * 单批调用结果
     */
    private static class BatchResult {
        private List<float[]> vectors = new ArrayList<>();
        private int promptTokens;
    }
}
