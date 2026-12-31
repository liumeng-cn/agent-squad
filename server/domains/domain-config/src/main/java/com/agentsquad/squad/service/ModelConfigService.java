package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.converter.ModelConfigConverter;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.ModelProbeDTO;
import com.agentsquad.squad.model.dto.ModelSaveDTO;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ModelProvider;
import com.agentsquad.squad.enums.ModelPurpose;
import com.agentsquad.squad.mapper.ModelConfigMapper;
import com.agentsquad.squad.model.po.ModelConfigPO;
import com.agentsquad.squad.utils.ConfigCodeGenerator;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.TenantCapabilityGuard;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.model.vo.ModelConfigVO;
import com.agentsquad.squad.model.vo.ModelOptionVO;
import com.agentsquad.squad.model.vo.ModelProbeVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 一级模型配置管理
 * <p>
 * 维护 OpenAI 兼容模型的目录、启停、逻辑删除、默认模型切换与连通性探测；
 * 仅启用且就绪的模型可被 Agent 关联，密钥只进不出，接口一律回显脱敏摘要。
 */
@Slf4j
@Service
public class ModelConfigService implements EmbeddingModelResolver, TenantChatModelResolver {
    private static final String CONFLICT = "模型已被其他操作修改，请刷新后重试";

    private static final int MAX_CODE_RETRIES = 5;

    private static final int PROBE_MAX_TIMEOUT_SECONDS = 15;

    private static final int PROBE_REPLY_PREVIEW_LIMIT = 200;

    private static final ObjectMapper JSON = new ObjectMapper();

    @Resource
    private ModelConfigMapper models;

    @Resource
    private TenantCapabilityGuard tenantCapabilityGuard;

    @Resource
    private ApplicationEventPublisher eventPublisher;

    /**
     * 查询模型列表
     * <p>
     * 平台超管可指定企业或传空查全部企业，普通用户强制限定本租户。
     */
    public List<ModelConfigVO> list(Long tenantId) {
        Long queryTenantId = TenantContextUtils.resolveQueryTenantId(tenantId);
        List<ModelConfigPO> active = models.selectActiveList(queryTenantId);
        Map<Long, Integer> usages = usageCounts(active.stream().map(ModelConfigPO::getModelId).toList(), queryTenantId);
        return active.stream()
                .map(model -> ModelConfigConverter.toVO(model, usages.getOrDefault(model.getModelId(), 0)))
                .toList();
    }

    /**
     * 查询模型详情
     */
    public ModelConfigVO detail(long modelId) {
        ModelConfigPO model = requireModel(modelId);
        ModelConfigVO view = ModelConfigConverter.toVO(model, models.countActiveAgentUsages(modelId, model.getTenantId()));
        if (!TenantContextUtils.canWrite(model.getTenantId())) {
            view.setApiKeyMasked("");
            view.setHasApiKey(false);
        }
        return view;
    }

    /**
     * 新增模型
     * <p>
     * 系统自动生成带日期的递增编码；连接地址为空时预填供应商默认地址，就绪状态由服务端判定。
     */
    @Transactional
    public ModelConfigVO create(ModelSaveDTO request) {
        long actorId = ConfigRules.actor();
        ModelConfigPO model = new ModelConfigPO();
        model.setModelId(IdWorker.getId());
        model.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        applyForm(model, request, "");
        model.setStatus(ConfigStatus.ENABLED);
        model.setIsDefault(Boolean.FALSE);
        model.setRevision(0L);
        model.setCreatorId(actorId);
        model.setCreatorName("");
        model.setLastUpdaterId(actorId);
        model.setLastUpdaterName("");
        insertWithGeneratedCode(model);

        log.info("模型已创建，modelId={}，code={}，readiness={}",
                model.getModelId(), model.getModelCode(), model.getReadiness());
        return detail(model.getModelId());
    }

    /**
     * 保存模型改动
     * <p>
     * 按修订号条件更新；密钥为空表示沿用已存密钥，不清空。
     */
    @Transactional
    public ModelConfigVO save(long modelId, ModelSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        ModelConfigPO existing = requireModel(modelId);
        TenantContextUtils.assertWritable(existing.getTenantId());

        ModelConfigPO update = new ModelConfigPO();
        update.setModelId(modelId);
        update.setTenantId(existing.getTenantId());
        applyForm(update, request, existing.getApiKey());
        if (Boolean.TRUE.equals(existing.getIsDefault()) && update.getReadiness() != ConfigReadiness.READY) {
            throw new BusinessException(ApiCode.CONFLICT, "企业默认模型必须保持完整就绪状态，请先切换默认模型后再调整");
        }
        tenantCapabilityGuard.assertModelImageCapabilityKept(existing, update.getSupportsImageInput(), false);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(models.updateByRevision(update), CONFLICT);
        publishModelChanged(existing.getTenantId(), modelId, "save");

        log.info("模型配置已保存，modelId={}，readiness={}", modelId, update.getReadiness());
        return detail(modelId);
    }

    /**
     * 启用模型
     */
    @Transactional
    public ModelConfigVO enable(long modelId, ConfigRevisionDTO request) {
        return changeStatus(modelId, ConfigStatus.ENABLED, request.getRevision());
    }

    /**
     * 停用模型
     */
    @Transactional
    public ModelConfigVO disable(long modelId, ConfigRevisionDTO request) {
        return changeStatus(modelId, ConfigStatus.DISABLED, request.getRevision());
    }

    /**
     * 逻辑删除模型
     * <p>
     * 默认模型或仍被未删除 Agent 最新版本引用的模型不可删除。
     */
    @Transactional
    public void delete(long modelId, ConfigRevisionDTO request) {
        ModelConfigPO existing = requireModel(modelId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        tenantCapabilityGuard.assertModelImageCapabilityKept(existing, null, true);
        requireNotDefault(existing, "删除");
        requireNoAgentUsage(existing, "删除");

        ModelConfigPO update = revisionUpdate(existing, request.getRevision());
        ConfigRules.requireChanged(models.softDeleteByRevision(update), CONFLICT);
        publishModelChanged(existing.getTenantId(), modelId, "delete");
        log.info("模型已逻辑删除，modelId={}", modelId);
    }

    /**
     * 设为默认模型
     * <p>
     * 仅启用且就绪的模型可设为默认；单事务内先清除旧默认再按修订号条件更新，冲突时整体回滚。
     */
    @Transactional
    public ModelConfigVO setDefault(long modelId, ConfigRevisionDTO request) {
        ModelConfigPO existing = requireModel(modelId);
        if (Boolean.TRUE.equals(existing.getIsDefault())) {
            return detail(modelId);
        }
        if (existing.getStatus() != ConfigStatus.ENABLED || existing.getReadiness() != ConfigReadiness.READY) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "仅启用且就绪的模型可设为默认模型");
        }
        tenantCapabilityGuard.assertDefaultModelImageCapable(existing);

        long actorId = ConfigRules.actor();
        // 默认模型按记录归属企业切换，超管操作他企业模型时不影响本企业默认
        models.clearDefaultAll(existing.getTenantId(), actorId, "");
        ModelConfigPO update = revisionUpdate(existing, request.getRevision());
        ConfigRules.requireChanged(models.setDefaultByRevision(update), CONFLICT);
        publishModelChanged(existing.getTenantId(), modelId, "setDefault");

        log.info("默认模型已切换，modelId={}", modelId);
        return detail(modelId);
    }

    /**
     * 探测模型连通性
     * <p>
     * 在事务外按当前表单参数向 OpenAI 兼容接口发送极小对话请求；失败不抛异常，返回可读中文原因。
     */
    public ModelProbeVO probe(ModelProbeDTO request) {
        String baseUrl = trimToEmpty(request.getBaseUrl());
        if (!isHttpUrl(baseUrl)) {
            return probeFailure(0L, "接口地址无效，须为 http/https 完整地址");
        }
        String apiKey = resolveProbeApiKey(request);
        int timeoutSeconds = Math.min(request.getTimeoutSeconds() == null ? 10 : request.getTimeoutSeconds(),
                PROBE_MAX_TIMEOUT_SECONDS);

        long startedAt = System.nanoTime();
        try {
            HttpResponse<String> response = sendProbeRequest(baseUrl, request.getModelIdentifier().trim(),
                    apiKey, timeoutSeconds);
            long durationMs = elapsedMs(startedAt);
            if (response.statusCode() / 100 != 2) {
                return probeFailure(durationMs, "上游返回 HTTP " + response.statusCode() + "，请检查地址、模型标识与密钥");
            }
            ModelProbeVO probe = new ModelProbeVO();
            probe.setSuccess(Boolean.TRUE);
            probe.setDurationMs(durationMs);
            probe.setMessage("连接成功");
            probe.setReplyPreview(replyPreview(response.body()));
            return probe;
        } catch (HttpTimeoutException timeout) {
            return probeFailure(elapsedMs(startedAt), "连接超时（" + timeoutSeconds + " 秒），请检查地址或稍后重试");
        } catch (ConnectException refused) {
            return probeFailure(elapsedMs(startedAt), "无法连接模型服务，请确认服务已启动且地址可达");
        } catch (IOException failed) {
            log.warn("模型探测失败，provider={}，原因={}", request.getProvider(), failed.getClass().getSimpleName());
            return probeFailure(elapsedMs(startedAt), "网络请求失败（" + failed.getClass().getSimpleName() + "），请检查网络与地址");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return probeFailure(elapsedMs(startedAt), "探测被中断，请重试");
        }
    }

    /**
     * 列出可关联的模型（启用且就绪，支持按目标企业与用途过滤）
     */
    public List<ModelOptionVO> listOptions() {
        return listOptions(null, null);
    }

    /**
     * 按目标企业与用途列出可关联的模型（含全局共享 0）
     */
    public List<ModelOptionVO> listOptions(Long requestedTenantId, ModelPurpose purpose) {
        Long ownerTenantId = TenantContextUtils.isPlatformAdmin()
                ? requestedTenantId
                : Long.valueOf(TenantContextUtils.currentTenantId());
        return models.selectReadyEnabledList(ownerTenantId).stream()
                .filter(model -> ownerTenantId == null
                        || TenantContextUtils.canBindResource(ownerTenantId, model.getTenantId()))
                .filter(model -> purpose == null || model.getModelPurpose() == purpose)
                .map(ModelConfigConverter::toOptionVO)
                .toList();
    }

    /**
     * 解析平台默认模型
     */
    public ResolvedModelSpecBO resolveDefaultModel() {
        ResolvedModelSpecBO spec = resolveDefaultModelOrNull();
        if (spec == null) {
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "平台暂无可用的默认模型，请先在模型管理中配置并设为默认");
        }
        return spec;
    }

    /**
     * 解析当前企业默认模型，未配置时返回空供运行链路回退静态配置
     */
    public ResolvedModelSpecBO resolveDefaultModelOrNull() {
        return resolveDefaultModelOrNull(TenantContextUtils.currentTenantId());
    }

    /**
     * 按企业解析默认模型，未配置时返回空
     */
    public ResolvedModelSpecBO resolveDefaultModelOrNull(long tenantId) {
        ModelConfigPO model = models.selectDefaultReadyModel(tenantId);
        return model == null ? null : ModelConfigConverter.toResolvedSpec(model);
    }

    /**
     * 按企业解析指定模型的最新启用且就绪配置，不存在或不可用时返回空
     */
    public ResolvedModelSpecBO resolveLiveModelOrNull(Long modelId, long tenantId) {
        if (modelId == null) {
            return null;
        }
        ModelConfigPO model = models.selectActiveByModelId(modelId, tenantId);
        if (model == null || model.getStatus() != ConfigStatus.ENABLED || model.getReadiness() != ConfigReadiness.READY) {
            return null;
        }
        return ModelConfigConverter.toResolvedSpec(model);
    }

    /**
     * 查询模型展示名称，模型不存在或已删除时返回空
     */
    public String modelNameOf(Long modelId) {
        if (modelId == null) {
            return null;
        }
        ModelConfigPO model = models.selectActiveByModelId(modelId, TenantContextUtils.resolveQueryTenantId(null));
        return model == null ? null : model.getModelName();
    }

    /**
     * 解析知识库绑定的向量模型
     * <p>
     * 索引任务与检索都运行在非 HTTP 请求线程，企业ID由调用方显式传入，不能依赖请求上下文推断。
     */
    public ResolvedModelSpecBO resolveEmbeddingSpec(Long modelId, long tenantId) {
        if (modelId == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "知识库未绑定向量模型");
        }
        ModelConfigPO model = models.selectActiveByModelId(modelId, tenantId);
        if (model == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "绑定的向量模型不存在或已删除");
        }
        if (model.getStatus() != ConfigStatus.ENABLED || model.getReadiness() != ConfigReadiness.READY) {
            throw new BusinessException(ApiCode.BAD_REQUEST,
                    "向量模型 " + model.getModelName() + " 已停用或未就绪");
        }
        return ModelConfigConverter.toResolvedSpec(model);
    }

    /**
     * 解析企业默认就绪的对话模型
     */
    @Override
    public ResolvedModelSpecBO resolveDefaultChatSpec(long tenantId) {
        ModelConfigPO model = models.selectDefaultReadyModel(tenantId);
        return model == null ? null : ModelConfigConverter.toResolvedSpec(model);
    }

    /**
     * 解析企业可用的视觉理解模型
     */
    @Override
    public ResolvedModelSpecBO resolveVisionSpec(long tenantId) {
        List<ModelConfigPO> ready = models.selectReadyEnabledList(tenantId);
        if (ready == null || ready.isEmpty()) {
            return null;
        }
        for (ModelConfigPO model : ready) {
            if (Boolean.TRUE.equals(model.getSupportsImageInput())) {
                return ModelConfigConverter.toResolvedSpec(model);
            }
        }
        return null;
    }

    /**
     * 解析指定模型，为空时回落默认模型
     */
    public ResolvedModelSpecBO resolveById(Long modelId) {
        if (modelId == null) {
            return resolveDefaultModel();
        }
        ModelConfigPO model = models.selectActiveByModelId(modelId, TenantContextUtils.resolveQueryTenantId(null));
        if (model == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "所选模型不存在或已删除");
        }
        if (model.getStatus() != ConfigStatus.ENABLED || model.getReadiness() != ConfigReadiness.READY) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "模型 " + model.getModelName() + " 已停用或未就绪，不可使用");
        }
        return ModelConfigConverter.toResolvedSpec(model);
    }

    private ModelConfigVO changeStatus(long modelId, ConfigStatus status, long revision) {
        ModelConfigPO existing = requireModel(modelId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (status == ConfigStatus.DISABLED) {
            tenantCapabilityGuard.assertModelImageCapabilityKept(existing, existing.getSupportsImageInput(), true);
            requireNotDefault(existing, "停用");
            requireNoAgentUsage(existing, "停用");
        }

        ModelConfigPO update = revisionUpdate(existing, revision);
        update.setStatus(status);
        ConfigRules.requireChanged(models.updateStatusByRevision(update), CONFLICT);
        publishModelChanged(existing.getTenantId(), modelId, status.name());

        log.info("模型状态已更新，modelId={}，status={}", modelId, status);
        return detail(modelId);
    }

    private void applyForm(ModelConfigPO model, ModelSaveDTO request, String existingApiKey) {
        String baseUrl = normalizeBaseUrl(request.getBaseUrl(), request.getProvider());
        String identifier = trimToEmpty(request.getModelIdentifier());
        String submittedKey = blankToNull(request.getApiKey());

        model.setModelName(request.getModelName().trim());
        model.setModelPurpose(request.getModelPurpose() == null ? ModelPurpose.CHAT : request.getModelPurpose());
        model.setDescription(trimToEmpty(request.getDescription()));
        model.setProvider(request.getProvider());
        model.setBaseUrl(baseUrl);
        model.setModelIdentifier(identifier);
        model.setApiKey(submittedKey == null ? trimToEmpty(existingApiKey) : submittedKey);
        model.setTemperature(request.getTemperature());
        model.setMaxTokens(request.getMaxTokens());
        model.setTimeoutSeconds(request.getTimeoutSeconds() == null ? 60 : request.getTimeoutSeconds());
        model.setEnableThinking(Boolean.TRUE.equals(request.getEnableThinking()));
        model.setSupportsImageInput(Boolean.TRUE.equals(request.getSupportsImageInput()));
        model.setCapabilitiesJson(request.getCapabilitiesJson() == null
                ? ModelCapabilitiesBO.defaults() : request.getCapabilitiesJson());
        model.setMultimodalParamsJson(request.getMultimodalParamsJson() == null
                ? ModelMultimodalParamsBO.defaults() : request.getMultimodalParamsJson());
        model.setReadiness(isHttpUrl(baseUrl) && !identifier.isBlank()
                ? ConfigReadiness.READY : ConfigReadiness.INCOMPLETE);
    }

    private void insertWithGeneratedCode(ModelConfigPO model) {
        String prefix = ConfigCodeGenerator.modelPrefix();
        for (int attempt = 0; attempt < MAX_CODE_RETRIES; attempt++) {
            String latestCode = models.selectMaxCodeByPrefix(prefix);
            model.setModelCode(ConfigCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                models.insert(model);
                return;
            } catch (DuplicateKeyException duplicated) {
                log.warn("自动生成模型编码发生并发碰撞，准备递增重试，code={}", model.getModelCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成模型编码失败，请重试");
    }

    private HttpResponse<String> sendProbeRequest(String baseUrl, String modelIdentifier, String apiKey,
                                                  int timeoutSeconds) throws IOException, InterruptedException {
        ObjectNode body = JSON.createObjectNode();
        body.put("model", modelIdentifier);
        body.put("max_tokens", 8);
        ArrayNode messages = body.putArray("messages");
        ObjectNode message = messages.addObject();
        message.put("role", "user");
        message.put("content", "hi");

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.replaceAll("/+$", "") + "/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (!apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeoutSeconds)).build();
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String resolveProbeApiKey(ModelProbeDTO request) {
        String submittedKey = blankToNull(request.getApiKey());
        if (submittedKey != null || request.getModelId() == null) {
            return submittedKey == null ? "" : submittedKey;
        }
        ModelConfigPO existing = models.selectActiveByModelId(request.getModelId(),
                TenantContextUtils.resolveQueryTenantId(null));
        return existing == null ? "" : trimToEmpty(existing.getApiKey());
    }

    private Map<Long, Integer> usageCounts(List<Long> modelIds, Long tenantId) {
        if (modelIds.isEmpty()) {
            return Map.of();
        }
        return models.countActiveAgentUsagesBatch(modelIds, tenantId).stream()
                .collect(Collectors.toMap(ModelUsageCountBO::getModelId, ModelUsageCountBO::getUsageCount));
    }

    private void requireNotDefault(ModelConfigPO model, String action) {
        if (Boolean.TRUE.equals(model.getIsDefault())) {
            throw new BusinessException(ApiCode.CONFLICT, "默认模型不可" + action + "，请先切换默认模型");
        }
    }

    private void requireNoAgentUsage(ModelConfigPO model, String action) {
        int usages = models.countActiveAgentUsages(model.getModelId(), model.getTenantId());
        if (usages > 0) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "该模型仍被 " + usages + " 个 Agent 引用，请先调整 Agent 配置后再" + action);
        }
        boolean activeOnly = "停用".equals(action);
        int kbUsages = models.countKnowledgeUsages(model.getModelId(), activeOnly);
        if (kbUsages > 0) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "该模型仍被 " + kbUsages + " 个知识库作为向量模型引用，请先调整知识库配置后再" + action);
        }
    }

    private ModelConfigPO revisionUpdate(ModelConfigPO existing, long revision) {
        ModelConfigPO update = new ModelConfigPO();
        update.setModelId(existing.getModelId());
        update.setTenantId(existing.getTenantId());
        update.setRevision(revision);
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        return update;
    }

    private ModelConfigPO requireModel(long modelId) {
        // 超管不锁定租户，可读取任意企业模型；普通用户仍限定本租户
        ModelConfigPO model = models.selectActiveByModelId(modelId, TenantContextUtils.resolveQueryTenantId(null));
        if (model == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "模型不存在");
        }
        TenantContextUtils.assertReadable(model.getTenantId());
        return model;
    }

    private static ModelProbeVO probeFailure(long durationMs, String message) {
        ModelProbeVO probe = new ModelProbeVO();
        probe.setSuccess(Boolean.FALSE);
        probe.setDurationMs(durationMs);
        probe.setMessage(message);
        probe.setReplyPreview("");
        return probe;
    }

    private static String replyPreview(String body) {
        try {
            JsonNode content = JSON.readTree(body).path("choices").path(0).path("message").path("content");
            String text = content.isTextual() ? content.asText() : "";
            return text.length() <= PROBE_REPLY_PREVIEW_LIMIT ? text : text.substring(0, PROBE_REPLY_PREVIEW_LIMIT);
        } catch (IOException invalid) {
            return "";
        }
    }

    private static long elapsedMs(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }

    private static String normalizeBaseUrl(String rawBaseUrl, ModelProvider provider) {
        String baseUrl = trimToEmpty(rawBaseUrl);
        return baseUrl.isBlank() ? provider.getDefaultBaseUrl() : baseUrl;
    }

    private static boolean isHttpUrl(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(value.trim());
            boolean httpScheme = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            return httpScheme && uri.getHost() != null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void publishModelChanged(Long tenantId, Long modelId, String reason) {
        if (eventPublisher != null && tenantId != null) {
            eventPublisher.publishEvent(new TenantModelChangedEvent(tenantId, modelId, reason));
        }
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}