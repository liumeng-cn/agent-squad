package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.config.properties.ModelCallLogProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 模型调用监控运行配置
 * <p>
 * 提供有界队列的旁路写入执行器，队列满时由记录器降级为同步写入，不拖慢模型响应。
 */
@Configuration
@EnableConfigurationProperties(ModelCallLogProperties.class)
public class ModelCallLogConfiguration {
    public static final String EXECUTOR_NAME = "modelCallLogExecutor";

    /**
     * 创建监控日志写入执行器
     */
    @Bean(EXECUTOR_NAME)
    public Executor modelCallLogExecutor(ModelCallLogProperties properties) {
        int poolSize = Math.max(1, properties.getPoolSize());
        return new ThreadPoolExecutor(poolSize, poolSize, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(Math.max(1, properties.getQueueCapacity())),
                Thread.ofVirtual().name("model-call-log-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }
}
