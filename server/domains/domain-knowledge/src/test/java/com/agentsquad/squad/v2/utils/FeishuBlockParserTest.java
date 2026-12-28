package com.agentsquad.squad.v2.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 飞书文档块解析测试
 * <p>
 * 验证常见块结构提取、媒体占位保留与内容摘要指纹稳定性。
 */
class FeishuBlockParserTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parseBlocksToTextExtractsHeadingsTextListsAndMediaPlaceholders() throws Exception {
        List<JsonNode> blocks = List.of(
                objectMapper.readTree("{\"heading1\":{\"elements\":[{\"text_run\":{\"content\":\"知识库规范\"}}]}}"),
                objectMapper.readTree("{\"text\":{\"elements\":[{\"text_run\":{\"content\":\"支持飞书页面树导入\"}}]}}"),
                objectMapper.readTree("{\"bullet\":{\"elements\":[{\"text_run\":{\"content\":\"单页与子树范围\"}}]}}"),
                objectMapper.readTree("{\"todo\":{\"style\":{\"done\":true},\"elements\":[{\"text_run\":{\"content\":\"完成索引\"}}]}}"),
                objectMapper.readTree("{\"code\":{\"elements\":[{\"text_run\":{\"content\":\"SELECT 1\"}}]}}"),
                objectMapper.readTree("{\"image\":{\"token\":\"img_token_1\"}}"),
                objectMapper.readTree("{\"board\":{\"token\":\"board_token_2\"}}")
        );

        String parsed = FeishuBlockParser.parseBlocksToText(blocks);

        assertTrue(parsed.contains("# 知识库规范"));
        assertTrue(parsed.contains("支持飞书页面树导入"));
        assertTrue(parsed.contains("- 单页与子树范围"));
        assertTrue(parsed.contains("- [x] 完成索引"));
        assertTrue(parsed.contains("```\nSELECT 1\n```"));
        assertTrue(parsed.contains("[图片: img_token_1]"));
        assertTrue(parsed.contains("[画板: board_token_2]"));
    }

    @Test
    void fingerprintIsDeterministicAndSensitiveToChanges() {
        String first = FeishuBlockParser.fingerprint("  第一段内容  ");
        String second = FeishuBlockParser.fingerprint("第一段内容");
        String changed = FeishuBlockParser.fingerprint("第二段内容");

        assertEquals(64, first.length());
        assertEquals(first, second);
        assertNotEquals(first, changed);
    }
}
