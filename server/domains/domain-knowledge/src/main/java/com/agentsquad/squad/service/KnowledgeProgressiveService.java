package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.converter.KnowledgeRelationConverter;
import com.agentsquad.squad.enums.KnowledgeDocRole;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeRelationMapper;
import com.agentsquad.squad.model.bo.KnowledgeDocReadBO;
import com.agentsquad.squad.model.bo.KnowledgeOutlineDocBO;
import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.model.po.KnowledgeRelationPO;
import com.agentsquad.squad.model.vo.KnowledgeOutlineVO;
import com.agentsquad.squad.model.vo.KnowledgeRelationVO;
import com.agentsquad.squad.utils.KnowledgeMarkdownUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识库渐进式披露查询服务
 * <p>
 * 统一服务于管理台预览接口与 Agent 运行时工具，提供入口大纲、按需分节读取及 1~2 跳实体关系探索。
 */
@Service
public class KnowledgeProgressiveService {
    private static final int DEFAULT_READ_LIMIT = 4000;

    private static final int MAX_READ_LIMIT = 12000;

    private static final int MAX_HOPS = 2;

    @Resource
    private KnowledgeDocMapper knowledgeDocMapper;

    @Resource
    private KnowledgeRelationMapper knowledgeRelationMapper;

    /**
     * 查询指定知识库范围的渐进式导航大纲
     */
    public KnowledgeOutlineVO getOutline(long tenantId, List<Long> knowledgeIds) {
        KnowledgeOutlineVO outline = new KnowledgeOutlineVO();
        if (knowledgeIds == null || knowledgeIds.isEmpty()) {
            return outline;
        }
        List<String> roles = List.of(
                KnowledgeDocRole.INDEX.getCode(),
                KnowledgeDocRole.OVERVIEW.getCode(),
                KnowledgeDocRole.ONTOLOGY.getCode(),
                KnowledgeDocRole.TOPIC.getCode()
        );
        List<KnowledgeDocPO> docs = knowledgeDocMapper.selectByRoles(tenantId, knowledgeIds, roles);
        for (KnowledgeDocPO doc : docs) {
            if (doc.getDocType() == KnowledgeDocType.FOLDER) {
                continue;
            }
            KnowledgeOutlineDocBO item = toOutlineItem(doc);
            if (doc.getDocRole() == KnowledgeDocRole.INDEX) {
                outline.getIndexDocs().add(item);
            } else if (doc.getDocRole() == KnowledgeDocRole.OVERVIEW) {
                outline.getOverviewDocs().add(item);
            } else if (doc.getDocRole() == KnowledgeDocRole.ONTOLOGY) {
                outline.getOntologyDocs().add(item);
            } else if (doc.getDocRole() == KnowledgeDocRole.TOPIC) {
                outline.getTopicDocs().add(item);
            }
        }
        Map<String, Integer> roleCounts = new LinkedHashMap<>();
        for (Long knowledgeId : knowledgeIds) {
            for (KnowledgeDocPO doc : knowledgeDocMapper.selectByKnowledge(knowledgeId)) {
                if (doc.getDocType() == KnowledgeDocType.FOLDER
                        || !Boolean.TRUE.equals(doc.getEnabled())
                        || doc.getTenantId() != tenantId) {
                    continue;
                }
                String key = doc.getDocRole() == null ? KnowledgeDocRole.GENERAL.getCode() : doc.getDocRole().getCode();
                roleCounts.merge(key, 1, Integer::sum);
            }
        }
        outline.setRoleCounts(roleCounts);
        return outline;
    }

    /**
     * 在授权知识库范围内按需读取单篇文档
     */
    public KnowledgeDocReadBO readDoc(long tenantId, List<Long> allowedKnowledgeIds, Long docId, String sourceKey,
                                      String sectionHeading, Integer offset, Integer limit) {
        if (allowedKnowledgeIds == null || allowedKnowledgeIds.isEmpty()) {
            throw new BusinessException(ApiCode.FORBIDDEN, "当前范围无权读取知识库文档");
        }
        KnowledgeDocPO doc = locateDoc(tenantId, allowedKnowledgeIds, docId, sourceKey);
        if (doc == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "未找到授权范围内的知识库文档");
        }
        String raw = doc.getContent() == null ? "" : doc.getContent();
        String selected = raw;
        if (sectionHeading != null && !sectionHeading.isBlank()) {
            String section = KnowledgeMarkdownUtils.extractSection(raw, sectionHeading);
            if (!section.isBlank()) {
                selected = section;
            }
        }
        int safeOffset = offset == null ? 0 : Math.max(0, offset);
        int safeLimit = limit == null ? DEFAULT_READ_LIMIT : Math.max(200, Math.min(MAX_READ_LIMIT, limit));
        int totalLength = selected.length();
        int start = Math.min(safeOffset, totalLength);
        int end = Math.min(start + safeLimit, totalLength);

        KnowledgeDocReadBO result = new KnowledgeDocReadBO();
        result.setDocId(String.valueOf(doc.getDocId()));
        result.setKnowledgeId(String.valueOf(doc.getKnowledgeId()));
        result.setName(doc.getName());
        result.setDocRole(doc.getDocRole() == null ? KnowledgeDocRole.GENERAL.getCode() : doc.getDocRole().getCode());
        result.setSourceKey(doc.getSourceKey() == null ? "" : doc.getSourceKey());
        result.setSourceUrl(doc.getSourceUrl() == null ? "" : doc.getSourceUrl());
        result.setSummary(doc.getSummary() == null ? "" : doc.getSummary());
        result.setHeadings(KnowledgeMarkdownUtils.listHeadings(raw));
        result.setContent(selected.substring(start, end));
        result.setTotalLength(totalLength);
        result.setOffset(start);
        result.setHasMore(end < totalLength);
        return result;
    }

    /**
     * 查询业务实体关系（支持按实体做 1~2 跳双向子图扩展）
     */
    public List<KnowledgeRelationVO> queryRelations(long tenantId, List<Long> allowedKnowledgeIds, String entity, int hops) {
        if (allowedKnowledgeIds == null || allowedKnowledgeIds.isEmpty()) {
            return List.of();
        }
        List<KnowledgeRelationPO> relations;
        if (entity == null || entity.isBlank()) {
            relations = knowledgeRelationMapper.selectByKnowledgeIds(tenantId, allowedKnowledgeIds);
        } else {
            int safeHops = Math.max(1, Math.min(MAX_HOPS, hops));
            relations = exploreByHops(tenantId, allowedKnowledgeIds, entity.trim(), safeHops);
        }
        Map<Long, String> docNames = loadEvidenceDocNames(tenantId, relations);
        List<KnowledgeRelationVO> views = new ArrayList<>(relations.size());
        for (KnowledgeRelationPO relation : relations) {
            views.add(KnowledgeRelationConverter.toVO(relation, docNames));
        }
        return views;
    }

    private List<KnowledgeRelationPO> exploreByHops(long tenantId, List<Long> allowedKnowledgeIds, String entity, int hops) {
        Map<Long, KnowledgeRelationPO> collected = new LinkedHashMap<>();
        Set<String> visitedEntities = new HashSet<>();
        List<String> frontier = List.of(entity);
        visitedEntities.add(entity.toLowerCase());

        for (int hop = 0; hop < hops && !frontier.isEmpty(); hop++) {
            List<KnowledgeRelationPO> matched = knowledgeRelationMapper.selectByEntityNames(tenantId, allowedKnowledgeIds, frontier);
            List<String> nextFrontier = new ArrayList<>();
            for (KnowledgeRelationPO relation : matched) {
                collected.putIfAbsent(relation.getRelationId(), relation);
                addNextEntity(relation.getSubjectName(), visitedEntities, nextFrontier);
                addNextEntity(relation.getObjectName(), visitedEntities, nextFrontier);
            }
            frontier = nextFrontier;
        }
        return new ArrayList<>(collected.values());
    }

    private void addNextEntity(String name, Set<String> visited, List<String> nextFrontier) {
        if (name == null || name.isBlank()) {
            return;
        }
        String normalized = name.trim().toLowerCase();
        if (visited.add(normalized)) {
            nextFrontier.add(name.trim());
        }
    }

    private KnowledgeDocPO locateDoc(long tenantId, List<Long> allowedKnowledgeIds, Long docId, String sourceKey) {
        if (docId != null && docId > 0) {
            KnowledgeDocPO doc = knowledgeDocMapper.selectActiveById(docId, tenantId);
            if (doc != null && Boolean.TRUE.equals(doc.getEnabled())
                    && doc.getDocType() != KnowledgeDocType.FOLDER
                    && allowedKnowledgeIds.contains(doc.getKnowledgeId())) {
                return doc;
            }
            return null;
        }
        if (sourceKey != null && !sourceKey.isBlank()) {
            String normalized = sourceKey.replace('\\', '/').trim();
            for (Long knowledgeId : allowedKnowledgeIds) {
                KnowledgeDocPO doc = knowledgeDocMapper.selectBySourceKey(knowledgeId, normalized);
                if (doc != null && Boolean.TRUE.equals(doc.getEnabled())
                        && doc.getDocType() != KnowledgeDocType.FOLDER
                        && doc.getTenantId() == tenantId) {
                    return doc;
                }
            }
        }
        return null;
    }

    private Map<Long, String> loadEvidenceDocNames(long tenantId, List<KnowledgeRelationPO> relations) {
        List<Long> docIds = new ArrayList<>();
        for (KnowledgeRelationPO relation : relations) {
            if (relation.getEvidenceDocIds() == null) {
                continue;
            }
            for (Object rawId : relation.getEvidenceDocIds()) {
                Long docId = toLong(rawId);
                if (docId != null && !docIds.contains(docId)) {
                    docIds.add(docId);
                }
            }
        }
        if (docIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (KnowledgeDocPO doc : knowledgeDocMapper.selectActiveByIds(tenantId, docIds)) {
            names.put(doc.getDocId(), doc.getName());
        }
        return names;
    }

    private KnowledgeOutlineDocBO toOutlineItem(KnowledgeDocPO doc) {
        KnowledgeOutlineDocBO item = new KnowledgeOutlineDocBO();
        item.setDocId(String.valueOf(doc.getDocId()));
        item.setKnowledgeId(String.valueOf(doc.getKnowledgeId()));
        item.setName(doc.getName());
        item.setDocRole(doc.getDocRole() == null ? KnowledgeDocRole.GENERAL.getCode() : doc.getDocRole().getCode());
        item.setSourceKey(doc.getSourceKey() == null ? "" : doc.getSourceKey());
        item.setSummary(doc.getSummary() == null ? "" : doc.getSummary());
        return item;
    }

    private Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
