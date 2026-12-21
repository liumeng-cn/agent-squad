package com.agentsquad.squad.v2.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 向量库供应商
 * <p>
 * 知识库索引与检索的外部向量存储实现，扩展连接参数统一放在向量库配置的专属 JSON 中。
 */
@Getter
public enum VectorStoreProvider {
    PGVECTOR("PGVECTOR", "PostgreSQL PGVector"),
    MILVUS("MILVUS", "Milvus"),
    QDRANT("QDRANT", "Qdrant"),
    WEAVIATE("WEAVIATE", "Weaviate"),
    ELASTICSEARCH("ELASTICSEARCH", "Elasticsearch");

    private final String code;

    private final String desc;

    VectorStoreProvider(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析供应商
     */
    public static VectorStoreProvider fromCode(String code) {
        for (VectorStoreProvider provider : values()) {
            if (provider.code.equals(code)) {
                return provider;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的向量库供应商：" + code);
    }
}
