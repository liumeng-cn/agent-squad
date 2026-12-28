package com.agentsquad.squad.v2.utils;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 飞书画板节点解析工具
 * <p>
 * 将飞书画板节点与连线 JSON 结构还原为可读的 Markdown 流程图说明，供知识库切片与向量化使用。
 */
public final class FeishuWhiteboardParser {
    private FeishuWhiteboardParser() {
    }

    /**
     * 将画板节点列表转换为结构化流程说明
     */
    public static String parseToMarkdown(List<JsonNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return "";
        }
        Map<String, String> labelById = new LinkedHashMap<>();
        List<String> items = new ArrayList<>();
        List<String> edges = new ArrayList<>();

        for (JsonNode node : nodes) {
            if (node == null || node.isNull()) {
                continue;
            }
            String id = node.path("id").asText("");
            String text = extractNodeText(node);
            if (!id.isBlank() && !text.isBlank()) {
                labelById.put(id, text);
            }
            if (!text.isBlank() && !node.has("connector")) {
                items.add(text);
            }
        }

        for (JsonNode node : nodes) {
            if (node == null || !node.has("connector")) {
                continue;
            }
            JsonNode connector = node.path("connector");
            String startId = connector.path("start_object").path("id").asText("");
            String endId = connector.path("end_object").path("id").asText("");
            String from = labelById.getOrDefault(startId, startId);
            String to = labelById.getOrDefault(endId, endId);
            if (!from.isBlank() && !to.isBlank()) {
                String edgeLabel = extractNodeText(node);
                String edge = edgeLabel.isBlank()
                        ? from + " -> " + to
                        : from + " --(" + edgeLabel + ")--> " + to;
                edges.add(edge);
            }
        }

        if (items.isEmpty() && edges.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder("### 画板流程图解");
        if (!items.isEmpty()) {
            builder.append("\n- 节点内容：");
            builder.append(String.join("；", items));
        }
        if (!edges.isEmpty()) {
            builder.append("\n- 流程流转：\n");
            for (String edge : edges) {
                builder.append("  - ").append(edge).append("\n");
            }
        }
        return builder.toString().trim();
    }

    private static String extractNodeText(JsonNode node) {
        String direct = node.path("text").path("text").asText("").trim();
        if (!direct.isBlank()) {
            return direct.replaceAll("\\s+", " ");
        }
        String sticky = node.path("sticky_note").path("text").path("text").asText("").trim();
        if (!sticky.isBlank()) {
            return sticky.replaceAll("\\s+", " ");
        }
        String shape = node.path("composite_shape").path("text").path("text").asText("").trim();
        return shape.replaceAll("\\s+", " ");
    }
}
