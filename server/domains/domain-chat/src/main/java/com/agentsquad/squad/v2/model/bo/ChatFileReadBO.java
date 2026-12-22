package com.agentsquad.squad.v2.model.bo;

import lombok.Getter;

/**
 * 聊天文件水合读取结果
 * <p>
 * 多模态水合中间件把登记文件读入内存的最小产物，原始名与 MIME 用于重建内容块。
 */
@Getter
public class ChatFileReadBO {
    /**
     * 原始文件名
     */
    private final String originalName;

    /**
     * MIME 类型
     */
    private final String mimeType;

    /**
     * 文件内容
     */
    private final byte[] content;

    public ChatFileReadBO(String originalName, String mimeType, byte[] content) {
        this.originalName = originalName;
        this.mimeType = mimeType;
        this.content = content;
    }
}
