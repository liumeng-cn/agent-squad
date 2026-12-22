package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 知识库索引配置
 * <p>
 * 控制异步索引线程池、单文档分段大小、看门狗超时与最大重试次数。
 */
@Data
@ConfigurationProperties(prefix = "agentsquad.v2.knowledge-index")
public class KnowledgeIndexProperties {
    /**
     * 是否启用异步索引与看门狗
     */
    private boolean enabled = true;

    /**
     * 索引工作线程数
     */
    private int poolSize = 2;

    /**
     * 单次轮询领取的最大任务数
     */
    private int pollBatchSize = 10;

    /**
     * 轮询间隔毫秒
     */
    private long pollIntervalMs = 3000L;

    /**
     * 单切片最大字符数
     */
    private int chunkSize = 800;

    /**
     * 相邻切片重叠字符数
     */
    private int chunkOverlap = 100;

    /**
     * 任务超时分钟数，超过后由看门狗回收
     */
    private int staleMinutes = 30;

    /**
     * 任务最大重试次数
     */
    private int maxRetry = 3;

    /**
     * 实例标识，为空时取进程与主机信息
     */
    private String instanceId = "";

    /**
     * 向量化与语义检索配置
     */
    private Embedding embedding = new Embedding();

    /**
     * 向量化参数
     * <p>
     * 向量列维度与绑定的 embedding 模型一致（当前为 BGE-M3 1024 维），更换不同维度模型需迁移重建索引。
     */
    @Data
    public static class Embedding {
        /**
         * 向量维度，必须与 sq_knowledge_segment.embedding 列一致
         */
        private int dimension = 1024;

        /**
         * 单次 /v1/embeddings 请求的文本条数
         */
        private int batchSize = 16;

        /**
         * 单次请求超时秒数
         */
        private int timeoutSeconds = 60;

        /**
         * 单条输入最大字符数，超出截断
         */
        private int maxInputChars = 2000;

        /**
         * 全库检索（未指定知识库）时使用的默认向量模型配置业务ID，为空则降级关键词检索
         */
        private Long defaultModelId;

        /**
         * 向量召回候选条数
         */
        private int candidateLimit = 50;

        /**
         * 语义相似度最低分，低于该分数的向量命中被丢弃
         */
        private double minScore = 0.0;
    }
}
