package com.agentsquad.squad.v2.utils;

import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 飞书文档块解析工具
 * <p>
 * 将飞书 Docx Block 树提取为结构化 Markdown 正文，完整还原表格、标题层级与代码块，
 * 同时保留图片、附件与画板占位锚点并生成稳定的内容摘要指纹。
 */
public final class FeishuBlockParser {
    private static final List<String> HEADING_KEYS = List.of(
            "heading1", "heading2", "heading3", "heading4", "heading5",
            "heading6", "heading7", "heading8", "heading9"
    );

    private FeishuBlockParser() {
    }

    /**
     * 将文档块列表转换为结构化 Markdown 正文
     */
    public static String parseBlocksToText(List<JsonNode> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return "";
        }
        Map<String, JsonNode> blockById = new LinkedHashMap<>();
        for (JsonNode block : blocks) {
            String blockId = block == null ? "" : block.path("block_id").asText("");
            if (!blockId.isBlank()) {
                blockById.put(blockId, block);
            }
        }
        Set<String> consumedIds = new HashSet<>();
        markCompositeChildrenConsumed(blocks, blockById, consumedIds);

        StringBuilder builder = new StringBuilder();
        for (JsonNode block : blocks) {
            if (block == null || block.isMissingNode() || block.isNull()) {
                continue;
            }
            String blockId = block.path("block_id").asText("");
            if (!blockId.isBlank() && consumedIds.contains(blockId)) {
                continue;
            }
            String section = extractBlockSection(block, blockById);
            if (!section.isBlank()) {
                if (!builder.isEmpty()) {
                    builder.append("\n\n");
                }
                builder.append(section);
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

    private static void markCompositeChildrenConsumed(List<JsonNode> blocks, Map<String, JsonNode> blockById,
                                                      Set<String> consumedIds) {
        for (JsonNode block : blocks) {
            if (block == null) {
                continue;
            }
            if (block.has("table")) {
                JsonNode cells = block.path("table").path("cells");
                if (cells.isArray()) {
                    for (JsonNode cellIdNode : cells) {
                        markSubtreeConsumed(cellIdNode.asText(""), blockById, consumedIds);
                    }
                }
            }
        }
    }

    private static void markSubtreeConsumed(String blockId, Map<String, JsonNode> blockById,
                                            Set<String> consumedIds) {
        if (blockId == null || blockId.isBlank() || !consumedIds.add(blockId)) {
            return;
        }
        JsonNode node = blockById.get(blockId);
        if (node == null) {
            return;
        }
        JsonNode children = node.path("children");
        if (children.isArray()) {
            for (JsonNode childId : children) {
                markSubtreeConsumed(childId.asText(""), blockById, consumedIds);
            }
        }
    }

    private static String extractBlockSection(JsonNode block, Map<String, JsonNode> blockById) {
        if (block.has("table")) {
            return extractTableMarkdown(block.path("table"), blockById);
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

    private static String extractTableMarkdown(JsonNode table, Map<String, JsonNode> blockById) {
        int rows = table.path("property").path("row_size").asInt(0);
        int cols = table.path("property").path("column_size").asInt(0);
        JsonNode cells = table.path("cells");
        if (rows <= 0 || cols <= 0 || !cells.isArray() || cells.isEmpty()) {
            return "";
        }
        List<String> values = new ArrayList<>();
        for (JsonNode cellIdNode : cells) {
            String cellText = extractCellText(cellIdNode.asText(""), blockById)
                    .replace("|", "\\|")
                    .replace("\n", " ");
            values.add(cellText.trim());
        }
        StringBuilder markdown = new StringBuilder();
        for (int row = 0; row < rows; row++) {
            markdown.append("|");
            for (int col = 0; col < cols; col++) {
                int idx = row * cols + col;
                String cell = idx < values.size() ? values.get(idx) : "";
                markdown.append(" ").append(cell).append(" |");
            }
            if (row == 0) {
                markdown.append("\n|");
                for (int col = 0; col < cols; col++) {
                    markdown.append(" --- |");
                }
            }
            if (row < rows - 1) {
                markdown.append("\n");
            }
        }
        return markdown.toString();
    }

    private static String extractCellText(String cellBlockId, Map<String, JsonNode> blockById) {
        JsonNode cellBlock = blockById.get(cellBlockId);
        if (cellBlock == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        JsonNode children = cellBlock.path("children");
        if (children.isArray()) {
            for (JsonNode childId : children) {
                JsonNode child = blockById.get(childId.asText(""));
                if (child != null) {
                    String text = extractBlockSection(child, blockById);
                    if (!text.isBlank()) {
                        parts.add(text);
                    }
                }
            }
        }
        return String.join(" ", parts);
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
