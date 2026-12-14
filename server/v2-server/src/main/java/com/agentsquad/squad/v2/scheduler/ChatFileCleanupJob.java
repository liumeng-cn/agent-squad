package com.agentsquad.squad.v2.scheduler;

import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import com.agentsquad.squad.v2.service.ChatFileService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 聊天文件过期清理任务
 * <p>
 * 按配置 Cron 周期回收过期临时孤儿文件与超出保留期的绑定文件，平台总开关关闭时直接跳过。
 */
@Slf4j
@Component
public class ChatFileCleanupJob {
    @Resource
    private ChatFileProperties fileProperties;

    @Resource
    private ChatFileService chatFileService;

    /**
     * 清理过期聊天文件
     */
    @Scheduled(cron = "${squad.file.cleanup-cron:0 30 3 * * ?}")
    public void cleanupExpiredFiles() {
        if (!fileProperties.isEnabled()) {
            return;
        }
        try {
            chatFileService.cleanupExpired();
        } catch (RuntimeException exception) {
            log.error("过期聊天文件清理任务失败，msg={}", exception.getMessage(), exception);
        }
    }
}
