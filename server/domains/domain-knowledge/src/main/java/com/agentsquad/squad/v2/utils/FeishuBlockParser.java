package com.agentsquad.squad.v2.utils;

import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 飞书文档块解析工具
 * <p>
 * 将飞书 Docx Block 结构提取为可读文本并保留图片、附件与画板占位锚点，同时生成稳定的内容摘要指纹。
 */
public final class FeishuBlockParser {
    private static final List<String> HEADING_KEYS = List.of(
            "heading1", "heading2", "heading3", "heading4", "heading5",
            "heading6", "heading7", "heading8", "heading9"
    );

    private FeishuBlockParser() {
    }

    /**
     * 将文档块列表转换为结构化正文
     */
    public static String parseBlocksToText(List<JsonNode> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonNode block : blocks) {
            String line = extractBlockLine(block);
            if (!line.isBlank()) {
                if (!builder.isEmpty()) {
                    builder.append("\n\n");
                }
                builder.append(line);
            }
        }
        return builder.toString().trim();
    }

    /**
     * 计算正文内容的 SHA-256 指纹
     */
    public static String fingerprint(String content) {
        String normalized = content == null ? "" : content.trim();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("缺少 SHA-256 算法支持", exception);
        }
    }

    private static String extractBlockLine(JsonNode block) {
        if (block == null || block.isMissingNode() || block.isNull()) {
            return "";
        }
        for (int index = 0; index < HEADING_KEYS.size(); index++) {
            String key = HEADING_KEYS.get(index);
            if (block.has(key)) {
                String text = extractElementsText(block.path(key).path("elements"));
                if (!text.isBlank()) {
                    return "#".repeat(Math.min(index + 1, 6)) + " " + text;
                }
            }
        }
        if (block.has("text")) {
            return extractElementsText(block.path("text").path("elements"));
        }
        if (block.has("bullet")) {
            String text = extractElementsText(block.path("bullet").path("elements"));
            return text.isBlank() ? "" : "- " + text;
        }
        if (block.has("ordered")) {
            String text = extractElementsText(block.path("ordered").path("elements"));
            return text.isBlank() ? "" : "1. " + text;
        }
        if (block.has("todo")) {
            JsonNode todo = block.path("todo");
            String text = extractElementsText(todo.path("elements"));
            boolean done = todo.path("style").path("done").asBoolean(false);
            return text.isBlank() ? "" : (done ? "- [x] " : "- [ ] ") + text;
        }
        if (block.has("code")) {
            String text = extractElementsText(block.path("code").path("elements"));
            return text.isBlank() ? "" : "```\n" + text + "\n```";
        }
        if (block.has("quote")) {
            String text = extractElementsText(block.path("quote").path("elements"));
            return text.isBlank() ? "" : "> " + text;
        }
        return extractMediaOrSpecialBlock(block);
    }

    private static String extractMediaOrSpecialBlock(JsonNode block) {
        if (block.has("callout")) {
            return extractElementsText(block.path("callout").path("elements"));
        }
        if (block.has("image")) {
            String token = block.path("image").path("token").asText("");
            return token.isBlank() ? "[图片]" : "[图片: " + token + "]";
        }
        if (block.has("file")) {
            String name = block.path("file").path("name").asText("");
            String token = block.path("file").path("token").asText("");
            String label = !name.isBlank() ? name : token;
            return label.isBlank() ? "[附件]" : "[附件: " + label + "]";
        }
        if (block.has("board")) {
            String token = block.path("board").path("token").asText("");
            return token.isBlank() ? "[画板]" : "[画板: " + token + "]";
        }
        if (block.has("diagram")) {
            String token = block.path("diagram").path("token").asText("");
            return token.isBlank() ? "[流程图]" : "[流程图: " + token + "]";
        }
        if (block.has("sheet")) {
            String token = block.path("sheet").path("token").asText("");
            return token.isBlank() ? "[电子表格]" : "[电子表格: " + token + "]";
        }
        if (block.has("bitable")) {
            String token = block.path("bitable").path("token").asText("");
            return token.isBlank() ? "[多维表格]" : "[多维表格: " + token + "]";
        }
        return "";
    }

    private static String extractElementsText(JsonNode elements) {
        if (elements == null || !elements.isArray()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (JsonNode element : elements) {
            if (element.has("text_run")) {
                builder.append(element.path("text_run").path("content").asText(""));
            } else if (element.has("mention_doc")) {
                String title = element.path("mention_doc").path("title").asText("");
                if (!title.isBlank()) {
                    builder.append(title);
                }
            } else if (element.has("equation")) {
                builder.append(element.path("equation").path("content").asText(""));
            }
        }
        return builder.toString().trim();
    }
}
