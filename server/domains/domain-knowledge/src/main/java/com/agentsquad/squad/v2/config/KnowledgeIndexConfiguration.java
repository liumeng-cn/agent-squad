package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.config.properties.FeishuProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * 知识库索引运行配置
 * <p>
 * 提供独立的虚拟线程执行器，索引任务不占用 Agent 运行的调度资源。
 */
@Configuration
@EnableConfigurationProperties({KnowledgeIndexProperties.class, FeishuProperties.class})
public class KnowledgeIndexConfiguration {
    public static final String EXECUTOR_NAME = "knowledgeIndexExecutor";

    /**
     * 创建索引任务执行器
     */
    @Bean(EXECUTOR_NAME)
    public Executor knowledgeIndexExecutor(KnowledgeIndexProperties properties) {
        return Executors.newFixedThreadPool(Math.max(1, properties.getPoolSize()), Thread.ofVirtual()
                .name("knowledge-index-", 0)
                .factory());
    }
}
