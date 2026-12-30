package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.po.KnowledgeRelationPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识库实体关系访问
 * <p>
 * 提供按知识库查询、幂等键查找、实体模糊匹配与批量软删除能力。
 */
@Mapper
public interface KnowledgeRelationMapper extends BaseMapper<KnowledgeRelationPO> {
    List<KnowledgeRelationPO> selectByKnowledge(@Param("tenantId") Long tenantId,
                                                @Param("knowledgeId") long knowledgeId);

    List<KnowledgeRelationPO> selectByKnowledgeIds(@Param("tenantId") Long tenantId,
                                                   @Param("knowledgeIds") List<Long> knowledgeIds);

    KnowledgeRelationPO selectByKey(@Param("knowledgeId") long knowledgeId,
                                    @Param("relationKey") String relationKey);

    List<KnowledgeRelationPO> selectByEntityNames(@Param("tenantId") Long tenantId,
                                                  @Param("knowledgeIds") List<Long> knowledgeIds,
                                                  @Param("entityNames") List<String> entityNames);

    int updateByRevision(KnowledgeRelationPO relation);

    int softDeleteMissingKeys(@Param("knowledgeId") long knowledgeId,
                              @Param("activeKeys") List<String> activeKeys,
                              @Param("updaterId") long updaterId);
}
