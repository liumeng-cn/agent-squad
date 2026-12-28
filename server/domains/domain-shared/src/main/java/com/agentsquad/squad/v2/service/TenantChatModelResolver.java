package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;

/**
 * 租户对话与视觉模型解析端口
 * <p>
 * 供知识库多模态解析与 AI 知识加工只读获取企业可用的对话模型与视觉模型连接参数。
 */
public interface TenantChatModelResolver {
    /**
     * 解析企业默认就绪的对话模型，无可用模型时返回 null
     */
    ResolvedModelSpecBO resolveDefaultChatSpec(long tenantId);

    /**
     * 解析企业可用的视觉理解模型，无支持图片输入的就绪模型时返回 null
     */
    ResolvedModelSpecBO resolveVisionSpec(long tenantId);
}
