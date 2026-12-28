package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeSourcePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识来源配置访问
 * <p>
 * 负责知识来源的查询与按修订号条件更新，禁止悲观锁。
 */
@Mapper
public interface KnowledgeSourceMapper extends BaseMapper<KnowledgeSourcePO> {
    List<KnowledgeSourcePO> selectByKnowledge(@Param("knowledgeId") long knowledgeId);

    KnowledgeSourcePO selectActiveById(@Param("sourceId") long sourceId, @Param("tenantId") Long tenantId);

    int updateStatusByRevision(KnowledgeSourcePO source);
}
