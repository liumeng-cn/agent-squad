package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;

/**
 * 向量模型连接参数解析端口
 * <p>
 * 供知识库索引与检索链路只读获取向量模型连接参数，隔离对配置域实现的直接依赖。
 */
public interface EmbeddingModelResolver {
    /**
     * 解析指定企业可用的向量模型连接参数
     *
     * @param modelId  模型业务ID
     * @param tenantId 企业业务ID
     * @return 运行时模型连接参数
     */
    ResolvedModelSpecBO resolveEmbeddingSpec(Long modelId, long tenantId);
}
