package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.FeishuConfigBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import com.agentsquad.squad.v2.model.po.TenantConfigPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.model.vo.TenantConfigVO;

/**
 * 企业配置转换
 * <p>
 * 把企业配置持久化模型投影为管理视图；无记录时返回关闭文件上传的平台默认视图。
 */
public final class TenantConfigConverter {
    private static final String DEFAULT_ENTERPRISE_TYPE = "ASSISTANT";

    private static final int DEFAULT_FILE_RETENTION_DAYS = 90;

    private TenantConfigConverter() {
    }

    /**
     * 投影为管理视图
     */
    public static TenantConfigVO toVO(TenantConfigPO config) {
        TenantConfigVO view = new TenantConfigVO();
        view.setTenantId(ConfigRules.text(config.getTenantId()));
        view.setEnterpriseType(config.getEnterpriseType());
        view.setFileUploadEnabled(config.getFileUploadEnabled());
        view.setFilePolicyJson(config.getFilePolicyJson());
        view.setUiFeatureJson(config.getUiFeatureJson());
        FeishuConfigBO feishu = config.getFeishuConfigJson() == null
                ? FeishuConfigBO.defaults() : config.getFeishuConfigJson();
        view.setFeishuConfigJson(feishu.toMaskedCopy());
        view.setFileRetentionDays(config.getFileRetentionDays());
        view.setRevision(config.getRevision());
        view.setCreateTime(config.getCreateTime());
        view.setLastUpdateTime(config.getLastUpdateTime());
        return view;
    }

    /**
     * 无记录时的默认视图，文件上传关闭并携带平台默认策略
     */
    public static TenantConfigVO toDefaultVO(long tenantId) {
        TenantConfigVO view = new TenantConfigVO();
        view.setTenantId(ConfigRules.text(tenantId));
        view.setEnterpriseType(DEFAULT_ENTERPRISE_TYPE);
        view.setFileUploadEnabled(Boolean.FALSE);
        view.setFilePolicyJson(FilePolicyBO.defaults());
        view.setUiFeatureJson(UiFeatureBO.defaults());
        view.setFeishuConfigJson(FeishuConfigBO.defaults().toMaskedCopy());
        view.setFileRetentionDays(DEFAULT_FILE_RETENTION_DAYS);
        view.setRevision(0L);
        return view;
    }
}
