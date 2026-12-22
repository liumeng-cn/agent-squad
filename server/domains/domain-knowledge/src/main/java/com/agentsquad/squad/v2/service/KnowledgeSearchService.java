package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.EmbeddingResultBO;
import com.agentsquad.squad.v2.model.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.v2.model.bo.KnowledgeVectorHitBO;
import com.agentsquad.squad.v2.config.properties.KnowledgeIndexProperties;
import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.mapper.KnowledgeMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.v2.model.po.KnowledgePO;
import com.agentsquad.squad.v2.model.po.KnowledgeSegmentPO;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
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
    private KnowledgeIndexProperties properties;

    @Resource
    private EmbeddingClient embeddingClient;

    /**
     * 检索切片
     */
    public List<KnowledgeSearchHitBO> search(String knowledgeCode, String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        long tenantId = TenantContextUtils.currentTenantId();
        Long knowledgeId = resolveKnowledgeId(knowledgeCode, tenantId);
        int maxResults = Math.min(Math.max(1, limit), 50);
        String query = keyword.trim();

        List<KnowledgeVectorHitBO> vectorHits = vectorHits(tenantId, knowledgeId, query);
        List<KnowledgeSegmentPO> keywordHits = segments.searchByKeyword(tenantId, knowledgeId,
                query, MAX_KEYWORD_HITS);
        return fuse(vectorHits, keywordHits, maxResults);
    }

    /**
     * 语义召回，模型不可用时返回空列表并降级
     */
    private List<KnowledgeVectorHitBO> vectorHits(long tenantId, Long knowledgeId, String query) {
        Long modelId = resolveEmbeddingModelId(knowledgeId, tenantId);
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
     * 解析检索使用的向量模型
     */
    private Long resolveEmbeddingModelId(Long knowledgeId, long tenantId) {
        if (knowledgeId == null) {
            return properties.getEmbedding().getDefaultModelId();
        }
        KnowledgePO knowledge = knowledges.selectActiveById(knowledgeId, tenantId);
        return knowledge == null ? null : knowledge.getEmbeddingModelId();
    }

    /**
     * 解析知识库编码，为空表示全库检索
     */
    private Long resolveKnowledgeId(String knowledgeCode, long tenantId) {
        if (knowledgeCode == null || knowledgeCode.isBlank()) {
            return null;
        }
        KnowledgePO knowledge = knowledges.selectActiveByCode(knowledgeCode, tenantId);
        return knowledge == null ? null : knowledge.getKnowledgeId();
    }

    /**
     * RRF 融合两路召回结果
     */
    private List<KnowledgeSearchHitBO> fuse(List<KnowledgeVectorHitBO> vectorHits,
                                           List<KnowledgeSegmentPO> keywordHits,
                                           int maxResults) {
        Map<Long, KnowledgeSearchHitBO> merged = new LinkedHashMap<>();
        Map<Long, Double> scores = new HashMap<>();
        double minScore = properties.getEmbedding().getMinScore();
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
