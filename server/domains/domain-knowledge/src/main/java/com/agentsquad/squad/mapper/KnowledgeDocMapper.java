package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.po.KnowledgeDocPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识库文档访问
 * <p>
 * 文档列表、索引状态条件迁移、文档计数与逻辑删除写在 Mapper XML。
 */
@Mapper
public interface KnowledgeDocMapper extends BaseMapper<KnowledgeDocPO> {
    List<KnowledgeDocPO> selectByKnowledge(@Param("knowledgeId") long knowledgeId);

    KnowledgeDocPO selectActiveById(@Param("docId") long docId, @Param("tenantId") Long tenantId);

    KnowledgeDocPO selectBySourceKey(@Param("knowledgeId") long knowledgeId, @Param("sourceKey") String sourceKey);

    List<KnowledgeDocPO> selectByRoles(@Param("tenantId") Long tenantId,
                                       @Param("knowledgeIds") List<Long> knowledgeIds,
                                       @Param("roles") List<String> roles);

    List<KnowledgeDocPO> selectActiveByIds(@Param("tenantId") Long tenantId,
                                           @Param("docIds") List<Long> docIds);

    int updateByRevision(KnowledgeDocPO doc);

    int updateBundleDoc(KnowledgeDocPO doc);

    int updateIndexStatus(KnowledgeDocPO doc);

    int updateEnabledByRevision(KnowledgeDocPO doc);

    int softDeleteByRevision(KnowledgeDocPO doc);

    int countByKnowledge(@Param("knowledgeId") long knowledgeId);
}
