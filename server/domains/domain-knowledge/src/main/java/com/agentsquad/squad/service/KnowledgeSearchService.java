package com.agentsquad.squad.service;

import com.agentsquad.squad.model.bo.EmbeddingResultBO;
import com.agentsquad.squad.model.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.model.bo.KnowledgeVectorHitBO;
import com.agentsquad.squad.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.enums.KnowledgeDocRole;
import com.agentsquad.squad.enums.ModelCallScene;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeMapper;
import com.agentsquad.squad.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.model.po.KnowledgePO;
import com.agentsquad.squad.model.po.KnowledgeSegmentPO;
import com.agentsquad.squad.utils.TenantContextUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库检索服务
 * <p>
 * 向量召回（pgvector 余弦距离）与关键词召回并行执行，按 RRF 融合排序后截断；
 * 向量模型不可用时自动降级为纯关键词检索，保证 Agent 工具始终可用。
 */
@Slf4j
@Service
public class KnowledgeSearchService {
    private static final int MAX_KEYWORD_HITS = 100;

    private static final int RRF_K = 60;

    @Resource
    private KnowledgeSegmentMapper segments;

    @Resource
    private KnowledgeMapper knowledges;

    @Resource
    private KnowledgeDocMapper knowledgeDocMapper;

    @Resource
    private KnowledgeIndexProperties properties;

    @Resource
    private EmbeddingClient embeddingClient;

    /**
     * 检索切片
     */
    public List<KnowledgeSearchHitBO> search(String knowledgeCode, String keyword, int limit) {
        return search(TenantContextUtils.currentTenantId(), knowledgeCode, keyword, limit);
    }

    /**
     * 显式指定租户检索切片（供异步工具线程调用，避免依赖请求线程上下文）
     */
    public List<KnowledgeSearchHitBO> search(long tenantId, String knowledgeCode, String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        KnowledgePO knowledge = null;
        if (knowledgeCode != null && !knowledgeCode.isBlank()) {
            knowledge = knowledges.selectActiveByCode(knowledgeCode.trim(), tenantId);
            if (knowledge == null) {
                return List.of();
            }
        }
        return searchConfigured(tenantId, knowledge, keyword, limit);
    }

    /**
     * 按发布配置检索
     *
     * 显式传入快照中的知识库范围和召回配置，避免读取Agent草稿关系。
     */
    public List<KnowledgeSearchHitBO> searchConfigured(long tenantId, KnowledgePO knowledge, String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        Long knowledgeId = knowledge == null ? null : knowledge.getKnowledgeId();
        int configuredMax = knowledge != null && knowledge.getMaxResults() != null && knowledge.getMaxResults() > 0
                ? knowledge.getMaxResults() : limit;
        int maxResults = Math.min(Math.max(1, limit > 0 ? limit : configuredMax), 50);
        double minScore = knowledge != null && knowledge.getMinScore() != null
                ? knowledge.getMinScore().doubleValue() : properties.getEmbedding().getMinScore();
        String query = keyword.trim();

        List<KnowledgeVectorHitBO> vectorHits = vectorHits(tenantId, knowledgeId, knowledge, query);
        List<KnowledgeSegmentPO> keywordHits = segments.searchByKeyword(tenantId, knowledgeId,
                query, MAX_KEYWORD_HITS);
        List<KnowledgeSearchHitBO> fused = fuse(vectorHits, keywordHits, minScore, maxResults);
        enrichDocMetadata(tenantId, fused);
        return fused;
    }

    /**
     * 批量补齐命中切片所属文档的渐进式披露元数据
     */
    private void enrichDocMetadata(long tenantId, List<KnowledgeSearchHitBO> hits) {
        if (hits.isEmpty()) {
            return;
        }
        List<Long> docIds = new ArrayList<>();
        for (KnowledgeSearchHitBO hit : hits) {
            if (hit.getDocId() != null && !docIds.contains(hit.getDocId())) {
                docIds.add(hit.getDocId());
            }
        }
        if (docIds.isEmpty()) {
            return;
        }
        Map<Long, KnowledgeDocPO> docMap = new HashMap<>();
        for (KnowledgeDocPO doc : knowledgeDocMapper.selectActiveByIds(tenantId, docIds)) {
            docMap.put(doc.getDocId(), doc);
        }
        for (KnowledgeSearchHitBO hit : hits) {
            KnowledgeDocPO doc = docMap.get(hit.getDocId());
            if (doc == null) {
                continue;
            }
            hit.setDocRole(doc.getDocRole() == null ? KnowledgeDocRole.GENERAL.getCode() : doc.getDocRole().getCode());
            hit.setSourceKey(doc.getSourceKey() == null ? "" : doc.getSourceKey());
            hit.setSummary(doc.getSummary() == null ? "" : doc.getSummary());
        }
    }

    /**
     * 语义召回，模型不可用时返回空列表并降级
     */
    private List<KnowledgeVectorHitBO> vectorHits(long tenantId, Long knowledgeId, KnowledgePO knowledge, String query) {
        Long modelId = knowledge != null ? knowledge.getEmbeddingModelId() : properties.getEmbedding().getDefaultModelId();
        if (modelId == null) {
            return List.of();
        }
        try {
            EmbeddingResultBO result = embeddingClient.embed(modelId, tenantId, List.of(query),
                    ModelCallScene.KNOWLEDGE_RETRIEVE, "");
            if (result.getVectors().isEmpty()) {
                return List.of();
            }
            return segments.searchByVector(tenantId, knowledgeId,
                    EmbeddingClient.vectorLiteral(result.getVectors().get(0)),
                    Math.max(1, properties.getEmbedding().getCandidateLimit()));
        } catch (RuntimeException failure) {
            log.warn("知识库向量召回失败，降级关键词检索，msg={}", failure.getMessage());
            return List.of();
        }
    }

    /**
     * RRF 融合两路召回结果
     */
    private List<KnowledgeSearchHitBO> fuse(List<KnowledgeVectorHitBO> vectorHits,
                                           List<KnowledgeSegmentPO> keywordHits,
                                           double minScore,
                                           int maxResults) {
        Map<Long, KnowledgeSearchHitBO> merged = new LinkedHashMap<>();
        Map<Long, Double> scores = new HashMap<>();
        for (int rank = 0; rank < vectorHits.size(); rank++) {
            KnowledgeVectorHitBO hit = vectorHits.get(rank);
            if (hit.getScore() < minScore) {
                continue;
            }
            long id = hit.getSegmentId();
            merged.putIfAbsent(id, toHit(hit));
            scores.merge(id, 1D / (RRF_K + rank + 1), Double::sum);
        }
        for (int rank = 0; rank < keywordHits.size(); rank++) {
            KnowledgeSegmentPO hit = keywordHits.get(rank);
            long id = hit.getSegmentId();
            merged.putIfAbsent(id, toHit(hit));
            scores.merge(id, 1D / (RRF_K + rank + 1), Double::sum);
        }
        List<KnowledgeSearchHitBO> results = new ArrayList<>();
        for (Map.Entry<Long, KnowledgeSearchHitBO> entry : merged.entrySet()) {
            KnowledgeSearchHitBO hit = entry.getValue();
            hit.setScore(scores.getOrDefault(entry.getKey(), 0D));
            results.add(hit);
        }
        results.sort(Comparator.comparingDouble(KnowledgeSearchHitBO::getScore).reversed());
        return results.size() > maxResults ? new ArrayList<>(results.subList(0, maxResults)) : results;
    }

    /**
     * 投影向量命中
     */
    private KnowledgeSearchHitBO toHit(KnowledgeVectorHitBO source) {
        KnowledgeSearchHitBO hit = new KnowledgeSearchHitBO();
        hit.setSegmentId(source.getSegmentId());
        hit.setDocId(source.getDocId());
        hit.setKnowledgeId(source.getKnowledgeId());
        hit.setName(source.getName());
        hit.setContent(source.getContent());
        return hit;
    }

    /**
     * 投影关键词命中
     */
    private KnowledgeSearchHitBO toHit(KnowledgeSegmentPO source) {
        KnowledgeSearchHitBO hit = new KnowledgeSearchHitBO();
        hit.setSegmentId(source.getSegmentId());
        hit.setDocId(source.getDocId());
        hit.setKnowledgeId(source.getKnowledgeId());
        hit.setName(source.getName());
        hit.setContent(source.getContent());
        return hit;
    }
}
