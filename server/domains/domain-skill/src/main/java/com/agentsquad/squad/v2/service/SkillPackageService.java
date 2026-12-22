package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.SkillFrontmatterBO;
import com.agentsquad.squad.v2.model.bo.SkillPackageBO;
import com.agentsquad.squad.v2.config.properties.SkillProperties;
import com.agentsquad.squad.v2.file.FileStorageAdapter;
import com.agentsquad.squad.v2.utils.SkillFrontmatterParser;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 技能包管理
 * <p>
 * 借鉴 SKILL.md 技能包规范：解压、定位入口文档、解析 frontmatter、把包内容落到技能工作区，
 * 并对外提供安全的文档读取；原始压缩包复用平台文件存储适配器。
 */
@Slf4j
@Service
public class SkillPackageService {
    private static final String ENTRY_FILE = "SKILL.md";

    private static final String SKILL_NAME_PATTERN = "^[a-zA-Z0-9_-]+$";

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
     * 保存原始技能包
     */
    public void putPackage(String storageKey, byte[] zipBytes) {
        try {
            fileStorage.put(storageKey, new ByteArrayInputStream(zipBytes));
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "技能包存储失败");
        }
    }

    /**
     * 把包内容落到技能工作区并返回相对路径
     */
    public String materialize(long tenantId, long skillId, int versionNo, SkillPackageBO pkg) {
        String relative = tenantId + "/" + skillId + "/" + versionNo;
        Path root = workspaceRoot().resolve(relative).normalize();
        try {
            Files.createDirectories(root);
            for (Map.Entry<String, byte[]> entry : pkg.getEntries().entrySet()) {
                Path target = root.resolve(entry.getKey()).normalize();
                if (!target.startsWith(root)) {
                    throw new BusinessException(ApiCode.BAD_REQUEST, "技能包包含非法路径：" + entry.getKey());
                }
                Files.createDirectories(target.getParent());
                Files.write(target, entry.getValue());
            }
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "技能工作区落盘失败");
        }
        log.info("技能包已落盘，skillId={}，versionNo={}，files={}", skillId, versionNo, pkg.getFileCount());
        return relative;
    }

    /**
     * 读取技能文档，路径为空返回入口文档，目录返回文件清单
     */
    public String readDocument(String localPath, String relativePath, int maxChars) {
        Path root = workspaceRoot().resolve(localPath).normalize();
        String requested = relativePath == null || relativePath.isBlank() ? ENTRY_FILE : relativePath.trim();
        Path target = root.resolve(requested).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能文档路径非法");
        }
        if (!Files.exists(target)) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能文档不存在");
        }
        try {
            if (Files.isDirectory(target)) {
                return Files.list(target).map(path -> path.getFileName().toString()).sorted().toList().toString();
            }
            String content = Files.readString(target, StandardCharsets.UTF_8);
            return content.length() > maxChars ? content.substring(0, maxChars) : content;
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.INTERNAL_ERROR, "技能文档读取失败");
        }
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

    /**
     * 技能工作区根目录
     */
    private Path workspaceRoot() {
        return Path.of(properties.getWorkspaceDir().replace("${user.home}", System.getProperty("user.home")));
    }
}
