package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeDocPO;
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

    int updateByRevision(KnowledgeDocPO doc);

    int updateIndexStatus(KnowledgeDocPO doc);

    int updateEnabledByRevision(KnowledgeDocPO doc);

    int softDeleteByRevision(KnowledgeDocPO doc);

    int countByKnowledge(@Param("knowledgeId") long knowledgeId);
}
