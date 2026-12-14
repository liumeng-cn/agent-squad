package com.agentsquad.squad.v2;

import com.agentsquad.squad.common.bo.CurrentUserBO;
import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.agentsquad.squad.v2.bo.FilePolicyBO;
import com.agentsquad.squad.v2.dto.TenantConfigSaveDTO;
import com.agentsquad.squad.v2.mapper.TenantConfigMapper;
import com.agentsquad.squad.v2.po.TenantConfigPO;
import com.agentsquad.squad.v2.service.TenantConfigService;
import com.agentsquad.squad.v2.utils.TenantCapabilityGuard;
import com.agentsquad.squad.v2.vo.TenantConfigVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 企业配置服务单元测试
 * <p>
 * 覆盖无记录默认视图、保存校验、首次插入、修订号冲突与模型能力守卫联动。
 */
class TenantConfigServiceTest {
    private static final long TENANT_ID = 100001L;

    private TenantConfigMapper tenantConfigs;

    private TenantCapabilityGuard capabilityGuard;

    private TenantConfigService service;

    @BeforeEach
    void setUpRequestContext() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId("1");
        user.setTenantId(String.valueOf(TENANT_ID));
        request.setAttribute(IdentityAssertion.ATTRIBUTE, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        tenantConfigs = mock(TenantConfigMapper.class);
        capabilityGuard = mock(TenantCapabilityGuard.class);
        service = new TenantConfigService();
        ReflectionTestUtils.setField(service, "tenantConfigMapper", tenantConfigs);
        ReflectionTestUtils.setField(service, "tenantCapabilityGuard", capabilityGuard);
    }

    @AfterEach
    void tearDownRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void getConfigWithoutRecordReturnsDefaultDisabledView() {
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(null);

        TenantConfigVO config = service.getConfig(null);

        assertThat(config.getTenantId()).isEqualTo(String.valueOf(TENANT_ID));
        assertThat(config.getFileUploadEnabled()).isFalse();
        assertThat(config.getEnterpriseType()).isEqualTo("ASSISTANT");
        assertThat(config.getFileRetentionDays()).isEqualTo(90);
        assertThat(config.getRevision()).isZero();
        assertThat(config.getFilePolicyJson()).isNotNull();
    }

    @Test
    void getConfigWithRecordReturnsPersistedFields() {
        TenantConfigPO record = new TenantConfigPO();
        record.setTenantId(TENANT_ID);
        record.setFileUploadEnabled(Boolean.TRUE);
        record.setFilePolicyJson(FilePolicyBO.defaults());
        record.setFileRetentionDays(30);
        record.setRevision(5L);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(record);

        TenantConfigVO config = service.getConfig(null);

        assertThat(config.getFileUploadEnabled()).isTrue();
        assertThat(config.getFileRetentionDays()).isEqualTo(30);
        assertThat(config.getRevision()).isEqualTo(5L);
    }

    @Test
    void saveRejectsPolicyWithSingleFileLargerThanTotal() {
        FilePolicyBO brokenPolicy = FilePolicyBO.defaults();
        brokenPolicy.getGlobal().setMaxFileSizeBytes(30L * 1024 * 1024);
        brokenPolicy.getGlobal().setMaxTotalSizeBytes(20L * 1024 * 1024);

        TenantConfigSaveDTO request = requestWithPolicy(brokenPolicy);
        request.setRevision(0L);

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.BAD_REQUEST)
                .hasMessageContaining("单文件大小上限不能超过单条消息总大小上限");
        verify(tenantConfigs, never()).insert(any(TenantConfigPO.class));
    }

    @Test
    void saveRejectsPolicyWithEmptyExtensionWhitelist() {
        FilePolicyBO brokenPolicy = FilePolicyBO.defaults();
        brokenPolicy.getCategories().get(FileCategory.IMAGE).setExtensions(List.of());

        TenantConfigSaveDTO request = requestWithPolicy(brokenPolicy);
        request.setRevision(0L);

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("格式白名单不能为空");
    }

    @Test
    void saveRequiresRevisionForExistingRecord() {
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(new TenantConfigPO());

        TenantConfigSaveDTO request = requestWithPolicy(FilePolicyBO.defaults());

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.BAD_REQUEST)
                .hasMessageContaining("需要携带修订号");
    }

    @Test
    void saveFirstTimeInsertsWithZeroRevision() {
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(null);
        TenantConfigSaveDTO request = requestWithPolicy(FilePolicyBO.defaults());
        request.setRevision(0L);
        request.setFileUploadEnabled(Boolean.TRUE);

        service.save(request);

        ArgumentCaptor<TenantConfigPO> inserted = ArgumentCaptor.forClass(TenantConfigPO.class);
        verify(tenantConfigs).insert(inserted.capture());
        assertThat(inserted.getValue().getRevision()).isZero();
        assertThat(inserted.getValue().getFileUploadEnabled()).isTrue();
        verify(capabilityGuard).assertTenantFilePolicySupported(TENANT_ID, inserted.getValue());
    }

    @Test
    void saveThrowsConflictWhenConditionalUpdateMisses() {
        TenantConfigPO record = new TenantConfigPO();
        record.setTenantId(TENANT_ID);
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(record);
        when(tenantConfigs.updateByRevision(any())).thenReturn(0);

        TenantConfigSaveDTO request = requestWithPolicy(FilePolicyBO.defaults());
        request.setRevision(3L);

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.CONFLICT);
    }

    @Test
    void savePropagatesModelCapabilityMismatch() {
        when(tenantConfigs.selectActiveByTenantId(TENANT_ID)).thenReturn(null);
        doThrow(new BusinessException(ApiCode.MODEL_CAPABILITY_MISMATCH, "模型 纯文本模型 未声明支持图片输入"))
                .when(capabilityGuard).assertTenantFilePolicySupported(anyLong(), any());

        TenantConfigSaveDTO request = requestWithPolicy(FilePolicyBO.defaults());
        request.setRevision(0L);
        request.setFileUploadEnabled(Boolean.TRUE);

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", ApiCode.MODEL_CAPABILITY_MISMATCH);
        verify(tenantConfigs, never()).insert(any(TenantConfigPO.class));
    }

    private TenantConfigSaveDTO requestWithPolicy(FilePolicyBO policy) {
        TenantConfigSaveDTO request = new TenantConfigSaveDTO();
        request.setFileUploadEnabled(Boolean.FALSE);
        request.setFilePolicyJson(policy);
        request.setFileRetentionDays(90);
        return request;
    }
}
