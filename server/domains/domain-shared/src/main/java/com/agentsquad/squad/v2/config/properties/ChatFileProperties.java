package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 聊天文件服务配置
 * <p>
 * 控制文件上传总开关、存储介质与本地根目录、临时文件保留时长和过期清理调度。
 */
@Data
@ConfigurationProperties(prefix = "squad.file")
public class ChatFileProperties {
    /**
     * 是否启用文件上传能力，关闭后上传与清理全部停用
     */
    private boolean enabled = true;

    /**
     * 存储类型，当前仅支持 LOCAL 本地磁盘
     */
    private String storageType = "LOCAL";

    /**
     * 本地存储根目录，支持占位符
     */
    private String localBaseDir = "${user.home}/.agent-squad/files";

    /**
     * 未绑定对话的临时文件保留小时数，超时由清理任务回收
     */
    private int tempTtlHours = 24;

    /**
     * 过期文件清理任务 Cron 表达式
     */
    private String cleanupCron = "0 30 3 * * ?";
}
