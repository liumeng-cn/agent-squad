package com.agentsquad.squad.v2.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 飞书画板节点解析测试
 * <p>
 * 验证画板图形节点与连线关系还原为结构化 Markdown 流程说明。
 */
class FeishuWhiteboardParserTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parseToMarkdownExtractsNodesAndConnections() throws Exception {
        List<JsonNode> nodes = List.of(
                objectMapper.readTree("{\"id\":\"n1\",\"text\":{\"text\":\"粘贴飞书链接\"}}"),
                objectMapper.readTree("{\"id\":\"n2\",\"text\":{\"text\":\"权限预检\"}}"),
                objectMapper.readTree("{\"id\":\"n3\",\"text\":{\"text\":\"异步分页同步\"}}"),
                objectMapper.readTree("{\"id\":\"e1\",\"connector\":{\"start_object\":{\"id\":\"n1\"},\"end_object\":{\"id\":\"n2\"}}}"),
                objectMapper.readTree("{\"id\":\"e2\",\"text\":{\"text\":\"校验通过\"},\"connector\":{\"start_object\":{\"id\":\"n2\"},\"end_object\":{\"id\":\"n3\"}}}")
        );

        String markdown = FeishuWhiteboardParser.parseToMarkdown(nodes);

        assertTrue(markdown.contains("### 画板流程图解"));
        assertTrue(markdown.contains("粘贴飞书链接 -> 权限预检"));
        assertTrue(markdown.contains("权限预检 --(校验通过)--> 异步分页同步"));
    }
}
