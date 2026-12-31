package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.config.properties.SkillProperties;
import com.agentsquad.squad.file.FileStorageAdapter;
import com.agentsquad.squad.model.bo.SkillFrontmatterBO;
import com.agentsquad.squad.model.bo.SkillPackageBO;
import com.agentsquad.squad.utils.SkillFrontmatterParser;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 技能包解析与文档读取服务
 * <p>
 * 遵循 SKILL.md 技能包规范：原始 zip 统一通过 {@link FileStorageAdapter} 存取（不写服务器本地解压目录，不把文件塞进数据库），
 * 读取文档时从文件存储流式解压并做轻量有界内存缓存，便于无缝切换到 OSS / MinIO 等对象存储。
 */
@Slf4j
@Service
public class SkillPackageService {
    private static final String ENTRY_FILE = "SKILL.md";

    private static final String SKILL_NAME_PATTERN = "^[a-zA-Z0-9_-]+$";

    private static final int MAX_CACHED_VERSIONS = 64;

    private final Map<String, Map<String, String>> documentCache = Collections.synchronizedMap(
            new LinkedHashMap<>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Map<String, String>> eldest) {
                    return size() > MAX_CACHED_VERSIONS;
                }
            });

    @Resource
    private SkillProperties properties;

    @Resource
    private FileStorageAdapter fileStorage;

    /**
     * 解析技能压缩包
     */
    public SkillPackageBO parsePackage(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能包内容为空");
        }
        if (zipBytes.length > properties.getMaxPackageSize()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能包超过大小上限");
        }
        Map<String, byte[]> entries = unzip(zipBytes);
        String base = locateBase(entries);
        String entryFile = base + ENTRY_FILE;
        byte[] entryContent = entries.get(entryFile);
        if (entryContent == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能包缺少 SKILL.md 入口文档");
        }
        SkillFrontmatterBO frontmatter = SkillFrontmatterParser.parse(
                new String(entryContent, StandardCharsets.UTF_8));
        if (frontmatter.getName() == null || !frontmatter.getName().matches(SKILL_NAME_PATTERN)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "SKILL.md frontmatter 缺少合法的 name 字段");
        }
        SkillPackageBO result = new SkillPackageBO();
        result.setEntries(trimBase(entries, base));
        result.setEntryFile(ENTRY_FILE);
        result.setFrontmatter(frontmatter);
        result.setFileCount(result.getEntries().size());
        return result;
    }

    /**
     * 将技能压缩包写入统一文件存储，并预热内存文档缓存
     */
    public void putPackage(String storageKey, byte[] zipBytes, SkillPackageBO pkg) {
        try {
            fileStorage.put(storageKey, new ByteArrayInputStream(zipBytes));
            documentCache.put(storageKey, extractTextFiles(pkg));
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "技能包存储失败");
        }
    }

    /**
     * 从内存缓存淘汰指定存储键
     */
    public void evict(String storageKey) {
        if (storageKey != null && !storageKey.isBlank()) {
            documentCache.remove(storageKey);
        }
    }

    /**
     * 从统一文件存储读取技能文档：路径为空返回入口文档，目录前缀返回直接子项清单
     */
    public String readDocument(String storageKey, String relativePath, int maxChars) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包存储位置缺失");
        }
        Map<String, String> files = loadTextFiles(storageKey);
        String requested = relativePath == null || relativePath.isBlank()
                ? ENTRY_FILE
                : normalizeRelativePath(relativePath);
        String direct = files.get(requested);
        if (direct != null) {
            return direct.length() > maxChars ? direct.substring(0, maxChars) : direct;
        }
        String dirPrefix = requested.endsWith("/") ? requested : requested + "/";
        TreeSet<String> children = new TreeSet<>();
        for (String key : files.keySet()) {
            if (key.startsWith(dirPrefix)) {
                String rest = key.substring(dirPrefix.length());
                int slash = rest.indexOf('/');
                children.add(slash >= 0 ? rest.substring(0, slash + 1) : rest);
            }
        }
        if (!children.isEmpty()) {
            return List.copyOf(children).toString();
        }
        throw new BusinessException(ApiCode.NOT_FOUND, "技能文档不存在：" + requested);
    }

    /**
     * 读取技能包内全部文本文件（相对路径 -> UTF-8 文本），供 AgentScope 原生 AgentSkillRepository 装载
     */
    public Map<String, String> readAllTextFiles(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包存储位置缺失");
        }
        return loadTextFiles(storageKey);
    }

    private Map<String, String> loadTextFiles(String storageKey) {
        Map<String, String> cached = documentCache.get(storageKey);
        if (cached != null) {
            return cached;
        }
        try (InputStream stream = fileStorage.openStream(storageKey)) {
            byte[] zipBytes = stream.readAllBytes();
            Map<String, String> parsed = extractTextFiles(parsePackage(zipBytes));
            documentCache.put(storageKey, parsed);
            return parsed;
        } catch (IOException failure) {
            log.warn("读取技能包文件失败，storageKey={}", storageKey, failure);
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包文件不存在或读取失败");
        }
    }

    private Map<String, String> extractTextFiles(SkillPackageBO pkg) {
        Map<String, String> files = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : pkg.getEntries().entrySet()) {
            String path = normalizeRelativePath(entry.getKey());
            byte[] raw = entry.getValue();
            if (isBinaryContent(raw)) {
                continue;
            }
            files.put(path, new String(raw, StandardCharsets.UTF_8));
        }
        return Map.copyOf(files);
    }

    /**
     * 解压并拒绝越界路径
     */
    private Map<String, byte[]> unzip(byte[] zipBytes) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                if (name.startsWith("__MACOSX/") || name.endsWith("/.DS_Store") || ".DS_Store".equals(name)) {
                    continue;
                }
                if (name.contains("..") || name.startsWith("/")) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "技能包包含非法路径：" + name);
                }
                entries.put(name, input.readAllBytes());
            }
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能包不是合法的 zip 文件");
        }
        return entries;
    }

    /**
     * 定位包含 SKILL.md 的根目录前缀
     */
    private String locateBase(Map<String, byte[]> entries) {
        for (String name : entries.keySet()) {
            if (name.equals(ENTRY_FILE)) {
                return "";
            }
        }
        for (String name : entries.keySet()) {
            if (name.endsWith("/" + ENTRY_FILE) && name.indexOf('/') == name.lastIndexOf('/')) {
                return name.substring(0, name.lastIndexOf('/') + 1);
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "技能包缺少 SKILL.md 入口文档");
    }

    /**
     * 去掉根目录前缀，只保留包内相对路径
     */
    private Map<String, byte[]> trimBase(Map<String, byte[]> entries, String base) {
        Map<String, byte[]> trimmed = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String name = entry.getKey().startsWith(base)
                    ? entry.getKey().substring(base.length()) : entry.getKey();
            if (!name.isBlank()) {
                trimmed.put(name, entry.getValue());
            }
        }
        return trimmed;
    }

    private String normalizeRelativePath(String path) {
        String clean = path.trim().replace('\\', '/');
        while (clean.startsWith("./")) {
            clean = clean.substring(2);
        }
        if (clean.isEmpty() || clean.startsWith("/") || clean.contains("..")) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能文档路径非法");
        }
        return clean;
    }

    private boolean isBinaryContent(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        int limit = Math.min(bytes.length, 4096);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }
}
