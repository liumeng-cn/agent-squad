package com.agentsquad.squad.converter;

import com.agentsquad.squad.model.bo.ModelCapabilitiesBO;
import com.agentsquad.squad.model.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.model.po.ModelConfigPO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.model.vo.ModelConfigVO;
import com.agentsquad.squad.model.vo.ModelOptionVO;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 模型配置转换
 * <p>
 * 把模型持久化模型投影为管理视图、候选项与运行时连接参数；密钥仅以脱敏摘要进入视图，绝不暴露明文。
 * 发布快照转换为服务内部定格数据，不属于对外视图。
 */
public final class ModelConfigConverter {
    private static final ObjectMapper JSON = new ObjectMapper();

    private ModelConfigConverter() {
    }

    /**
     * 投影为管理视图
     */
    public static ModelConfigVO toVO(ModelConfigPO model, int usageCount) {
        ModelConfigVO view = new ModelConfigVO();
        view.setModelId(ConfigRules.text(model.getModelId()));
        view.setTenantId(ConfigRules.text(model.getTenantId()));
        view.setModelCode(model.getModelCode());
        view.setModelName(model.getModelName());
        view.setModelPurpose(model.getModelPurpose());
        view.setDescription(model.getDescription());
        view.setProvider(model.getProvider());
        view.setProviderDesc(model.getProvider().getDesc());
        view.setBaseUrl(model.getBaseUrl());
        view.setModelIdentifier(model.getModelIdentifier());
        view.setApiKeyMasked(maskApiKey(model.getApiKey()));
        view.setHasApiKey(model.getApiKey() != null && !model.getApiKey().isBlank());
        view.setTemperature(model.getTemperature());
        view.setMaxTokens(model.getMaxTokens());
        view.setTimeoutSeconds(model.getTimeoutSeconds());
        view.setEnableThinking(model.getEnableThinking());
        view.setSupportsImageInput(model.getSupportsImageInput());
        view.setCapabilitiesJson(model.getCapabilitiesJson());
        view.setMultimodalParamsJson(model.getMultimodalParamsJson());
        view.setIsDefault(model.getIsDefault());
        view.setStatus(model.getStatus());
        view.setReadiness(model.getReadiness());
        view.setRevision(model.getRevision());
        view.setCreateTime(model.getCreateTime());
        view.setLastUpdateTime(model.getLastUpdateTime());
        view.setUsageCount(usageCount);
        return view;
    }

    /**
     * 投影为候选项
     */
    public static ModelOptionVO toOptionVO(ModelConfigPO model) {
        ModelOptionVO option = new ModelOptionVO();
        option.setModelId(ConfigRules.text(model.getModelId()));
        option.setTenantId(ConfigRules.text(model.getTenantId()));
        option.setModelCode(model.getModelCode());
        option.setModelName(model.getModelName());
        option.setModelPurpose(model.getModelPurpose());
        option.setProvider(model.getProvider());
        option.setProviderDesc(model.getProvider().getDesc());
        option.setModelIdentifier(model.getModelIdentifier());
        option.setSupportsImageInput(model.getSupportsImageInput());
        option.setIsDefault(model.getIsDefault());
        return option;
    }

    /**
     * 投影为运行时连接参数
     */
    public static ResolvedModelSpecBO toResolvedSpec(ModelConfigPO model) {
        ResolvedModelSpecBO spec = new ResolvedModelSpecBO();
        spec.setModelId(model.getModelId());
        spec.setModelCode(model.getModelCode());
        spec.setModelName(model.getModelName());
        spec.setProvider(model.getProvider());
        spec.setBaseUrl(model.getBaseUrl());
        spec.setModelIdentifier(model.getModelIdentifier());
        spec.setApiKey(model.getApiKey());
        spec.setTemperature(model.getTemperature());
        spec.setMaxTokens(model.getMaxTokens());
        spec.setTimeoutSeconds(model.getTimeoutSeconds());
        spec.setEnableThinking(model.getEnableThinking());
        spec.setSupportsImageInput(model.getSupportsImageInput());
        spec.setCapabilitiesJson(model.getCapabilitiesJson());
        spec.setMultimodalParamsJson(model.getMultimodalParamsJson());
        return spec;
    }

    /**
     * 序列化为发布定格快照
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> toSnapshot(ResolvedModelSpecBO spec) {
        return JSON.convertValue(spec, Map.class);
    }

    /**
     * 从发布定格快照还原运行时连接参数
     * <p>
     * 老快照缺失多模态字段时按平台默认补齐，保证既有发布快照可直接运行。
     */
    public static ResolvedModelSpecBO fromSnapshot(Map<String, Object> snapshot) {
        ResolvedModelSpecBO spec = JSON.convertValue(snapshot, ResolvedModelSpecBO.class);
        if (spec.getSupportsImageInput() == null) {
            spec.setSupportsImageInput(Boolean.FALSE);
        }
        if (spec.getCapabilitiesJson() == null) {
            spec.setCapabilitiesJson(ModelCapabilitiesBO.defaults());
        }
        if (spec.getMultimodalParamsJson() == null) {
            spec.setMultimodalParamsJson(ModelMultimodalParamsBO.defaults());
        }
        return spec;
    }

    /**
     * 密钥脱敏，仅保留首尾少量字符
     */
    public static String maskApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "";
        }
        if (apiKey.length() <= 8) {
            return "****";
        }
        return apiKey.substring(0, 3) + "****" + apiKey.substring(apiKey.length() - 4);
    }
}