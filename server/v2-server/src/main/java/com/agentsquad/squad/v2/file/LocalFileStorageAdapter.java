package com.agentsquad.squad.v2.file;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 本地磁盘文件存储
 * <p>
 * 把存储键解析到本地根目录下的相对路径，写入前按规范化路径做防穿越校验；
 * 根目录不在启动时强校验，实际读写时再创建，避免空目录残留。
 */
@Component
public class LocalFileStorageAdapter implements FileStorageAdapter {
    @Resource
    private ChatFileProperties fileProperties;

    @Override
    public void put(String storageKey, InputStream content) throws IOException {
        Path target = resolve(storageKey);
        Files.createDirectories(target.getParent());
        Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public InputStream openStream(String storageKey) throws IOException {
        return Files.newInputStream(resolve(storageKey));
    }

    @Override
    public void delete(String storageKey) throws IOException {
        Files.deleteIfExists(resolve(storageKey));
    }

    @Override
    public boolean exists(String storageKey) throws IOException {
        return Files.exists(resolve(storageKey));
    }

    /**
     * 解析存储键为根目录下的绝对路径，防路径穿越
     */
    private Path resolve(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件存储键为空");
        }
        Path root = Path.of(resolveBaseDir()).toAbsolutePath().normalize();
        Path target = root.resolve(storageKey).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException(ApiCode.FORBIDDEN, "非法文件存储键");
        }
        return target;
    }

    /**
     * 解析配置根目录，占位符未被容器替换时按用户目录兜底
     */
    private String resolveBaseDir() {
        String baseDir = fileProperties.getLocalBaseDir();
        if (baseDir == null || baseDir.isBlank()) {
            return System.getProperty("user.home") + "/.agent-squad/files";
        }
        return baseDir.replace("${user.home}", System.getProperty("user.home"));
    }
}
