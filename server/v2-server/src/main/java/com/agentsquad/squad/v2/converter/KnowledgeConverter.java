package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.po.KnowledgePO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.vo.KnowledgeVO;

/**
 * 知识库转换
 * <p>
 * 把持久化模型投影为管理视图，文档与切片数量由调用方从 Mapper 统计后传入。
 */
public final class KnowledgeConverter {
    private KnowledgeConverter() {
    }

    /**
     * 投影为管理视图
     */
    public static KnowledgeVO toVO(KnowledgePO knowledge, int docCount, int segmentCount) {
        KnowledgeVO view = new KnowledgeVO();
        view.setKnowledgeId(ConfigRules.text(knowledge.getKnowledgeId()));
        view.setTenantId(ConfigRules.text(knowledge.getTenantId()));
        view.setKnowledgeCode(knowledge.getKnowledgeCode());
        view.setKnowledgeName(knowledge.getKnowledgeName());
        view.setDescription(knowledge.getDescription());
        view.setCoverUrl(knowledge.getCoverUrl());
        view.setTags(knowledge.getTags());
        view.setVectorStoreId(ConfigRules.text(knowledge.getVectorStoreId()));
        view.setEmbeddingModelId(ConfigRules.text(knowledge.getEmbeddingModelId()));
        view.setMaxResults(knowledge.getMaxResults());
        view.setMinScore(knowledge.getMinScore());
        view.setStatus(knowledge.getStatus());
        view.setReadiness(knowledge.getReadiness());
        view.setRevision(knowledge.getRevision());
        view.setDocCount(docCount);
        view.setSegmentCount(segmentCount);
        view.setCreateTime(knowledge.getCreateTime());
        view.setLastUpdateTime(knowledge.getLastUpdateTime());
        return view;
    }
}
