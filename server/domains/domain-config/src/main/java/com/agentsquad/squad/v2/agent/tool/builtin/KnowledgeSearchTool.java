package com.agentsquad.squad.v2.agent.tool.builtin;

import com.agentsquad.squad.v2.model.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.v2.service.KnowledgeSearchService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.List;

/**
 * 知识库检索工具
 * <p>
 * 把已索引的知识库切片作为只读工具暴露给模型，命中结果带文档名与切片定位，便于模型引用。
 */
public class KnowledgeSearchTool {
    public static final String NAME = "knowledge_search";

    private final KnowledgeSearchService searchService;

    public KnowledgeSearchTool(KnowledgeSearchService searchService) {
        this.searchService = searchService;
    }

    /**
     * 检索知识库
     */
    @Tool(name = NAME, description = "在知识库中做语义检索并融合关键词召回，返回与问题相关的文档片段。需要依据内部资料、文档或私有知识作答时使用。",
            readOnly = true)
    public String search(
            @ToolParam(name = "query", description = "检索关键词或问题短语") String query,
            @ToolParam(name = "knowledge_code", description = "可选：指定知识库编码，留空表示检索当前企业全部知识库",
                    required = false) String knowledgeCode,
            @ToolParam(name = "limit", description = "可选：返回条数，默认 5，最多 20", required = false) Integer limit) {
        if (query == null || query.isBlank()) {
            return "检索关键词不能为空";
        }
        int maxResults = limit == null ? 5 : Math.min(Math.max(1, limit), 20);
        List<KnowledgeSearchHitBO> hits = searchService.search(knowledgeCode, query, maxResults);
        if (hits.isEmpty()) {
            return "未检索到相关文档片段";
        }
        StringBuilder result = new StringBuilder("检索到 ").append(hits.size()).append(" 条相关片段：\n");
        for (int index = 0; index < hits.size(); index++) {
            KnowledgeSearchHitBO hit = hits.get(index);
            result.append("\n[").append(index + 1).append("] ")
                    .append(hit.getName() == null ? "未命名文档" : hit.getName())
                    .append("（切片 ").append(hit.getSegmentId()).append("）\n")
                    .append(hit.getContent()).append("\n");
        }
        return result.toString();
    }
}
