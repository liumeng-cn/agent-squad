package com.agentsquad.squad.v2.utils;

import com.agentsquad.squad.v2.model.bo.SkillFrontmatterBO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SKILL.md 前置元数据解析
 * <p>
 * 仅支持扁平 key: value 与简单列表，不引入 YAML 依赖；解析结果与正文剥离供技能包安装与文档读取复用。
 */
public final class SkillFrontmatterParser {
    private static final String DELIMITER = "---";

    private SkillFrontmatterParser() {
    }

    /**
     * 解析 frontmatter 块
     */
    public static SkillFrontmatterBO parse(String markdown) {
        SkillFrontmatterBO frontmatter = new SkillFrontmatterBO();
        if (markdown == null) {
            return frontmatter;
        }
        List<String> lines = markdown.lines().toList();
        int index = skipBlank(lines, 0);
        if (index >= lines.size() || !DELIMITER.equals(lines.get(index).trim())) {
            return frontmatter;
        }
        frontmatter.setPresent(true);
        Map<String, String> values = readValues(lines, index + 1);
        frontmatter.setName(values.get("name"));
        frontmatter.setTitle(values.get("title"));
        frontmatter.setDescription(values.get("description"));
        frontmatter.setVersion(values.get("version"));
        frontmatter.setLicense(values.get("license"));
        frontmatter.setTags(values.get("tags"));
        return frontmatter;
    }

    /**
     * 去掉 frontmatter 块返回正文
     */
    public static String stripFrontmatter(String markdown) {
        if (markdown == null) {
            return "";
        }
        List<String> lines = markdown.lines().toList();
        int index = skipBlank(lines, 0);
        if (index >= lines.size() || !DELIMITER.equals(lines.get(index).trim())) {
            return markdown;
        }
        int start = -1;
        for (int cursor = index + 1; cursor < lines.size(); cursor++) {
            if (DELIMITER.equals(lines.get(cursor).trim())) {
                start = cursor + 1;
                break;
            }
        }
        if (start < 0) {
            return markdown;
        }
        List<String> body = new ArrayList<>(lines.subList(start, lines.size()));
        int bodyStart = skipBlank(body, 0);
        return String.join("\n", body.subList(bodyStart, body.size()));
    }

    /**
     * 读取扁平键值与简单列表
     */
    private static Map<String, String> readValues(List<String> lines, int from) {
        Map<String, String> values = new LinkedHashMap<>();
        String lastKey = null;
        for (int index = from; index < lines.size(); index++) {
            String trimmed = lines.get(index).trim();
            if (DELIMITER.equals(trimmed)) {
                break;
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if ((trimmed.startsWith("- ") || trimmed.startsWith("-\t")) && lastKey != null) {
                values.merge(lastKey, trimmed.substring(2).trim(), (old, add) -> old + "," + add);
                continue;
            }
            int separator = trimmed.indexOf(':');
            if (separator <= 0) {
                continue;
            }
            String key = trimmed.substring(0, separator).trim().toLowerCase();
            String value = stripQuotes(trimmed.substring(separator + 1).trim());
            if (value.startsWith("[") && value.endsWith("]")) {
                value = value.substring(1, value.length() - 1).replace("\"", "").replace("'", "").trim();
            }
            values.put(key, value);
            lastKey = key;
        }
        return values;
    }

    /**
     * 跳过空行
     */
    private static int skipBlank(List<String> lines, int from) {
        int index = from;
        while (index < lines.size() && lines.get(index).isBlank()) {
            index++;
        }
        return index;
    }

    /**
     * 去掉成对引号
     */
    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1).trim();
            }
        }
        return value;
    }
}
