package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.converter.KnowledgeDocConverter;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeDocSaveDTO;
import com.agentsquad.squad.v2.enums.KnowledgeDocType;
import com.agentsquad.squad.v2.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.v2.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.v2.model.po.KnowledgeDocPO;
import com.agentsquad.squad.v2.service.KnowledgeService;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.model.vo.KnowledgeDocVO;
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
        knowledgeService.requireKnowledge(request.getKnowledgeId());
        KnowledgeDocPO doc = new KnowledgeDocPO();
        doc.setDocId(IdWorker.getId());
        doc.setTenantId(TenantContextUtils.currentTenantId());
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
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        applyForm(update, request);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateByRevision(update), CONFLICT);
        return detail(docId);
    }

    /**
     * 设置文档是否参与检索
     */
    @Transactional
    public KnowledgeDocVO setEnabled(long docId, boolean enabled, ConfigRevisionDTO request) {
        KnowledgeDocPO existing = requireDoc(docId);
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setEnabled(enabled);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.updateEnabledByRevision(update), CONFLICT);
        return detail(docId);
    }

    /**
     * 逻辑删除文档
     */
    @Transactional
    public void delete(long docId, ConfigRevisionDTO request) {
        KnowledgeDocPO existing = requireDoc(docId);
        KnowledgeDocPO update = new KnowledgeDocPO();
        update.setDocId(docId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(docs.softDeleteByRevision(update), CONFLICT);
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
