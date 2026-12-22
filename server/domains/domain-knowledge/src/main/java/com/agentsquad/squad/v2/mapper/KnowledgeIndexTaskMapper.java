package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.KnowledgeIndexTaskPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 知识库索引任务访问
 * <p>
 * 任务领取用带预期状态的条件更新保证多实例并发下只有一个领取者；看门狗超时回收同样走条件更新。
 */
@Mapper
public interface KnowledgeIndexTaskMapper extends BaseMapper<KnowledgeIndexTaskPO> {
    List<KnowledgeIndexTaskPO> selectPending(@Param("limit") int limit);

    KnowledgeIndexTaskPO selectLatestByDoc(@Param("docId") long docId);

    int claimTask(KnowledgeIndexTaskPO task);

    int updateStage(KnowledgeIndexTaskPO task);

    int finishTask(KnowledgeIndexTaskPO task);

    int resetStaleTasks(@Param("staleBefore") Instant staleBefore, @Param("maxRetry") int maxRetry,
                        @Param("limit") int limit);
}
