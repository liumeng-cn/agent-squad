package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 向量化调用结果
 * <p>
 * 携带按输入顺序排列的向量、模型归属与真实消耗，供索引入库与检索召回共用。
 */
@Data
public class EmbeddingResultBO {
    /**
     * 与输入文本一一对应的向量
     */
    private List<float[]> vectors = new ArrayList<>();

    /**
     * 输入 Token 数，上游未返回时按字符数估算
     */
    private int promptTokens;

    /**
     * 调用耗时毫秒
     */
    private long durationMs;

    /**
     * 模型配置业务ID
     */
    private Long modelId;

    /**
     * 模型编码
     */
    private String modelCode = "";

    /**
     * 后台展示名称
     */
    private String modelName = "";

    /**
     * 模型供应商编码
     */
    private String provider = "";

    /**
     * 空结果
     */
    public static EmbeddingResultBO empty() {
        return new EmbeddingResultBO();
    }
}
