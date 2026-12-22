package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.model.po.ChatFilePO;
import lombok.Getter;

import java.io.InputStream;

/**
 * 聊天文件读取结果
 * <p>
 * 预览、下载与水合共用的文件读取产物：登记元数据加内容流，调用方负责关闭流。
 */
@Getter
public class ChatFileContentBO {
    /**
     * 文件登记元数据
     */
    private final ChatFilePO file;

    /**
     * 文件内容流
     */
    private final InputStream stream;

    public ChatFileContentBO(ChatFilePO file, InputStream stream) {
        this.file = file;
        this.stream = stream;
    }
}
