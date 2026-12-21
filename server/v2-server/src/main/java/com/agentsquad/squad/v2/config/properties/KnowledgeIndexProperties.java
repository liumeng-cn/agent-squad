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
}
