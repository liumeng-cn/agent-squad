package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 全局文件限制
 * <p>
 * 对单条消息内全部上传文件生效的总量限制，与分类型策略共同构成企业文件上传策略。
 */
@Data
public class GlobalFileLimitBO {
    /**
     * 默认单文件大小上限，5MB
     */
    private static final long DEFAULT_MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;

    /**
     * 默认单条消息最多文件数
     */
    private static final int DEFAULT_MAX_FILES_PER_MESSAGE = 4;

    /**
     * 默认单条消息文件总大小上限，20MB
     */
    private static final long DEFAULT_MAX_TOTAL_SIZE_BYTES = 20L * 1024 * 1024;

    /**
     * 单文件大小上限，字节
     */
    private Long maxFileSizeBytes;

    /**
     * 单条消息最多文件数
     */
    private Integer maxFilesPerMessage;

    /**
     * 单条消息文件总大小上限，字节
     */
    private Long maxTotalSizeBytes;

    /**
     * 平台默认全局限制
     */
    public static GlobalFileLimitBO defaults() {
        GlobalFileLimitBO limit = new GlobalFileLimitBO();
        limit.setMaxFileSizeBytes(DEFAULT_MAX_FILE_SIZE_BYTES);
        limit.setMaxFilesPerMessage(DEFAULT_MAX_FILES_PER_MESSAGE);
        limit.setMaxTotalSizeBytes(DEFAULT_MAX_TOTAL_SIZE_BYTES);
        return limit;
    }
}
