package com.agentsquad.squad.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 知识库结构化切片工具
 * <p>
 * 按 Markdown 标题层级切分章节，保护代码块与表格不被拦腰截断，并为每条切片注入路径面包屑上下文。
 */
public final class KnowledgeChunker {
    private static final Pattern OCR_DETAILS_PATTERN = Pattern.compile(
            "<details>\\s*<summary>\\s*识别文字[^<]*</summary>[\\s\\S]*?</details>",
            Pattern.CASE_INSENSITIVE
    );

    private KnowledgeChunker() {
    }

    /**
     * 剥离图文对照文档中的 OCR 识别文字折叠块
     * <p>
     * 仅剔除低信噪比 OCR 段落，保留图说正文与其他 Markdown 内容。
     */
    public static String stripOcrDetails(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        return OCR_DETAILS_PATTERN.matcher(content).replaceAll("").replaceAll("\\n{3,}", "\n\n").trim();
    }

    /**
     * 按结构边界切分正文并附加路径面包屑
     */
    public static List<String> chunk(String content, String docBreadcrumb, int chunkSize, int chunkOverlap) {
        List<String> result = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return result;
        }
        int safeSize = Math.max(160, chunkSize);
        int safeOverlap = Math.min(Math.max(0, chunkOverlap), safeSize / 2);
        List<String> units = splitIntoAtomicUnits(content);
        List<String> headingStack = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        String activePrefix = formatBreadcrumb(docBreadcrumb, headingStack);

        for (String unit : units) {
            int headingLevel = detectHeadingLevel(unit);
            if (headingLevel > 0) {
                flushBuffer(result, activePrefix, buffer);
                updateHeadingStack(headingStack, headingLevel, unit.substring(headingLevel).trim());
                activePrefix = formatBreadcrumb(docBreadcrumb, headingStack);
                continue;
            }
            if (unit.length() > safeSize && !isAtomicBlock(unit)) {
                flushBuffer(result, activePrefix, buffer);
                for (String piece : splitLongParagraph(unit, safeSize, safeOverlap)) {
                    result.add(prependPrefix(activePrefix, piece));
                }
                continue;
            }
            if (!buffer.isEmpty() && buffer.length() + unit.length() + 2 > safeSize) {
                flushBuffer(result, activePrefix, buffer);
            }
            if (!buffer.isEmpty()) {
                buffer.append("\n\n");
            }
            buffer.append(unit);
        }
        flushBuffer(result, activePrefix, buffer);
        return result;
    }

    private static List<String> splitIntoAtomicUnits(String content) {
        List<String> units = new ArrayList<>();
        String[] lines = content.replace("\r\n", "\n").split("\n");
        StringBuilder current = new StringBuilder();
        boolean inCodeFence = false;
        boolean inTable = false;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                if (!inCodeFence) {
                    flushUnit(units, current);
                    inTable = false;
                    inCodeFence = true;
                    current.append(line);
                } else {
                    current.append("\n").append(line);
                    flushUnit(units, current);
                    inCodeFence = false;
                }
                continue;
            }
            if (inCodeFence) {
                current.append("\n").append(line);
                continue;
            }
            if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
                if (!inTable) {
                    flushUnit(units, current);
                    inTable = true;
                } else {
                    current.append("\n");
                }
                current.append(line);
                continue;
            }
            if (inTable) {
                flushUnit(units, current);
                inTable = false;
            }
            if (trimmed.isEmpty()) {
                flushUnit(units, current);
                continue;
            }
            if (detectHeadingLevel(trimmed) > 0) {
                flushUnit(units, current);
                units.add(trimmed);
                continue;
            }
            if (!current.isEmpty()) {
                current.append("\n");
            }
            current.append(line);
        }
        flushUnit(units, current);
        return units;
    }

    private static void flushUnit(List<String> units, StringBuilder current) {
        String text = current.toString().trim();
        if (!text.isEmpty()) {
            units.add(text);
        }
        current.setLength(0);
    }

    private static void flushBuffer(List<String> result, String prefix, StringBuilder buffer) {
        String body = buffer.toString().trim();
        if (!body.isEmpty()) {
            result.add(prependPrefix(prefix, body));
        }
        buffer.setLength(0);
    }

    private static int detectHeadingLevel(String text) {
        int level = 0;
        while (level < text.length() && level < 6 && text.charAt(level) == '#') {
            level++;
        }
        if (level > 0 && level < text.length() && text.charAt(level) == ' ') {
            return level;
        }
        return 0;
    }

    private static void updateHeadingStack(List<String> stack, int level, String title) {
        while (stack.size() >= level) {
            stack.remove(stack.size() - 1);
        }
        if (!title.isBlank()) {
            stack.add(title);
        }
    }

    private static boolean isAtomicBlock(String unit) {
        String trimmed = unit.trim();
        return trimmed.startsWith("```") || (trimmed.startsWith("|") && trimmed.endsWith("|"));
    }

    private static List<String> splitLongParagraph(String text, int size, int overlap) {
        List<String> pieces = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + size, text.length());
            pieces.add(text.substring(start, end).trim());
            if (end == text.length()) {
                break;
            }
            start = Math.max(start + 1, end - overlap);
        }
        return pieces;
    }

    private static String formatBreadcrumb(String docBreadcrumb, List<String> headingStack) {
        List<String> parts = new ArrayList<>();
        if (docBreadcrumb != null && !docBreadcrumb.isBlank()) {
            parts.add(docBreadcrumb.trim());
        }
        for (String heading : headingStack) {
            if (!heading.isBlank()) {
                parts.add(heading.trim());
            }
        }
        return parts.isEmpty() ? "" : "【路径：" + String.join(" > ", parts) + "】";
    }

    private static String prependPrefix(String prefix, String body) {
        return prefix.isBlank() ? body : prefix + "\n" + body;
    }
}
