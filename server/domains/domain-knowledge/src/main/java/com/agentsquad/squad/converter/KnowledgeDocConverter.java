package com.agentsquad.squad.converter;

import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.model.vo.KnowledgeDocVO;

/**
 * 知识库文档转换
 * <p>
 * 投影索引与向量化状态供管理页轮询，正文不进入列表视图以免响应过大。
 */
public final class KnowledgeDocConverter {
    private KnowledgeDocConverter() {
    }

    /**
     * 投影为文档视图
     */
    public static KnowledgeDocVO toVO(KnowledgeDocPO doc) {
        KnowledgeDocVO view = new KnowledgeDocVO();
        view.setDocId(ConfigRules.text(doc.getDocId()));
        view.setKnowledgeId(ConfigRules.text(doc.getKnowledgeId()));
        view.setParentId(ConfigRules.text(doc.getParentId()));
        view.setName(doc.getName());
        view.setDocType(doc.getDocType());
        view.setExtension(doc.getExtension());
        view.setStorageKey(doc.getStorageKey());
        view.setSourceUrl(doc.getSourceUrl());
        view.setSizeBytes(doc.getSizeBytes());
        view.setEnabled(doc.getEnabled());
        view.setIndexingStatus(doc.getIndexingStatus());
        view.setEmbedStatus(doc.getEmbedStatus());
        view.setEmbedError(doc.getEmbedError());
        view.setEmbedStartTime(doc.getEmbedStartTime());
        view.setEmbedEndTime(doc.getEmbedEndTime());
        view.setIngestionConfig(doc.getIngestionConfig());
        view.setDocRole(doc.getDocRole());
        view.setSourceKey(doc.getSourceKey());
        view.setSummary(doc.getSummary());
        view.setMetaJson(doc.getMetaJson());
        view.setRevision(doc.getRevision());
        view.setCreateTime(doc.getCreateTime());
        view.setLastUpdateTime(doc.getLastUpdateTime());
        return view;
    }

    /**
     * 投影为文档详情视图（含正文全文）
     */
    public static KnowledgeDocVO toDetailVO(KnowledgeDocPO doc) {
        KnowledgeDocVO view = toVO(doc);
        view.setContent(doc.getContent() == null ? "" : doc.getContent());
        return view;
    }
}
