package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.converter.KnowledgeSegmentConverter;
import com.agentsquad.squad.model.dto.SegmentContentUpdateDTO;
import com.agentsquad.squad.enums.KnowledgeIndexStatus;
import com.agentsquad.squad.mapper.KnowledgeSegmentMapper;
import com.agentsquad.squad.model.po.KnowledgeSegmentPO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.agentsquad.squad.model.vo.KnowledgeSegmentVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 知识库切片管理
 * <p>
 * 提供切片查询、人工修正与启停；修正正文后重算摘要并回退索引状态，等待下一次索引任务。
 */
@Slf4j
@Service
public class KnowledgeSegmentService {
    private static final String CONFLICT = "切片已被其他操作修改，请刷新后重试";

    @Resource
    private KnowledgeSegmentMapper segments;

    @Resource
    private KnowledgeDocService knowledgeDocService;

    /**
     * 查询文档下的切片（校验所属文档可读性）
     */
    public List<KnowledgeSegmentVO> listByDoc(long docId) {
        knowledgeDocService.requireDoc(docId);
        return segments.selectByDoc(docId).stream().map(KnowledgeSegmentConverter::toVO).toList();
    }

    /**
     * 修正切片正文
     */
    @Transactional
    public KnowledgeSegmentVO updateContent(long segmentId, SegmentContentUpdateDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存切片需要携带修订号");
        }
        KnowledgeSegmentPO existing = requireSegment(segmentId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        KnowledgeSegmentPO update = new KnowledgeSegmentPO();
        update.setSegmentId(segmentId);
        update.setTenantId(existing.getTenantId());
        update.setContent(request.getContent());
        update.setIndexHash(hash(request.getContent()));
        update.setStatus(KnowledgeIndexStatus.PENDING);
        update.setEnabled(existing.getEnabled() == null ? Boolean.TRUE : existing.getEnabled());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(segments.updateByRevision(update), CONFLICT);
        return KnowledgeSegmentConverter.toVO(requireSegment(segmentId));
    }

    /**
     * 读取可操作的切片
     */
    private KnowledgeSegmentPO requireSegment(long segmentId) {
        KnowledgeSegmentPO segment = segments.selectActiveById(segmentId,
                TenantContextUtils.resolveQueryTenantId(null));
        if (segment == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "切片不存在");
        }
        TenantContextUtils.assertReadable(segment.getTenantId());
        return segment;
    }

    /**
     * 计算切片内容摘要，用于增量索引比对
     */
    public static String hash(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 64);
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 不可用", unavailable);
        }
    }
}
