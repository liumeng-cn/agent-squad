package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 企业级飞书应用集成配置
 * <p>
 * 持久化于 sq_cfg_tenant.feishu_config_json；对外视图返回时自动清除明文密钥并生成脱敏展示串。
 */
@Data
public class FeishuConfigBO {
    public static final String DEFAULT_BASE_URL = "https://open.feishu.cn";

    /**
     * 是否启用企业飞书应用集成
     */
    private Boolean enabled = Boolean.FALSE;

    /**
     * 飞书开放平台接口根地址
     */
    private String baseUrl = DEFAULT_BASE_URL;

    /**
     * 企业自建应用 App ID
     */
    private String appId = "";

    /**
     * 企业自建应用 App Secret（仅后端持久化与调用使用，对外视图不回传）
     */
    private String appSecret = "";

    /**
     * 是否已配置 App Secret（视图展示字段）
     */
    private Boolean hasAppSecret = Boolean.FALSE;

    /**
     * 脱敏后的 App Secret 展示串（视图展示字段）
     */
    private String appSecretMasked = "";

    /**
     * 构造默认未启用的飞书配置
     */
    public static FeishuConfigBO defaults() {
        return new FeishuConfigBO();
    }

    /**
     * 生成对外安全脱敏视图副本
     */
    public FeishuConfigBO toMaskedCopy() {
        FeishuConfigBO copy = new FeishuConfigBO();
        copy.setEnabled(Boolean.TRUE.equals(enabled));
        copy.setBaseUrl(baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim());
        copy.setAppId(appId == null ? "" : appId.trim());
        copy.setAppSecret("");
        boolean hasSecret = appSecret != null && !appSecret.isBlank();
        copy.setHasAppSecret(hasSecret);
        copy.setAppSecretMasked(hasSecret ? maskSecret(appSecret.trim()) : "");
        return copy;
    }

    /**
     * 对密钥做前后保留脱敏
     */
    public static String maskSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            return "";
        }
        int length = secret.length();
        if (length <= 6) {
            return "******";
        }
        return secret.substring(0, 3) + "****" + secret.substring(length - 3);
    }
}
