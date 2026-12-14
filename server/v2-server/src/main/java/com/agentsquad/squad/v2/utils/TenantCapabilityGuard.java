package com.agentsquad.squad.v2.utils;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.agentsquad.squad.v2.bo.FilePolicyBO;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.mapper.AgentMapper;
import com.agentsquad.squad.v2.mapper.AgentReleaseMapper;
import com.agentsquad.squad.v2.mapper.AgentVersionMapper;
import com.agentsquad.squad.v2.mapper.ModelConfigMapper;
import com.agentsquad.squad.v2.mapper.TenantConfigMapper;
import com.agentsquad.squad.v2.po.AgentPO;
import com.agentsquad.squad.v2.po.AgentReleasePO;
import com.agentsquad.squad.v2.po.AgentVersionPO;
import com.agentsquad.squad.v2.po.ModelConfigPO;
import com.agentsquad.squad.v2.po.TenantConfigPO;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 企业文件能力与模型能力一致性守卫
 * <p>
 * 统一实现 4 处拦截校验：保存企业配置、修改/禁用/删除模型、切换默认模型、发布/激活 Master，
 * 保证企业开启图片上传后，实际支撑对话的模型始终显式声明支持图片输入。
 */
@Component
public class TenantCapabilityGuard {
    @Resource
    private TenantConfigMapper tenantConfigMapper;

    @Resource
    private ModelConfigMapper modelConfigMapper;

    @Resource
    private AgentMapper agentMapper;

    @Resource
    private AgentVersionMapper agentVersionMapper;

    @Resource
    private AgentReleaseMapper agentReleaseMapper;

    /**
     * 保存企业配置前校验
     * <p>
     * 开启文件上传且策略包含图片时，校验当前生效 Master 模型（无生效 Agent 时校验企业默认模型）显式支持图片输入。
     */
    public void assertTenantFilePolicySupported(long tenantId, TenantConfigPO configBeingSaved) {
        if (!requiresImageInput(configBeingSaved)) {
            return;
        }
        ModelConfigPO masterModel = resolveEffectiveMasterModel(tenantId);
        if (masterModel == null) {
            throw new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH,
                    "企业尚未配置可用模型，请先配置并设为默认支持图片输入的模型后再开启图片上传");
        }
        requireImageInput(masterModel, "开启图片上传能力");
    }

    /**
     * 修改、禁用或删除模型前校验
     * <p>
     * 当模型作为开启图片上传企业的默认模型或生效 Master 模型使用，且本次操作关闭图片输入或禁用/删除模型时拦截。
     */
    public void assertModelImageCapabilityKept(ModelConfigPO existing, Boolean newSupportsImageInput,
                                               boolean removing) {
        TenantConfigPO tenantConfig = tenantConfigMapper.selectActiveByTenantId(existing.getTenantId());
        if (!requiresImageInput(tenantConfig)) {
            return;
        }
        boolean capabilityLost = removing
                || (Boolean.TRUE.equals(existing.getSupportsImageInput()) && !Boolean.TRUE.equals(newSupportsImageInput));
        if (!capabilityLost) {
            return;
        }
        boolean defaultModel = Boolean.TRUE.equals(existing.getIsDefault());
        boolean activeMasterModel = isActiveMasterModel(existing.getTenantId(), existing.getModelId());
        if (!defaultModel && !activeMasterModel) {
            return;
        }
        String usageRole = defaultModel ? "企业默认模型" : "企业生效 Master 模型";
        throw new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH,
                "模型 " + existing.getModelName() + " 正作为" + usageRole + "支撑企业图片上传能力，"
                        + "请先切换模型或关闭图片上传后再操作");
    }

    /**
     * 切换默认模型前校验
     * <p>
     * 企业开启图片上传时，目标默认模型必须显式支持图片输入。
     */
    public void assertDefaultModelImageCapable(ModelConfigPO targetModel) {
        TenantConfigPO tenantConfig = tenantConfigMapper.selectActiveByTenantId(targetModel.getTenantId());
        if (!requiresImageInput(tenantConfig)) {
            return;
        }
        requireImageInput(targetModel, "设为默认模型");
    }

    /**
     * 发布 Master 前校验
     * <p>
     * 目标 Master 模型（未指定时为企业默认模型）必须满足企业已开启的文件上传能力。
     */
    public void assertMasterModelImageCapable(long tenantId, Long masterVersionModelId) {
        String capabilityError = masterModelCapabilityError(tenantId, masterVersionModelId);
        if (capabilityError != null) {
            throw new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH, capabilityError);
        }
    }

    /**
     * 发布预检的模型能力阻断项，满足要求时返回空
     */
    public String masterModelCapabilityError(long tenantId, Long masterVersionModelId) {
        TenantConfigPO tenantConfig = tenantConfigMapper.selectActiveByTenantId(tenantId);
        if (!requiresImageInput(tenantConfig)) {
            return null;
        }
        ModelConfigPO masterModel = resolveMasterModel(tenantId, masterVersionModelId);
        if (masterModel == null) {
            return "企业已开启图片上传，但未找到可用的 Master 模型";
        }
        if (!supportsImageInput(masterModel)) {
            return "Master 模型 " + masterModel.getModelName() + " 未声明支持图片输入，不满足企业已开启的图片上传能力";
        }
        return null;
    }

    /**
     * 激活 Master 前校验
     * <p>
     * 沿当前发布快照定格模型（缺失时回退最新版本模型）校验图片输入能力。
     */
    public void assertActiveMasterModelImageCapable(long tenantId, Long currentReleaseId, Long latestVersionId) {
        TenantConfigPO tenantConfig = tenantConfigMapper.selectActiveByTenantId(tenantId);
        if (!requiresImageInput(tenantConfig)) {
            return;
        }
        Long frozenModelId = resolveReleaseOrVersionModelId(currentReleaseId, latestVersionId);
        ModelConfigPO masterModel = frozenModelId == null
                ? modelConfigMapper.selectDefaultReadyModel(tenantId)
                : modelConfigMapper.selectActiveByModelId(frozenModelId, tenantId);
        if (masterModel == null) {
            throw new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH,
                    "企业已开启图片上传，但该 Master 未定格可用的支持图片输入的模型");
        }
        requireImageInput(masterModel, "设为企业生效配置");
    }

    /**
     * 企业配置是否要求图片输入能力
     */
    private boolean requiresImageInput(TenantConfigPO tenantConfig) {
        if (tenantConfig == null || !Boolean.TRUE.equals(tenantConfig.getFileUploadEnabled())) {
            return false;
        }
        FilePolicyBO policy = tenantConfig.getFilePolicyJson();
        return policy != null && policy.getCategories() != null && policy.getCategories().containsKey(FileCategory.IMAGE);
    }

    /**
     * 模型是否显式声明支持图片输入
     */
    private boolean supportsImageInput(ModelConfigPO model) {
        return model != null && Boolean.TRUE.equals(model.getSupportsImageInput());
    }

    private void requireImageInput(ModelConfigPO model, String action) {
        if (!supportsImageInput(model)) {
            throw new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH,
                    "模型 " + model.getModelName() + " 未声明支持图片输入，无法" + action);
        }
    }

    /**
     * 解析企业当前生效 Master 模型，无生效 Agent 时回退企业默认模型
     */
    private ModelConfigPO resolveEffectiveMasterModel(long tenantId) {
        AgentPO activeMaster = agentMapper.selectActiveMasterByTenant(tenantId);
        if (activeMaster != null) {
            Long masterModelId = resolveReleaseOrVersionModelId(activeMaster.getCurrentReleaseId(),
                    activeMaster.getLatestVersionId());
            if (masterModelId != null) {
                ModelConfigPO masterModel = modelConfigMapper.selectActiveByModelId(masterModelId, tenantId);
                if (isLive(masterModel)) {
                    return masterModel;
                }
            }
        }
        return modelConfigMapper.selectDefaultReadyModel(tenantId);
    }

    /**
     * 解析发布目标 Master 模型，未指定时回退企业默认模型
     */
    private ModelConfigPO resolveMasterModel(long tenantId, Long masterVersionModelId) {
        if (masterVersionModelId != null) {
            return modelConfigMapper.selectActiveByModelId(masterVersionModelId, tenantId);
        }
        return modelConfigMapper.selectDefaultReadyModel(tenantId);
    }

    /**
     * 沿发布快照或最新版本解析模型业务ID
     */
    private Long resolveReleaseOrVersionModelId(Long currentReleaseId, Long latestVersionId) {
        if (currentReleaseId != null) {
            AgentReleasePO release = agentReleaseMapper.selectOne(Wrappers.<AgentReleasePO>lambdaQuery()
                    .eq(AgentReleasePO::getReleaseId, currentReleaseId));
            if (release != null && release.getModelId() != null) {
                return release.getModelId();
            }
        }
        if (latestVersionId != null) {
            AgentVersionPO version = agentVersionMapper.selectOne(Wrappers.<AgentVersionPO>lambdaQuery()
                    .eq(AgentVersionPO::getAgentVersionId, latestVersionId));
            if (version != null) {
                return version.getModelId();
            }
        }
        return null;
    }

    /**
     * 模型是否为该企业生效 Master 当前使用的模型
     */
    private boolean isActiveMasterModel(long tenantId, Long modelId) {
        AgentPO activeMaster = agentMapper.selectActiveMasterByTenant(tenantId);
        if (activeMaster == null) {
            return false;
        }
        Long activeMasterModelId = resolveReleaseOrVersionModelId(activeMaster.getCurrentReleaseId(),
                activeMaster.getLatestVersionId());
        return activeMasterModelId != null && activeMasterModelId.equals(modelId);
    }

    private boolean isLive(ModelConfigPO model) {
        return model != null && model.getStatus() == ConfigStatus.ENABLED && model.getReadiness() == ConfigReadiness.READY;
    }
}
