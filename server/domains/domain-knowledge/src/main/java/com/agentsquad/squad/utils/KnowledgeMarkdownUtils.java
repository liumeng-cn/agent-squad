package com.agentsquad.squad.utils;

import com.agentsquad.squad.enums.KnowledgeDocRole;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 知识库 Markdown 摘要与章节提取工具
 * <p>
 * 纯内存静态工具，负责提取渐进式披露摘要、标题大纲、指定小节与内容指纹。
 */
public final class KnowledgeMarkdownUtils {
    private static final int DEFAULT_SUMMARY_LIMIT = 400;

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");

    private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)]\\([^)]+\\)");

    private KnowledgeMarkdownUtils() {
    }

    /**
     * 计算文本 SHA-256 指纹
     */
    public static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("缺少 SHA-256 摘要算法", failure);
        }
    }

    /**
     * 提取文档一级标题，无标题时返回备用名称
     */
    public static String extractTitle(String markdown, String fallback) {
        if (markdown != null) {
            String[] lines = markdown.replace("\r\n", "\n").split("\n");
            for (String line : lines) {
                String trimmed = line.trim();
                if (trimmed.startsWith("# ")) {
                    String title = trimmed.substring(2).trim();
                    if (!title.isEmpty()) {
                        return truncate(title, 240);
                    }
                }
            }
        }
        return truncate(fallback == null ? "" : fallback.trim(), 240);
    }

    /**
     * 提取适合渐进式披露的精炼摘要
     */
    public static String extractSummary(String markdown, KnowledgeDocRole role) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        if (role == KnowledgeDocRole.DETAIL) {
            String understood = extractSection(markdown, "如何理解");
            if (!understood.isBlank()) {
                return cleanSummary(removeFirstHeading(understood));
            }
        }
        String[] lines = markdown.replace("\r\n", "\n").split("\n");
        StringBuilder paragraph = new StringBuilder();
        boolean inCodeFence = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence;
                continue;
            }
            if (inCodeFence) {
                continue;
            }
            if (trimmed.isEmpty()) {
                if (!paragraph.isEmpty()) {
                    break;
                }
                continue;
            }
            if (trimmed.startsWith("#") || trimmed.startsWith("|") || trimmed.startsWith("![")) {
                if (!paragraph.isEmpty()) {
                    break;
                }
                continue;
            }
            if (isNavigationLine(trimmed)) {
                continue;
            }
            if (!paragraph.isEmpty()) {
                paragraph.append(" ");
            }
            paragraph.append(trimmed);
            if (paragraph.length() >= DEFAULT_SUMMARY_LIMIT) {
                break;
            }
        }
        return cleanSummary(paragraph.toString());
    }

    /**
     * 提取文档 Markdown 标题大纲
     */
    public static List<String> listHeadings(String markdown) {
        List<String> headings = new ArrayList<>();
        if (markdown == null || markdown.isBlank()) {
            return headings;
        }
        String[] lines = markdown.replace("\r\n", "\n").split("\n");
        boolean inCodeFence = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence;
                continue;
            }
            if (inCodeFence) {
                continue;
            }
            Matcher matcher = HEADING_PATTERN.matcher(trimmed);
            if (matcher.matches()) {
                headings.add(matcher.group(1) + " " + matcher.group(2).trim());
            }
        }
        return headings;
    }

    /**
     * 按标题关键词提取对应小节正文
     */
    public static String extractSection(String markdown, String headingKeyword) {
        if (markdown == null || markdown.isBlank() || headingKeyword == null || headingKeyword.isBlank()) {
            return "";
        }
        String target = headingKeyword.trim().toLowerCase();
        String[] lines = markdown.replace("\r\n", "\n").split("\n");
        StringBuilder section = new StringBuilder();
        int matchedLevel = 0;
        boolean inCodeFence = false;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence;
            }
            if (!inCodeFence) {
                Matcher matcher = HEADING_PATTERN.matcher(trimmed);
                if (matcher.matches()) {
                    int level = matcher.group(1).length();
                    String title = matcher.group(2).trim();
                    if (matchedLevel == 0) {
                        if (title.toLowerCase().contains(target)) {
                            matchedLevel = level;
                            section.append(line).append("\n");
                        }
                        continue;
                    }
                    if (level <= matchedLevel) {
                        break;
                    }
                }
            }
            if (matchedLevel > 0) {
                section.append(line).append("\n");
            }
        }
        return section.toString().trim();
    }

    private static boolean isNavigationLine(String line) {
        String stripped = MARKDOWN_LINK_PATTERN.matcher(line).replaceAll("")
                .replace("·", "")
                .replace(" ", "")
                .trim();
        return stripped.isEmpty();
    }

    private static String removeFirstHeading(String section) {
        String[] lines = section.split("\n", 2);
        if (lines.length == 2 && lines[0].trim().startsWith("#")) {
            return lines[1].trim();
        }
        return section.trim();
    }

    private static String cleanSummary(String raw) {
        String noLinks = MARKDOWN_LINK_PATTERN.matcher(raw).replaceAll("$1");
        String normalized = noLinks.replaceAll("\\s+", " ").trim();
        return truncate(normalized, DEFAULT_SUMMARY_LIMIT);
    }

    private static String truncate(String text, int maxLen) {
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen).trim() + "...";
    }
}
