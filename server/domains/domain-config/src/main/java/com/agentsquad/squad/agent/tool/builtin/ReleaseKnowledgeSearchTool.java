package com.agentsquad.squad.agent.tool.builtin;

import com.agentsquad.squad.model.bo.AgentReleaseKnowledgeBO;
import com.agentsquad.squad.model.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.model.po.KnowledgePO;
import com.agentsquad.squad.service.KnowledgeSearchService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 发布范围知识检索
 * <p>
 * 限定当前Agent在发布快照中获准使用的知识库，禁止扩大到租户全部知识。
 */
public final class ReleaseKnowledgeSearchTool {
    private final KnowledgeSearchService knowledgeSearchService;
    private final long tenantId;
    private final List<AgentReleaseKnowledgeBO> scopes;

    public ReleaseKnowledgeSearchTool(KnowledgeSearchService knowledgeSearchService, long tenantId,
                                      List<AgentReleaseKnowledgeBO> scopes) {
        this.knowledgeSearchService = knowledgeSearchService;
        this.tenantId = tenantId;
        this.scopes = List.copyOf(scopes);
    }

    /**
     * 检索关联知识
     */
    @Tool(name = "knowledge_search", description = "检索当前Agent发布时关联的知识库，返回可引用的文档片段", readOnly = true)
    public String search(@ToolParam(name = "query", description = "业务问题") String query,
                         @ToolParam(name = "knowledge_code", description = "可选知识库编码", required = false) String knowledgeCode,
                         @ToolParam(name = "limit", description = "返回条数，最多20", required = false) Integer limit) {
        if (query == null || query.isBlank()) {
            return "检索问题不能为空";
        }
        int count = limit == null ? 5 : Math.max(1, Math.min(20, limit));
        List<KnowledgeSearchHitBO> hits = new ArrayList<>();
        for (AgentReleaseKnowledgeBO scope : scopes) {
            if (knowledgeCode != null && !knowledgeCode.isBlank()
                    && !knowledgeCode.trim().equals(scope.getKnowledgeCode())) {
                continue;
            }
            KnowledgePO knowledge = new KnowledgePO();
            knowledge.setKnowledgeId(scope.getKnowledgeId());
            knowledge.setEmbeddingModelId(scope.getEmbeddingModelId());
            knowledge.setMaxResults(scope.getMaxResults());
            knowledge.setMinScore(scope.getMinScore());
            int scopeLimit = scope.getMaxResults() == null ? count : Math.min(count, scope.getMaxResults());
            long scopeTenantId = scope.getTenantId() != null ? scope.getTenantId() : tenantId;
            hits.addAll(knowledgeSearchService.searchConfigured(scopeTenantId, knowledge, query, scopeLimit));
        }
        hits.sort(Comparator.comparingDouble(KnowledgeSearchHitBO::getScore).reversed());
        if (hits.isEmpty()) {
            return "关联知识库中未检索到相关片段";
        }
        StringBuilder result = new StringBuilder();
        for (KnowledgeSearchHitBO hit : hits.stream().limit(count).toList()) {
            result.append("[docId=").append(hit.getDocId());
            if (hit.getDocRole() != null && !hit.getDocRole().isBlank()) {
                result.append(" role=").append(hit.getDocRole());
            }
            result.append(" 文档 ").append(hit.getName()).append(" 切片 ")
                    .append(hit.getSegmentId()).append("]\n").append(hit.getContent()).append("\n");
        }
        result.append("\n提示：如需完整上下文，可调用 knowledge_read_doc(doc_id=...) 按需读取全文或指定小节。");
        return result.toString();
    }
}
