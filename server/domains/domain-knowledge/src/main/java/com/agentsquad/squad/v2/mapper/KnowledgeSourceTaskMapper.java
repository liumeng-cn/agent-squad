package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeSourceTaskPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 知识来源异步任务访问
 * <p>
 * 通过带预期状态与修订号的条件更新实现任务领取、游标推进、结束落库与超时回收。
 */
@Mapper
public interface KnowledgeSourceTaskMapper extends BaseMapper<KnowledgeSourceTaskPO> {
    List<KnowledgeSourceTaskPO> selectByKnowledge(@Param("knowledgeId") long knowledgeId,
                                                  @Param("tenantId") Long tenantId);

    List<KnowledgeSourceTaskPO> selectBySource(@Param("sourceId") long sourceId);

    KnowledgeSourceTaskPO selectActiveById(@Param("taskId") long taskId, @Param("tenantId") Long tenantId);

    KnowledgeSourceTaskPO selectLatestBySource(@Param("sourceId") long sourceId);

    List<KnowledgeSourceTaskPO> selectPending(@Param("limit") int limit);

    int claimTask(KnowledgeSourceTaskPO task);

    int updateProgress(KnowledgeSourceTaskPO task);

    int finishTask(KnowledgeSourceTaskPO task);

    int resetStaleTasks(@Param("staleBefore") Instant staleBefore, @Param("maxRetry") int maxRetry,
                        @Param("limit") int limit);
}
