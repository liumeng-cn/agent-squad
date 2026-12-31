package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.converter.KnowledgeConverter;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.KnowledgeSaveDTO;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.mapper.KnowledgeDocMapper;
import com.agentsquad.squad.mapper.KnowledgeMapper;
import com.agentsquad.squad.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.model.po.KnowledgePO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.ResourceCodeGenerator;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.model.vo.KnowledgeVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 知识库目录管理
 * <p>
 * 维护知识库的召回参数、向量库与向量模型绑定、启停与逻辑删除；就绪状态由服务端按绑定情况判定。
 */
@Slf4j
@Service
public class KnowledgeService {
    private static final String CONFLICT = "知识库已被其他操作修改，请刷新后重试";

    @Resource
    private KnowledgeMapper knowledges;

    @Resource
    private KnowledgeDocMapper docs;

    @Resource
    private KnowledgeSegmentMapper segments;

    @Resource
    private ConfigReferenceGuard configReferenceGuard;

    /**
     * 查询知识库列表
     */
    public List<KnowledgeVO> list(Long tenantId) {
        Long queryTenantId = TenantContextUtils.resolveQueryTenantId(tenantId);
        return knowledges.selectActiveList(queryTenantId).stream().map(this::toVO).toList();
    }

    /**
     * 查询知识库详情
     */
    public KnowledgeVO detail(long knowledgeId) {
        return toVO(requireKnowledge(knowledgeId));
    }

    /**
     * 新增知识库
     */
    @Transactional
    public KnowledgeVO create(KnowledgeSaveDTO request) {
        long actorId = ConfigRules.actor();
        KnowledgePO knowledge = new KnowledgePO();
        knowledge.setKnowledgeId(IdWorker.getId());
        knowledge.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        applyForm(knowledge, request);
        knowledge.setStatus(ConfigStatus.ENABLED);
        knowledge.setRevision(0L);
        knowledge.setCreatorId(actorId);
        knowledge.setCreatorName("");
        knowledge.setLastUpdaterId(actorId);
        knowledge.setLastUpdaterName("");
        insertWithGeneratedCode(knowledge);
        log.info("知识库已创建，knowledgeId={}，code={}", knowledge.getKnowledgeId(), knowledge.getKnowledgeCode());
        return detail(knowledge.getKnowledgeId());
    }

    private void insertWithGeneratedCode(KnowledgePO knowledge) {
        String prefix = ResourceCodeGenerator.knowledgePrefix();
        for (int attempt = 0; attempt < 5; attempt++) {
            String latestCode = knowledges.selectLatestCodeByPrefix(prefix);
            knowledge.setKnowledgeCode(ResourceCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                knowledges.insert(knowledge);
                return;
            } catch (DuplicateKeyException ignored) {
                log.warn("自动生成知识库编码发生并发碰撞，准备递增重试，code={}", knowledge.getKnowledgeCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成知识库编码失败，请重试");
    }

    /**
     * 保存知识库改动
     */
    @Transactional
    public KnowledgeVO save(long knowledgeId, KnowledgeSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        KnowledgePO existing = requireKnowledge(knowledgeId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        KnowledgePO update = new KnowledgePO();
        update.setKnowledgeId(knowledgeId);
        update.setTenantId(existing.getTenantId());
        applyForm(update, request);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(knowledges.updateByRevision(update), CONFLICT);
        return detail(knowledgeId);
    }

    /**
     * 启用或停用知识库
     */
    @Transactional
    public KnowledgeVO saveStatus(long knowledgeId, ConfigStatus status, ConfigRevisionDTO request) {
        KnowledgePO existing = requireKnowledge(knowledgeId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (status == ConfigStatus.DISABLED) {
            configReferenceGuard.assertKnowledgeCanDisable(knowledgeId);
        }
        KnowledgePO update = new KnowledgePO();
        update.setKnowledgeId(knowledgeId);
        update.setTenantId(existing.getTenantId());
        update.setStatus(status);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(knowledges.updateStatusByRevision(update), CONFLICT);
        return detail(knowledgeId);
    }

    /**
     * 逻辑删除知识库
     */
    @Transactional
    public void delete(long knowledgeId, ConfigRevisionDTO request) {
        KnowledgePO existing = requireKnowledge(knowledgeId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        configReferenceGuard.assertKnowledgeCanDelete(knowledgeId);
        KnowledgePO update = new KnowledgePO();
        update.setKnowledgeId(knowledgeId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(knowledges.softDeleteByRevision(update), CONFLICT);
    }

    /**
     * 读取可操作的知识库
     */
    public KnowledgePO requireKnowledge(long knowledgeId) {
        KnowledgePO knowledge = knowledges.selectActiveById(knowledgeId,
                TenantContextUtils.resolveQueryTenantId(null));
        if (knowledge == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "知识库不存在");
        }
        TenantContextUtils.assertReadable(knowledge.getTenantId());
        return knowledge;
    }

    /**
     * 投影视图并补充规模统计
     */
    private KnowledgeVO toVO(KnowledgePO knowledge) {
        int docCount = docs.countByKnowledge(knowledge.getKnowledgeId());
        int segmentCount = segments.countByKnowledge(knowledge.getKnowledgeId());
        return KnowledgeConverter.toVO(knowledge, docCount, segmentCount);
    }

    /**
     * 纯内存封装表单并判定就绪状态
     */
    private void applyForm(KnowledgePO knowledge, KnowledgeSaveDTO request) {
        knowledge.setKnowledgeName(request.getKnowledgeName());
        knowledge.setDescription(request.getDescription());
        knowledge.setCoverUrl(request.getCoverUrl());
        knowledge.setTags(request.getTags());
        knowledge.setEmbeddingModelId(request.getEmbeddingModelId());
        knowledge.setMaxResults(request.getMaxResults());
        knowledge.setMinScore(request.getMinScore());
        boolean ready = request.getEmbeddingModelId() != null;
        knowledge.setReadiness(ready ? ConfigReadiness.READY : ConfigReadiness.INCOMPLETE);
    }
}
