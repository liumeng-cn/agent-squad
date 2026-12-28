package com.agentsquad.squad.v2.utils;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 知识库结构化切片测试
 * <p>
 * 验证标题层级面包屑注入、代码块与表格完整保护以及超长段落切分。
 */
class KnowledgeChunkerTest {
    @Test
    void chunkPreservesCodeAndTableAndInjectsBreadcrumb() {
        String content = "# 架构说明\n\n"
                + "## 核心流程\n\n"
                + "系统按租户隔离处理任务。\n\n"
                + "| 阶段 | 说明 |\n| --- | --- |\n| DISCOVER | 发现节点 |\n| INDEX | 提交索引 |\n\n"
                + "```\nSELECT * FROM squad.sq_knowledge;\n```\n\n"
                + "## 故障恢复\n\n"
                + "超时后按游标断点续跑。";

        List<String> chunks = KnowledgeChunker.chunk(content, "研发手册 > 知识库设计", 260, 40);

        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).startsWith("【路径：研发手册 > 知识库设计 > 架构说明 > 核心流程】"));
        assertTrue(chunks.get(0).contains("| DISCOVER | 发现节点 |"));
        assertTrue(chunks.get(0).contains("SELECT * FROM squad.sq_knowledge;"));
        assertTrue(chunks.get(1).startsWith("【路径：研发手册 > 知识库设计 > 架构说明 > 故障恢复】"));
        assertTrue(chunks.get(1).contains("超时后按游标断点续跑"));
    }
}
