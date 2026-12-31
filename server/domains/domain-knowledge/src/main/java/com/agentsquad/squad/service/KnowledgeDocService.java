package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.converter.KnowledgeDocConverter;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.KnowledgeDocSaveDTO;
import com.agentsquad.squad.enums.KnowledgeDocType;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.model.vo.KnowledgeDocVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库文档管理
 * <p>
 * 维护目录树、文本与链接节点，以及索引状态迁移；原始文件由聊天文件服务落盘后登记存储键。
 */
@Slf4j
@Service
public class KnowledgeDocService {
    private static final String CONFLICT = "文档已被其他操作修改，请刷新后重试";

    @Resource
    private KnowledgeDocMapper docs;

    @Resource
    private KnowledgeSegmentMapper knowledgeSegmentMapper;

    @Resource
    private KnowledgeService knowledgeService;

    /**
     * 查询知识库下的文档
     */
    public List<KnowledgeDocVO> list(long knowledgeId) {
        knowledgeService.requireKnowledge(knowledgeId);
        return docs.selectByKnowledge(knowledgeId).stream().map(KnowledgeDocConverter::toVO).toList();
    }

    /**
     * 查询文档详情
     */
    public KnowledgeDocVO detail(long docId) {
        return KnowledgeDocConverter.toDetailVO(requireDoc(docId));
    }

    /**
     * 新增文档节点
     */
    @Transactional
    public KnowledgeDocVO create(KnowledgeDocSaveDTO request) {
        long actorId = ConfigRules.actor();
        com.agentsquad.squad.model.po.KnowledgePO knowledge = knowledgeService.requireKnowledge(request.getKnowledgeId());
        TenantContextUtils.assertWritable(knowledge.getTenantId());
        KnowledgeDocPO doc = new KnowledgeDocPO();
        doc.setDocId(IdWorker.getId());
        doc.setTenantId(knowledge.getTenantId());
        doc.setKnowledgeId(request.getKnowledgeId());
        applyForm(doc, request);
        doc.setDocType(request.getDocType());
        doc.setExtension("");
        doc.setStorageKey("");
        doc.setSizeBytes(0L);
        doc.setEnabled(Boolean.TRUE);
        doc.setIndexingStatus(KnowledgeIndexStatus.PENDING);
        doc.setEmbedStatus(KnowledgeIndexStatus.PENDING);
        doc.setEmbedError("");
        doc.setRevision(0L);
        doc.setCreatorId(actorId);
        doc.setCreatorName("");
        doc.setLastUpdaterId(actorId);
        doc.setLastUpdaterName("");
        docs.insert(doc);
        log.info("知识库文档已创建，docId={}，knowledgeId={}", doc.getDocId(), doc.getKnowledgeId());
        return detail(doc.getDocId());
    }

    /**
     * 保存文档改动
     */
    @Transactional
    public KnowledgeDocVO save(long docId, KnowledgeDocSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存文档需要携带修订号");
        }
        KnowledgeDocPO existing = requireDoc(docId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (request.getParentId() != null && request.getParentId() == docId) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "父目录不能指向自身");
        }
        if (request.getParentId() != null && isDescendant(existing.getKnowledgeId(), docId, request.getParentId())) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "父目录不能指向自身下级目录");
        }
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        applyForm(update, request);
        // 避免编辑元信息时误清空已有正文与解析元数据
        if (request.getContent() == null || (request.getContent().isBlank() && existing.getContent() != null && !existing.getContent().isBlank())) {
            update.setContent(existing.getContent());
        }
        if (request.getIngestionConfig() == null) {
            update.setIngestionConfig(existing.getIngestionConfig());
        }
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateByRevision(update), CONFLICT);
        return detail(docId);
    }

    /**
     * 仅更新文档元信息（名称、父目录），保留正文与解析元数据
     */
    @Transactional
    public KnowledgeDocVO saveMeta(long docId, KnowledgeDocSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存文档元信息需要携带修订号");
        }
        KnowledgeDocPO existing = requireDoc(docId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (request.getParentId() != null && request.getParentId() == docId) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "父目录不能指向自身");
        }
        if (request.getParentId() != null && isDescendant(existing.getKnowledgeId(), docId, request.getParentId())) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "父目录不能指向自身下级目录");
        }
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setParentId(request.getParentId());
        update.setName(request.getName());
        update.setDocType(existing.getDocType());
        update.setSourceUrl(existing.getSourceUrl());
        update.setContent(existing.getContent());
        update.setIngestionConfig(existing.getIngestionConfig());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateByRevision(update), CONFLICT);
        return detail(docId);
    }

    /**
     * 独立更新文档正文，保留原元信息与目录位置
     */
    @Transactional
    public KnowledgeDocVO saveContent(long docId, KnowledgeDocSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存文档正文需要携带修订号");
        }
        KnowledgeDocPO existing = requireDoc(docId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setParentId(existing.getParentId());
        update.setName(existing.getName());
        update.setDocType(existing.getDocType());
        update.setSourceUrl(existing.getSourceUrl());
        update.setContent(request.getContent() == null ? "" : request.getContent());
        update.setIngestionConfig(existing.getIngestionConfig());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateByRevision(update), CONFLICT);
        return detail(docId);
    }

    private boolean isDescendant(long knowledgeId, long ancestorId, long candidateId) {
        List<KnowledgeDocPO> all = docs.selectByKnowledge(knowledgeId);
        Map<Long, Long> parentMap = new LinkedHashMap<>();
        for (KnowledgeDocPO item : all) {
            if (item.getParentId() != null) {
                parentMap.put(item.getDocId(), item.getParentId());
            }
        }
        Long current = parentMap.get(candidateId);
        int guard = 0;
        while (current != null && guard++ < 64) {
            if (current == ancestorId) {
                return true;
            }
            current = parentMap.get(current);
        }
        return false;
    }

    /**
     * 设置文档是否参与检索
     */
    @Transactional
    public KnowledgeDocVO setEnabled(long docId, boolean enabled, ConfigRevisionDTO request) {
        KnowledgeDocPO existing = requireDoc(docId);
        long actorId = ConfigRules.actor();
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setEnabled(enabled);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(actorId);
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateEnabledByRevision(update), CONFLICT);
        knowledgeSegmentMapper.updateEnabledByDoc(docId, enabled, actorId);
        return detail(docId);
    }

    /**
     * 逻辑删除文档
     */
    @Transactional
    public void delete(long docId, ConfigRevisionDTO request) {
        KnowledgeDocPO existing = requireDoc(docId);
        long actorId = ConfigRules.actor();
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(actorId);
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.softDeleteByRevision(update), CONFLICT);
        knowledgeSegmentMapper.deleteByDoc(docId, actorId);
    }

    /**
     * 读取可操作的文档
     */
    public KnowledgeDocPO requireDoc(long docId) {
        KnowledgeDocPO doc = docs.selectActiveById(docId, TenantContextUtils.resolveQueryTenantId(null));
        if (doc == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "文档不存在");
        }
        TenantContextUtils.assertReadable(doc.getTenantId());
        return doc;
    }

    /**
     * 纯内存封装表单
     */
    private void applyForm(KnowledgeDocPO doc, KnowledgeDocSaveDTO request) {
        doc.setParentId(request.getParentId());
        doc.setName(request.getName());
        doc.setSourceUrl(request.getDocType() == KnowledgeDocType.URL ? request.getSourceUrl() : "");
        doc.setContent(request.getDocType() == KnowledgeDocType.TEXT ? request.getContent() : "");
        Map<String, Object> config = request.getIngestionConfig() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(request.getIngestionConfig());
        doc.setIngestionConfig(config);
    }
}
