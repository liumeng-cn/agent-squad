package com.agentsquad.squad.v2;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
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
import com.agentsquad.squad.v2.po.ModelConfigPO;
import com.agentsquad.squad.v2.po.TenantConfigPO;
import com.agentsquad.squad.v2.utils.TenantCapabilityGuard;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 企业文件能力与模型能力一致性守卫单元测试
 * <p>
 * 覆盖保存企业配置、模型保存/禁用/删除、切换默认模型与发布/激活 Master 四个拦截校验点。
 */
class TenantCapabilityGuardTest {
    private static final long TENANT_ID = 100001L;

    @Test
    void savingImageEnabledConfigWithCapableActiveMasterPasses() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        when(models.selectActiveByModelId(30L, TENANT_ID)).thenReturn(model(30L, "视觉模型", true));
        AgentMapper agents = mock(AgentMapper.class);
        when(agents.selectActiveMasterByTenant(TENANT_ID)).thenReturn(activeMaster());
        AgentReleaseMapper releases = mock(AgentReleaseMapper.class);
        when(releases.selectOne(any())).thenReturn(release(30L));

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, releases, null);

        guard.assertTenantFilePolicySupported(TENANT_ID, imageEnabledConfig());
    }

    @Test
    void savingImageEnabledConfigFallsBackToDefaultModelAndBlocksUnsupported() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        when(models.selectDefaultReadyModel(TENANT_ID)).thenReturn(model(30L, "纯文本模型", false));
        AgentMapper agents = mock(AgentMapper.class);
        when(agents.selectActiveMasterByTenant(TENANT_ID)).thenReturn(null);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, null, null);

        assertThatThrownBy(() -> guard.assertTenantFilePolicySupported(TENANT_ID, imageEnabledConfig()))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH)
                .hasMessageContaining("纯文本模型");
    }

    @Test
    void savingConfigWithoutImageUploadSkipsCapabilityCheck() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(uploadDisabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, null, null, null);

        guard.assertTenantFilePolicySupported(TENANT_ID, uploadDisabledConfig());
    }

    @Test
    void turningOffImageInputOnDefaultModelOfImageTenantIsBlocked() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        AgentMapper agents = mock(AgentMapper.class);
        when(agents.selectActiveMasterByTenant(TENANT_ID)).thenReturn(null);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, null, null);
        ModelConfigPO existing = model(30L, "视觉模型", true);
        existing.setIsDefault(Boolean.TRUE);

        assertThatThrownBy(() -> guard.assertModelImageCapabilityKept(existing, Boolean.FALSE, false))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH)
                .hasMessageContaining("企业默认模型");
    }

    @Test
    void deletingModelUsedByActiveMasterOfImageTenantIsBlocked() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        AgentMapper agents = mock(AgentMapper.class);
        when(agents.selectActiveMasterByTenant(TENANT_ID)).thenReturn(activeMaster());
        AgentReleaseMapper releases = mock(AgentReleaseMapper.class);
        when(releases.selectOne(any())).thenReturn(release(30L));

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, releases, null);
        ModelConfigPO existing = model(30L, "视觉模型", true);

        assertThatThrownBy(() -> guard.assertModelImageCapabilityKept(existing, null, true))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH)
                .hasMessageContaining("生效 Master 模型");
    }

    @Test
    void modelOperationsOnTenantWithoutImageUploadAreNotBlocked() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(uploadDisabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        AgentMapper agents = mock(AgentMapper.class);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, null, null);
        ModelConfigPO existing = model(30L, "视觉模型", false);
        existing.setIsDefault(Boolean.TRUE);

        guard.assertModelImageCapabilityKept(existing, Boolean.FALSE, true);
    }

    @Test
    void settingUnsupportedModelAsDefaultForImageTenantIsBlocked() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        AgentMapper agents = mock(AgentMapper.class);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, null, null);

        assertThatThrownBy(() -> guard.assertDefaultModelImageCapable(model(31L, "纯文本模型", false)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH)
                .hasMessageContaining("纯文本模型");
    }

    @Test
    void publishPreviewReportsCapabilityBlockForUnsupportedMasterModel() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        when(models.selectActiveByModelId(32L, TENANT_ID)).thenReturn(model(32L, "纯文本模型", false));
        AgentMapper agents = mock(AgentMapper.class);

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, null, null);

        String error = guard.masterModelCapabilityError(TENANT_ID, 32L);
        assertThat(error).isNotNull().contains("纯文本模型");

        when(models.selectActiveByModelId(32L, TENANT_ID)).thenReturn(model(32L, "视觉模型", true));
        assertThat(guard.masterModelCapabilityError(TENANT_ID, 32L)).isNull();
    }

    @Test
    void activatingMasterWithUnsupportedFrozenModelIsBlocked() {
        TenantConfigMapper tenantConfigs = mock(TenantConfigMapper.class);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(imageEnabledConfig());
        ModelConfigMapper models = mock(ModelConfigMapper.class);
        when(models.selectActiveByModelId(33L, TENANT_ID)).thenReturn(model(33L, "纯文本模型", false));
        AgentMapper agents = mock(AgentMapper.class);
        AgentReleaseMapper releases = mock(AgentReleaseMapper.class);
        when(releases.selectOne(any())).thenReturn(release(33L));

        TenantCapabilityGuard guard = guard(tenantConfigs, models, agents, releases, null);

        assertThatThrownBy(() -> guard.assertActiveMasterModelImageCapable(TENANT_ID, 99L, 50L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH)
                .hasMessageContaining("纯文本模型");
    }

    private TenantCapabilityGuard guard(TenantConfigMapper tenantConfigs, ModelConfigMapper models,
                                        AgentMapper agents, AgentReleaseMapper releases,
                                        AgentVersionMapper versions) {
        TenantCapabilityGuard guard = new TenantCapabilityGuard();
        ReflectionTestUtils.setField(guard, "tenantConfigMapper", tenantConfigs);
        ReflectionTestUtils.setField(guard, "modelConfigMapper", models);
        ReflectionTestUtils.setField(guard, "agentMapper", agents);
        ReflectionTestUtils.setField(guard, "agentReleaseMapper", releases);
        ReflectionTestUtils.setField(guard, "agentVersionMapper", versions);
        return guard;
    }

    private TenantConfigPO imageEnabledConfig() {
        TenantConfigPO config = new TenantConfigPO();
        config.setTenantId(TENANT_ID);
        config.setFileUploadEnabled(Boolean.TRUE);
        config.setFilePolicyJson(FilePolicyBO.defaults());
        return config;
    }

    private TenantConfigPO uploadDisabledConfig() {
        TenantConfigPO config = new TenantConfigPO();
        config.setTenantId(TENANT_ID);
        config.setFileUploadEnabled(Boolean.FALSE);
        config.setFilePolicyJson(FilePolicyBO.defaults());
        return config;
    }

    private ModelConfigPO model(long modelId, String modelName, boolean supportsImageInput) {
        ModelConfigPO model = new ModelConfigPO();
        model.setModelId(modelId);
        model.setTenantId(TENANT_ID);
        model.setModelName(modelName);
        model.setStatus(ConfigStatus.ENABLED);
        model.setReadiness(ConfigReadiness.READY);
        model.setSupportsImageInput(supportsImageInput);
        return model;
    }

    private AgentPO activeMaster() {
        AgentPO master = new AgentPO();
        master.setAgentId(10L);
        master.setTenantId(TENANT_ID);
        master.setCurrentReleaseId(99L);
        master.setLatestVersionId(50L);
        return master;
    }

    private AgentReleasePO release(long modelId) {
        AgentReleasePO release = new AgentReleasePO();
        release.setReleaseId(99L);
        release.setModelId(modelId);
        return release;
    }
}
