package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.mapper.KnowledgeDocVersionMapper;
import com.agentsquad.squad.v2.model.po.KnowledgeDocPO;
import com.agentsquad.squad.v2.model.po.KnowledgeDocVersionPO;
import com.agentsquad.squad.v2.model.vo.KnowledgeDocVersionVO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 文档版本管理
 * <p>
 * 负责从当前文档生成草稿版本，并以预期状态条件更新完成发布，索引任务仍由索引服务负责。
 */
@Service
public class KnowledgeDocVersionService {
    @Resource
    private KnowledgeDocVersionMapper mapper;

    @Resource
    private KnowledgeDocService docService;

    /**
     * 查询文档版本
     */
    public List<KnowledgeDocVersionVO> list(long docId) {
        KnowledgeDocPO doc = docService.requireDoc(docId);
        return mapper.selectByDocId(docId, doc.getTenantId()).stream().map(this::toVO).toList();
    }

    /**
     * 创建文档草稿
     */
    @Transactional
    public KnowledgeDocVersionVO createDraft(long docId) {
        KnowledgeDocPO doc = docService.requireDoc(docId);
        KnowledgeDocVersionPO latest = mapper.selectLatest(docId, doc.getTenantId());
        KnowledgeDocVersionPO version = new KnowledgeDocVersionPO();
        version.setTenantId(doc.getTenantId());
        version.setDocVersionId(IdWorker.getId());
        version.setDocId(docId);
        version.setVersionNo(latest == null ? 1 : latest.getVersionNo() + 1);
        version.setSourceFingerprint("");
        version.setContent(doc.getContent() == null ? "" : doc.getContent());
        version.setIngestionConfig(doc.getIngestionConfig());
        version.setStatus("DRAFT");
        version.setErrorMessage("");
        version.setCreatorId(ConfigRules.actor());
        version.setCreatorName("");
        version.setLastUpdaterId(ConfigRules.actor());
        version.setLastUpdaterName("");
        mapper.insert(version);
        return toVO(version);
    }

    /**
     * 发布文档版本
     */
    @Transactional
    public KnowledgeDocVersionVO publish(long docVersionId) {
        KnowledgeDocVersionPO existing = requireVersion(docVersionId);
        if (!"DRAFT".equals(existing.getStatus()) && !"READY".equals(existing.getStatus())) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "当前版本不可发布");
        }
        KnowledgeDocVersionPO update = new KnowledgeDocVersionPO();
        update.setDocVersionId(docVersionId);
        update.setTenantId(existing.getTenantId());
        update.setStatus("PUBLISHED");
        update.setErrorMessage("");
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(mapper.updateStatus(update, existing.getStatus()), "版本已被其他操作修改，请刷新后重试");
        return toVO(requireVersion(docVersionId));
    }

    /**
     * 读取文档版本
     */
    public KnowledgeDocVersionPO requireVersion(long docVersionId) {
        Long tenantId = TenantContextUtils.resolveQueryTenantId(null);
        KnowledgeDocVersionPO version = mapper.selectActiveById(docVersionId, tenantId);
        if (version == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "文档版本不存在");
        }
        TenantContextUtils.assertReadable(version.getTenantId());
        return version;
    }

    private KnowledgeDocVersionVO toVO(KnowledgeDocVersionPO source) {
        KnowledgeDocVersionVO view = new KnowledgeDocVersionVO();
        view.setDocVersionId(ConfigRules.text(source.getDocVersionId()));
        view.setDocId(ConfigRules.text(source.getDocId()));
        view.setVersionNo(source.getVersionNo());
        view.setSourceFingerprint(source.getSourceFingerprint());
        view.setStatus(source.getStatus());
        view.setErrorMessage(source.getErrorMessage());
        view.setCreateTime(source.getCreateTime());
        view.setLastUpdateTime(source.getLastUpdateTime());
        return view;
    }
}
