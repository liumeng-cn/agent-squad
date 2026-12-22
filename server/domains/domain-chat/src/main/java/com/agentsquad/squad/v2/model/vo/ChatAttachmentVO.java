package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

/**
 * 聊天消息附件摘要
 * <p>
 * 用户消息中携带的文件公开投影，只含展示所需元数据与访问地址，绝不回传文件内容。
 */
@Data
public class ChatAttachmentVO {
    /**
     * 文件业务ID
     */
    private String fileId;

    /**
     * 原始文件名
     */
    private String fileName;

    /**
     * MIME 类型，消息内容块未携带时为空
     */
    private String mimeType;

    /**
     * 文件字节大小，块级投影不携带时为空
     */
    private Long sizeBytes;

    /**
     * 预览地址
     */
    private String previewUrl;

    /**
     * 下载地址
     */
    private String downloadUrl;
}
