package com.agentsquad.squad.scheduler;

import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.mapper.KnowledgeSourceTaskMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 知识来源任务看门狗
 * <p>
 * 回收超过超时阈值仍处于运行中的来源采集任务，保留断点游标以便重新领取续跑。
 */
@Slf4j
@Component
public class KnowledgeSourceWatchdog {
    @Resource
    private KnowledgeIndexProperties knowledgeIndexProperties;

    @Resource
    private KnowledgeSourceTaskMapper knowledgeSourceTaskMapper;

    /**
     * 回收超时来源任务
     */
    @Scheduled(fixedDelayString = "${agentsquad.v2.knowledge-index.poll-interval-ms:3000}")
    public void resetStaleTasks() {
        if (!knowledgeIndexProperties.isEnabled()) {
            return;
        }
        Instant staleBefore = Instant.now()
                .minus(Math.max(1, knowledgeIndexProperties.getStaleMinutes()), ChronoUnit.MINUTES);
        int changed = knowledgeSourceTaskMapper.resetStaleTasks(
                staleBefore, knowledgeIndexProperties.getMaxRetry(), knowledgeIndexProperties.getPollBatchSize());
        if (changed > 0) {
            log.warn("已回收超时知识来源任务，count={}", changed);
        }
    }
}
