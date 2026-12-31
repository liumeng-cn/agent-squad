package com.agentsquad.squad.agent.tool.builtin;

import com.agentsquad.squad.model.bo.AgentReleaseKnowledgeBO;
import com.agentsquad.squad.model.bo.KnowledgeOutlineDocBO;
import com.agentsquad.squad.model.vo.KnowledgeOutlineVO;
import com.agentsquad.squad.service.KnowledgeProgressiveService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.List;

/**
 * 知识库渐进式导航工具
 * <p>
 * 返回当前 Agent 获准访问知识库的入口页、业务全景页、本体页与主题摘要，便于先定位再下钻阅读。
 */
public final class ReleaseKnowledgeOutlineTool {
    public static final String NAME = "knowledge_outline";

    private final KnowledgeProgressiveService knowledgeProgressiveService;

    private final long tenantId;

    private final List<AgentReleaseKnowledgeBO> scopes;

    public ReleaseKnowledgeOutlineTool(KnowledgeProgressiveService knowledgeProgressiveService, long tenantId,
                                       List<AgentReleaseKnowledgeBO> scopes) {
        this.knowledgeProgressiveService = knowledgeProgressiveService;
        this.tenantId = tenantId;
        this.scopes = List.copyOf(scopes);
    }

    /**
     * 获取知识库导航大纲
     */
    @Tool(name = NAME, description = "查看关联知识库的渐进式导航大纲（入口页、业务全景、实体本体与各主题摘要），适合在回答跨模块问题前先建立全局地图", readOnly = true)
    public String outline(@ToolParam(name = "knowledge_code", description = "可选知识库编码", required = false) String knowledgeCode) {
        List<AgentReleaseKnowledgeBO> matched = scopes.stream()
                .filter(scope -> knowledgeCode == null || knowledgeCode.isBlank()
                        || knowledgeCode.trim().equals(scope.getKnowledgeCode()))
                .toList();
        if (matched.isEmpty()) {
            return "未找到匹配的关联知识库";
        }
        long scopeTenantId = matched.get(0).getTenantId() != null ? matched.get(0).getTenantId() : tenantId;
        List<Long> knowledgeIds = matched.stream().map(AgentReleaseKnowledgeBO::getKnowledgeId).distinct().toList();
        KnowledgeOutlineVO view = knowledgeProgressiveService.getOutline(scopeTenantId, knowledgeIds);
        StringBuilder result = new StringBuilder();
        appendSection(result, "入口导航", view.getIndexDocs());
        appendSection(result, "业务全景", view.getOverviewDocs());
        appendSection(result, "实体本体", view.getOntologyDocs());
        appendSection(result, "主题汇总", view.getTopicDocs());
        if (!view.getRoleCounts().isEmpty()) {
            result.append("\n[文档分布] ").append(view.getRoleCounts()).append("\n");
        }
        if (result.isEmpty()) {
            return "关联知识库暂无导航大纲，请直接使用 knowledge_search 检索";
        }
        result.append("\n提示：可使用 knowledge_read_doc(doc_id=...) 按需读取全文或指定小节。");
        return result.toString();
    }

    private void appendSection(StringBuilder target, String label, List<KnowledgeOutlineDocBO> docs) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        target.append("\n## ").append(label).append("\n");
        for (KnowledgeOutlineDocBO doc : docs) {
            target.append("- [docId=").append(doc.getDocId()).append("] ")
                    .append(doc.getName());
            if (doc.getSummary() != null && !doc.getSummary().isBlank()) {
                target.append("：").append(doc.getSummary());
            }
            target.append("\n");
        }
    }
}
