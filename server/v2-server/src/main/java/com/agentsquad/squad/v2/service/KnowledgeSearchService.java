package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.v2.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.enums.ModelCallType;
import com.agentsquad.squad.v2.mapper.KnowledgeMapper;
import com.agentsquad.squad.v2.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.v2.po.KnowledgePO;
import com.agentsquad.squad.v2.po.KnowledgeSegmentPO;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 知识库检索服务
 * <p>
 * 提供关键词召回能力供 Agent 工具使用：按租户与知识库过滤，应用侧按词频打分并截断，
 * 不引入外部运行时框架，后续接入向量检索时在此扩展混合召回。
 */
@Slf4j
@Service
public class KnowledgeSearchService {
    private static final int MAX_KEYWORD_HITS = 100;

    @Resource
    private KnowledgeSegmentMapper segments;

    @Resource
    private KnowledgeMapper knowledges;

    @Resource
    private ModelCallRecorder modelCallRecorder;

    /**
     * 按关键词检索切片
     */
    public List<KnowledgeSearchHitBO> search(String knowledgeCode, String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        long tenantId = TenantContextUtils.currentTenantId();
        Long knowledgeId = resolveKnowledgeId(knowledgeCode, tenantId);
        int maxResults = Math.min(Math.max(1, limit), 50);
        List<KnowledgeSegmentPO> hits = segments.searchByKeyword(tenantId, knowledgeId,
                keyword.trim(), MAX_KEYWORD_HITS);
        List<KnowledgeSearchHitBO> results = new ArrayList<>();
        for (KnowledgeSegmentPO hit : hits) {
            KnowledgeSearchHitBO item = new KnowledgeSearchHitBO();
            item.setSegmentId(hit.getSegmentId());
            item.setDocId(hit.getDocId());
            item.setKnowledgeId(hit.getKnowledgeId());
            item.setName(hit.getName());
            item.setContent(hit.getContent());
            item.setScore(score(hit.getContent(), keyword.trim()));
            results.add(item);
        }
        results.sort(Comparator.comparingDouble(KnowledgeSearchHitBO::getScore).reversed());
        List<KnowledgeSearchHitBO> limited = results.size() > maxResults
                ? new ArrayList<>(results.subList(0, maxResults)) : results;
        recordRetrieve(limited.size());
        return limited;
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
     * 按关键词出现次数与文本长度计算简单匹配分数
     */
    private double score(String content, String keyword) {
        if (content == null || content.isBlank()) {
            return 0D;
        }
        int count = 0;
        int from = 0;
        while ((from = content.indexOf(keyword, from)) >= 0) {
            count++;
            from += keyword.length();
        }
        return count / (1D + content.length() / 1000D);
    }

    /**
     * 登记检索召回场景的调用明细
     */
    private void recordRetrieve(int itemCount) {
        ModelCallRecordBO record = new ModelCallRecordBO();
        record.setCallType(ModelCallType.EMBEDDING);
        record.setScene(ModelCallScene.KNOWLEDGE_RETRIEVE);
        record.setItemCount(itemCount);
        modelCallRecorder.record(record);
    }
}
