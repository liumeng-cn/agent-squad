package com.agentsquad.squad.v2.scheduler;

import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.mapper.KnowledgeIndexTaskMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 知识库索引任务看门狗
 * <p>
 * 回收超过超时阈值仍处运行中的任务：未耗尽重试次数时回退待处理，耗尽则标记失败，避免实例宕机后任务永久悬挂。
 */
@Slf4j
@Component
public class KnowledgeIndexWatchdog {
    @Resource
    private KnowledgeIndexProperties properties;

    @Resource
    private KnowledgeIndexTaskMapper tasks;

    /**
     * 回收超时任务
     */
    @Scheduled(fixedDelayString = "${agentsquad.v2.knowledge-index.poll-interval-ms:3000}")
    public void resetStaleTasks() {
        if (!properties.isEnabled()) {
            return;
        }
        Instant staleBefore = Instant.now().minus(Math.max(1, properties.getStaleMinutes()), ChronoUnit.MINUTES);
        int changed = tasks.resetStaleTasks(staleBefore, properties.getMaxRetry(),
                properties.getPollBatchSize());
        if (changed > 0) {
            log.warn("已回收超时索引任务，count={}", changed);
        }
    }
}
