package com.agentsquad.squad.converter;

import com.agentsquad.squad.model.po.KnowledgeRelationPO;
import com.agentsquad.squad.model.vo.KnowledgeRelationVO;
import com.agentsquad.squad.utils.ConfigRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 知识库实体关系转换
 * <p>
 * 纯内存静态转换，将关系实体投影为视图并补齐证据文档名称。
 */
public final class KnowledgeRelationConverter {
    private KnowledgeRelationConverter() {
    }

    /**
     * 投影为关系视图
     */
    public static KnowledgeRelationVO toVO(KnowledgeRelationPO relation, Map<Long, String> docNames) {
        KnowledgeRelationVO view = new KnowledgeRelationVO();
        view.setRelationId(ConfigRules.text(relation.getRelationId()));
        view.setKnowledgeId(ConfigRules.text(relation.getKnowledgeId()));
        view.setRelationKey(relation.getRelationKey());
        view.setSubjectName(relation.getSubjectName());
        view.setSubjectAliases(relation.getSubjectAliases() == null ? List.of() : relation.getSubjectAliases());
        view.setPredicate(relation.getPredicate());
        view.setObjectName(relation.getObjectName());
        view.setObjectAliases(relation.getObjectAliases() == null ? List.of() : relation.getObjectAliases());
        view.setConditionText(relation.getConditionText());
        view.setCardinality(relation.getCardinality());
        view.setVerification(relation.getVerification());
        view.setEvidenceTokens(relation.getEvidenceTokens() == null ? List.of() : relation.getEvidenceTokens());
        view.setMetaJson(relation.getMetaJson() == null ? Map.of() : relation.getMetaJson());
        List<String> docIdTexts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (relation.getEvidenceDocIds() != null) {
            for (Object rawId : relation.getEvidenceDocIds()) {
                Long docId = toLong(rawId);
                if (docId == null) {
                    continue;
                }
                docIdTexts.add(String.valueOf(docId));
                if (docNames != null && docNames.containsKey(docId)) {
                    names.add(docNames.get(docId));
                }
            }
        }
        view.setEvidenceDocIds(docIdTexts);
        view.setEvidenceDocNames(names);
        return view;
    }

    private static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
