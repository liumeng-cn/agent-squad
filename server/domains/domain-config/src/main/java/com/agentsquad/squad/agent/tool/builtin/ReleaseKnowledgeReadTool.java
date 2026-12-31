package com.agentsquad.squad.agent.tool.builtin;

import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.model.bo.AgentReleaseKnowledgeBO;
import com.agentsquad.squad.model.bo.KnowledgeDocReadBO;
import com.agentsquad.squad.service.KnowledgeProgressiveService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.List;

/**
 * 知识库按需读取工具
 * <p>
 * 按 doc_id 或 source_key 读取指定小节或分页正文，严格校验发布快照授权的知识库范围。
 */
public final class ReleaseKnowledgeReadTool {
    public static final String NAME = "knowledge_read_doc";

    private final KnowledgeProgressiveService knowledgeProgressiveService;

    private final long tenantId;

    private final List<Long> allowedKnowledgeIds;

    public ReleaseKnowledgeReadTool(KnowledgeProgressiveService knowledgeProgressiveService, long tenantId,
                                    List<AgentReleaseKnowledgeBO> scopes) {
        this.knowledgeProgressiveService = knowledgeProgressiveService;
        long resolvedTenantId = tenantId;
        if (!scopes.isEmpty() && scopes.get(0).getTenantId() != null) {
            resolvedTenantId = scopes.get(0).getTenantId();
        }
        this.tenantId = resolvedTenantId;
        this.allowedKnowledgeIds = scopes.stream().map(AgentReleaseKnowledgeBO::getKnowledgeId).distinct().toList();
    }

    /**
     * 读取知识库文档正文或指定章节
     */
    @Tool(name = NAME, description = "按 doc_id 或 source_key 按需读取知识库文档原文，支持指定小节标题或分页读取，避免一次拉入过长内容", readOnly = true)
    public String readDoc(
            @ToolParam(name = "doc_id", description = "文档ID（优先使用大纲、检索或关系工具返回的 docId）", required = false) String docId,
            @ToolParam(name = "source_key", description = "可选文档相对路径，如 01-overview.md", required = false) String sourceKey,
            @ToolParam(name = "section", description = "可选小节标题关键词，匹配时仅返回该小节", required = false) String section,
            @ToolParam(name = "offset", description = "可选起始字符偏移，默认 0", required = false) Integer offset,
            @ToolParam(name = "limit", description = "可选返回字符数，默认 4000，最多 12000", required = false) Integer limit) {
        Long parsedDocId = parseDocId(docId);
        if (parsedDocId == null && (sourceKey == null || sourceKey.isBlank())) {
            return "请至少提供 doc_id 或 source_key";
        }
        try {
            KnowledgeDocReadBO doc = knowledgeProgressiveService.readDoc(
                    tenantId, allowedKnowledgeIds, parsedDocId, sourceKey, section, offset, limit);
            StringBuilder result = new StringBuilder();
            result.append("# ").append(doc.getName())
                    .append(" [docId=").append(doc.getDocId())
                    .append(", role=").append(doc.getDocRole())
                    .append(", path=").append(doc.getSourceKey()).append("]\n");
            if (!doc.getSummary().isBlank()) {
                result.append("摘要：").append(doc.getSummary()).append("\n");
            }
            if (!doc.getHeadings().isEmpty()) {
                List<String> previewHeadings = doc.getHeadings().size() > 15
                        ? doc.getHeadings().subList(0, 15) : doc.getHeadings();
                result.append("大纲：").append(String.join(" | ", previewHeadings)).append("\n");
            }
            result.append("\n").append(doc.getContent());
            if (doc.isHasMore()) {
                int nextOffset = doc.getOffset() + doc.getContent().length();
                result.append("\n\n[正文未完，总长 ").append(doc.getTotalLength())
                        .append(" 字符，可继续传 offset=").append(nextOffset).append(" 读取]");
            }
            return result.toString();
        } catch (BusinessException failure) {
            return failure.getMessage();
        }
    }

    private Long parseDocId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
