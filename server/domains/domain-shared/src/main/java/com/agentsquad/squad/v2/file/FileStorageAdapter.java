package com.agentsquad.squad.v2.file;

import java.io.IOException;
import java.io.InputStream;

/**
 * 文件存储适配器
 * <p>
 * 屏蔽本地磁盘与对象存储差异，统一文件内容读写与删除；存储键由调用方按租户隔离生成。
 */
public interface FileStorageAdapter {
    /**
     * 写入文件内容，已存在时覆盖
     */
    void put(String storageKey, InputStream content) throws IOException;

    /**
     * 打开文件读取流
     */
    InputStream openStream(String storageKey) throws IOException;

    /**
     * 删除文件，不存在时静默成功
     */
    void delete(String storageKey) throws IOException;

    /**
     * 判断文件是否存在
     */
    boolean exists(String storageKey) throws IOException;
}
