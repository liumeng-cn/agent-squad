package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.po.KnowledgePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识库目录访问
 * <p>
 * 简单读写使用 BaseMapper；列表、带修订号的条件更新与逻辑删除写在 Mapper XML。
 */
@Mapper
public interface KnowledgeMapper extends BaseMapper<KnowledgePO> {
    List<KnowledgePO> selectActiveList(@Param("tenantId") Long tenantId);

    KnowledgePO selectActiveById(@Param("knowledgeId") long knowledgeId, @Param("tenantId") Long tenantId);

    KnowledgePO selectActiveByCode(@Param("knowledgeCode") String knowledgeCode, @Param("tenantId") Long tenantId);

    String selectLatestCodeByPrefix(@Param("prefix") String prefix);

    int updateByRevision(KnowledgePO knowledge);

    int updateStatusByRevision(KnowledgePO knowledge);

    int softDeleteByRevision(KnowledgePO knowledge);
}
