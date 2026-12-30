package com.agentsquad.squad.utils;

import com.agentsquad.squad.enums.KnowledgeDocRole;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 知识库 Markdown 工具与 OCR 剥离测试
 */
class KnowledgeMarkdownUtilsTest {
    @Test
    void shouldExtractDetailSummaryFromHowToUnderstandSection() {
        String md = """
                # 【C270.8】车辆经营-入库交付归档 PRD

                [首页](../00-index.md) · [主题](../02-topics/14.md)

                ## 如何理解

                全款和金融都在全部审核通过后按车拆子单。

                ## 原文转写

                这里是正文。
                """;
        String summary = KnowledgeMarkdownUtils.extractSummary(md, KnowledgeDocRole.DETAIL);
        assertEquals("全款和金融都在全部审核通过后按车拆子单。", summary);
    }

    @Test
    void shouldExtractTopicSummarySkippingNavigationLine() {
        String md = """
                # 11、订单管理

                [首页](../00-index.md) · [跨域关系](../04-relations/ontology.md)

                进度卡按阶段聚合业务节点与审批记录。订单取消保留原节点。

                ## 按需求查规则
                """;
        String summary = KnowledgeMarkdownUtils.extractSummary(md, KnowledgeDocRole.TOPIC);
        assertEquals("进度卡按阶段聚合业务节点与审批记录。订单取消保留原节点。", summary);
    }

    @Test
    void shouldListHeadingsAndExtractSection() {
        String md = """
                # 标题一
                ## 章节 A
                内容 A
                ### 子节 A1
                内容 A1
                ## 章节 B
                内容 B
                """;
        List<String> headings = KnowledgeMarkdownUtils.listHeadings(md);
        assertEquals(List.of("# 标题一", "## 章节 A", "### 子节 A1", "## 章节 B"), headings);
        String section = KnowledgeMarkdownUtils.extractSection(md, "章节 A");
        assertTrue(section.contains("内容 A"));
        assertTrue(section.contains("内容 A1"));
        assertFalse(section.contains("内容 B"));
    }

    @Test
    void shouldStripOcrDetailsBlocks() {
        String md = """
                ### 图 1

                这是业务流程图说明。

                <details><summary>识别文字 · 仅供检索</summary>

                富 \\直宜宣国 // 噪点

                </details>

                ### 图 2

                第二张图说明。
                """;
        String cleaned = KnowledgeChunker.stripOcrDetails(md);
        assertTrue(cleaned.contains("这是业务流程图说明。"));
        assertTrue(cleaned.contains("第二张图说明。"));
        assertFalse(cleaned.contains("直宜宣国"));
        assertFalse(cleaned.contains("<details>"));
    }
}
