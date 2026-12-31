package com.agentsquad.squad.agent.tool.builtin;

import com.agentsquad.squad.model.bo.AgentReleaseKnowledgeBO;
import com.agentsquad.squad.model.vo.KnowledgeRelationVO;
import com.agentsquad.squad.service.KnowledgeProgressiveService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.List;

/**
 * 知识库实体关系查询工具
 * <p>
 * 借鉴 BKN 子图探索模式，按业务实体查询 1~2 跳关联、基数说明及对应证据文档ID。
 */
public final class ReleaseKnowledgeRelationTool {
    public static final String NAME = "knowledge_query_relations";

    private final KnowledgeProgressiveService knowledgeProgressiveService;

    private final long tenantId;

    private final List<Long> allowedKnowledgeIds;

    public ReleaseKnowledgeRelationTool(KnowledgeProgressiveService knowledgeProgressiveService, long tenantId,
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
     * 查询业务实体关系与证据文档
     */
    @Tool(name = NAME, description = "查询关联知识库中的业务实体关系（如订单、子订单、账单、挂靠、车辆政策间的关联键、基数与条件），返回证据文档 docId 便于继续下钻", readOnly = true)
    public String queryRelations(
            @ToolParam(name = "entity", description = "可选实体名称关键词，留空返回全部已核实关系", required = false) String entity,
            @ToolParam(name = "hops", description = "可选探索跳数，1 或 2，默认 1", required = false) Integer hops) {
        int safeHops = hops == null ? 1 : Math.max(1, Math.min(2, hops));
        List<KnowledgeRelationVO> relations = knowledgeProgressiveService.queryRelations(
                tenantId, allowedKnowledgeIds, entity, safeHops);
        if (relations.isEmpty()) {
            return "未查到匹配的业务实体关系";
        }
        StringBuilder result = new StringBuilder();
        result.append("共匹配 ").append(relations.size()).append(" 条实体关系：\n");
        for (KnowledgeRelationVO relation : relations) {
            result.append("- ").append(relation.getSubjectName())
                    .append(" —[").append(relation.getPredicate()).append("]→ ")
                    .append(relation.getObjectName());
            if (relation.getCardinality() != null && !relation.getCardinality().isBlank()) {
                result.append("（").append(relation.getCardinality()).append("）");
            }
            if (relation.getConditionText() != null && !relation.getConditionText().isBlank()) {
                result.append("｜条件：").append(relation.getConditionText());
            }
            if (relation.getEvidenceDocIds() != null && !relation.getEvidenceDocIds().isEmpty()) {
                result.append("｜证据docIds=").append(relation.getEvidenceDocIds());
            }
            result.append("\n");
        }
        return result.toString();
    }
}
