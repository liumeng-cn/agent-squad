package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.KnowledgeVectorHitBO;
import com.agentsquad.squad.model.po.KnowledgeSegmentPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识库切片访问
 * <p>
 * 关键词检索、按文档删除、状态批量迁移与统计写在 Mapper XML，避免把检索逻辑放到业务层循环。
 */
@Mapper
public interface KnowledgeSegmentMapper extends BaseMapper<KnowledgeSegmentPO> {
    KnowledgeSegmentPO selectActiveById(@Param("segmentId") long segmentId, @Param("tenantId") Long tenantId);

    List<KnowledgeSegmentPO> selectByDoc(@Param("docId") long docId);

    List<KnowledgeSegmentPO> searchByKeyword(@Param("tenantId") Long tenantId,
                                             @Param("knowledgeId") Long knowledgeId,
                                             @Param("keyword") String keyword,
                                             @Param("limit") int limit);

    List<KnowledgeVectorHitBO> searchByVector(@Param("tenantId") Long tenantId,
                                                                        @Param("knowledgeId") Long knowledgeId,
                                                                        @Param("queryVector") String queryVector,
                                                                        @Param("limit") int limit);

    int updateEmbedding(@Param("segmentId") long segmentId, @Param("tenantId") long tenantId,
                        @Param("embedding") String embedding, @Param("embeddingModelId") long embeddingModelId);

    int updateByRevision(KnowledgeSegmentPO segment);

    int updateEnabledByDoc(@Param("docId") long docId, @Param("enabled") boolean enabled,
                           @Param("lastUpdaterId") long lastUpdaterId);

    int deleteByDoc(@Param("docId") long docId, @Param("lastUpdaterId") long lastUpdaterId);

    int countByKnowledge(@Param("knowledgeId") long knowledgeId);

    int countByDoc(@Param("docId") long docId);
}
