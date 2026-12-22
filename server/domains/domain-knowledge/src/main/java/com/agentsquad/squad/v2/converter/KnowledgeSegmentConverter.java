package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.po.KnowledgeSegmentPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.model.vo.KnowledgeSegmentVO;

/**
 * 知识库切片转换
 * <p>
 * 投影切片正文与索引状态，供切片管理页查看与人工修正。
 */
public final class KnowledgeSegmentConverter {
    private KnowledgeSegmentConverter() {
    }

    /**
     * 投影为切片视图
     */
    public static KnowledgeSegmentVO toVO(KnowledgeSegmentPO segment) {
        KnowledgeSegmentVO view = new KnowledgeSegmentVO();
        view.setSegmentId(ConfigRules.text(segment.getSegmentId()));
        view.setDocId(ConfigRules.text(segment.getDocId()));
        view.setKnowledgeId(ConfigRules.text(segment.getKnowledgeId()));
        view.setIndexHash(segment.getIndexHash());
        view.setName(segment.getName());
        view.setPositionNo(segment.getPositionNo());
        view.setContent(segment.getContent());
        view.setStatus(segment.getStatus());
        view.setEnabled(segment.getEnabled());
        view.setRevision(segment.getRevision());
        view.setCreateTime(segment.getCreateTime());
        return view;
    }
}
