package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.FeishuConfigBO;

/**
 * 租户飞书集成配置解析端口
 * <p>
 * 供知识域等业务域按企业维度读取飞书应用凭据，避免跨域直接依赖配置域表访问。
 */
public interface TenantFeishuConfigResolver {
    /**
     * 解析指定企业的飞书应用配置（包含调用所需明文凭据）
     */
    FeishuConfigBO resolveFeishuConfig(long tenantId);
}
