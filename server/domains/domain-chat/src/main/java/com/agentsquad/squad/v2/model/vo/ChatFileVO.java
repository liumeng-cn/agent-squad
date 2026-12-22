package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.FileCategory;
import lombok.Data;

import java.time.Instant;

/**
 * 聊天文件视图
 * <p>
 * 文件上传与登记查询的公开投影，附带预览与下载地址，不暴露存储键与摘要。
 */
@Data
public class ChatFileVO {
    /**
     * 文件业务ID
     */
    private String fileId;

    /**
     * 原始文件名
     */
    private String originalName;

    /**
     * 文件扩展名，不含点
     */
    private String extension;

    /**
     * MIME 类型
     */
    private String mimeType;

    /**
     * 文件类型
     */
    private FileCategory category;

    /**
     * 文件字节大小
     */
    private Long sizeBytes;

    /**
     * 图片宽度像素，非图片为空
     */
    private Integer width;

    /**
     * 图片高度像素，非图片为空
     */
    private Integer height;

    /**
     * 登记状态
     */
    private String status;

    /**
     * 过期时间，永久保留时为空
     */
    private Instant expiresAt;

    /**
     * 创建时间
     */
    private Instant createTime;

    /**
     * 预览地址
     */
    private String previewUrl;

    /**
     * 下载地址
     */
    private String downloadUrl;
}
