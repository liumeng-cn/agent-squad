package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.FeishuConfigBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import com.agentsquad.squad.v2.converter.TenantConfigConverter;
import com.agentsquad.squad.v2.model.dto.TenantConfigSaveDTO;
import com.agentsquad.squad.v2.mapper.TenantConfigMapper;
import com.agentsquad.squad.v2.model.po.TenantConfigPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.TenantCapabilityGuard;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.utils.TenantFilePolicyValidator;
import com.agentsquad.squad.v2.model.vo.TenantConfigVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业级文件上传与界面能力配置管理
 * <p>
 * 每企业维护一条配置；读取无记录时返回关闭文件上传的默认视图，保存按修订号条件更新并校验模型图片能力。
 */
@Slf4j
@Service
public class TenantConfigService implements TenantFeishuConfigResolver {
    private static final String CONFLICT = "企业配置已被其他操作修改，请刷新后重试";

    private static final int DEFAULT_FILE_RETENTION_DAYS = 90;

    @Resource
    private TenantConfigMapper tenantConfigMapper;

    @Resource
    private TenantCapabilityGuard tenantCapabilityGuard;

    /**
     * 查询企业配置
     * <p>
     * 无记录时返回关闭文件上传的平台默认视图；平台超管可指定企业，普通用户强制限定本租户。
     */
    public TenantConfigVO getConfig(Long tenantId) {
        Long requestedTenantId = TenantContextUtils.resolveQueryTenantId(tenantId);
        // 企业配置按企业单条保存，超管未指定企业时回落其身份企业
        long resolvedTenantId = requestedTenantId == null
                ? TenantContextUtils.currentTenantId() : requestedTenantId;
        TenantConfigPO config = tenantConfigMapper.selectActiveByTenantId(resolvedTenantId);
        return config == null
                ? TenantConfigConverter.toDefaultVO(resolvedTenantId)
                : TenantConfigConverter.toVO(config);
    }

    /**
     * 保存企业配置
     * <p>
     * 首次保存修订号须为 0 并插入记录，之后按修订号条件更新；开启图片上传前校验企业当前模型的图片能力。
     */
    @Transactional
    public TenantConfigVO save(TenantConfigSaveDTO request) {
        long tenantId = TenantContextUtils.resolveCreateTenantId(request.getTenantId());
        TenantConfigPO existing = tenantConfigMapper.selectActiveByTenantId(tenantId);
        requireValidRevision(request.getRevision(), existing);

        TenantConfigPO config = new TenantConfigPO();
        config.setTenantId(tenantId);
        config.setEnterpriseType(normalizeEnterpriseType(request.getEnterpriseType()));
        config.setFileUploadEnabled(Boolean.TRUE.equals(request.getFileUploadEnabled()));
        config.setFilePolicyJson(request.getFilePolicyJson() == null
                ? FilePolicyBO.defaults() : request.getFilePolicyJson());
        config.setUiFeatureJson(request.getUiFeatureJson() == null
                ? UiFeatureBO.defaults() : request.getUiFeatureJson());
        config.setFeishuConfigJson(mergeFeishuConfig(request.getFeishuConfigJson(),
                existing == null ? null : existing.getFeishuConfigJson()));
        config.setFileRetentionDays(request.getFileRetentionDays() == null
                ? DEFAULT_FILE_RETENTION_DAYS : request.getFileRetentionDays());

        TenantFilePolicyValidator.validate(config.getFilePolicyJson());
        tenantCapabilityGuard.assertTenantFilePolicySupported(tenantId, config);

        long actorId = ConfigRules.actor();
        if (existing == null) {
            config.setRevision(0L);
            config.setCreatorId(actorId);
            config.setCreatorName("");
            config.setLastUpdaterId(actorId);
            config.setLastUpdaterName("");
            tenantConfigMapper.insert(config);
        } else {
            config.setRevision(request.getRevision());
            config.setLastUpdaterId(actorId);
            config.setLastUpdaterName("");
            ConfigRules.requireChanged(tenantConfigMapper.updateByRevision(config), CONFLICT);
        }

        log.info("企业配置已保存，tenantId={}，fileUploadEnabled={}", tenantId, config.getFileUploadEnabled());
        return getConfig(tenantId);
    }

    private void requireValidRevision(Long submittedRevision, TenantConfigPO existing) {
        if (existing == null) {
            if (submittedRevision != null && submittedRevision != 0L) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "首次保存企业配置修订号须为 0");
            }
            return;
        }
        if (submittedRevision == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存企业配置需要携带修订号");
        }
    }

    /**
     * 校验企业已开启文件上传，未开启时拒绝
     */
    public void requireFileUploadEnabled(long tenantId) {
        TenantConfigPO config = tenantConfigMapper.selectActiveByTenantId(tenantId);
        if (config == null || !Boolean.TRUE.equals(config.getFileUploadEnabled())) {
            throw new BusinessException(ApiCode.FORBIDDEN, "企业未开启文件上传能力");
        }
    }

    /**
     * 解析企业文件上传策略，无记录或未配置时返回平台默认策略
     */
    public FilePolicyBO resolveFilePolicy(long tenantId) {
        TenantConfigPO config = tenantConfigMapper.selectActiveByTenantId(tenantId);
        return config != null && config.getFilePolicyJson() != null
                ? config.getFilePolicyJson() : FilePolicyBO.defaults();
    }

    /**
     * 解析企业文件保留天数，无记录时返回平台默认 90 天，0 表示永久保留
     */
    public Integer resolveFileRetentionDays(long tenantId) {
        TenantConfigPO config = tenantConfigMapper.selectActiveByTenantId(tenantId);
        return config != null && config.getFileRetentionDays() != null
                ? config.getFileRetentionDays() : DEFAULT_FILE_RETENTION_DAYS;
    }

    /**
     * 解析指定企业的飞书应用配置
     */
    @Override
    public FeishuConfigBO resolveFeishuConfig(long tenantId) {
        TenantConfigPO config = tenantConfigMapper.selectActiveByTenantId(tenantId);
        return config != null && config.getFeishuConfigJson() != null
                ? config.getFeishuConfigJson() : FeishuConfigBO.defaults();
    }

    private FeishuConfigBO mergeFeishuConfig(FeishuConfigBO incoming, FeishuConfigBO existing) {
        if (incoming == null) {
            return existing == null ? FeishuConfigBO.defaults() : existing;
        }
        FeishuConfigBO merged = new FeishuConfigBO();
        merged.setEnabled(Boolean.TRUE.equals(incoming.getEnabled()));
        String baseUrl = incoming.getBaseUrl() == null || incoming.getBaseUrl().isBlank()
                ? FeishuConfigBO.DEFAULT_BASE_URL : incoming.getBaseUrl().trim();
        merged.setBaseUrl(baseUrl);
        merged.setAppId(incoming.getAppId() == null ? "" : incoming.getAppId().trim());
        String incomingSecret = incoming.getAppSecret() == null ? "" : incoming.getAppSecret().trim();
        String existingSecret = existing == null || existing.getAppSecret() == null ? "" : existing.getAppSecret().trim();
        merged.setAppSecret(incomingSecret.isBlank() ? existingSecret : incomingSecret);
        merged.setHasAppSecret(null);
        merged.setAppSecretMasked(null);
        if (Boolean.TRUE.equals(merged.getEnabled())) {
            if (merged.getAppId().isBlank() || merged.getAppSecret().isBlank()) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "启用飞书集成时必须填写 App ID 和 App Secret");
            }
        }
        return merged;
    }

    private String normalizeEnterpriseType(String enterpriseType) {
        return enterpriseType == null || enterpriseType.isBlank() ? "ASSISTANT" : enterpriseType.trim();
    }
}
