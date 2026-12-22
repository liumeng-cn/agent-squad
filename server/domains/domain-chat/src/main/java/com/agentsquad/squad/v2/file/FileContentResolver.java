package com.agentsquad.squad.v2.file;

import com.agentsquad.squad.v2.model.bo.ModelMultimodalParamsBO;
import io.agentscope.core.message.ContentBlock;

import java.io.IOException;

/**
 * 文件内容解析策略
 * <p>
 * 把平台侧存储的原始文件按模型多模态参数转换为可直接进入模型消息的内容块；
 * 不支持的 MIME 由调用方在更早环节拦截，绝不包装占位块让 SDK 静默降级。
 */
public interface FileContentResolver {
    /**
     * 是否支持该 MIME 类型
     */
    boolean supports(String mimeType);

    /**
     * 解析文件内容为消息内容块
     */
    ContentBlock resolve(String fileId, String originalName, String mimeType, byte[] content,
                         ModelMultimodalParamsBO params) throws IOException;
}
