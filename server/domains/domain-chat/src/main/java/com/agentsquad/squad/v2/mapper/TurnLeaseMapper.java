package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.TurnLeasePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 分布式 Turn 租约访问
 * <p>
 * 获取依赖部分唯一索引裁决并发；释放、心跳与状态迁移一律带围栏、预期状态与版本条件更新。
 */
@Mapper
public interface TurnLeaseMapper extends BaseMapper<TurnLeasePO> {

    /**
     * 插入活跃租约，唯一索引冲突由调用方转为业务冲突。
     */
    int insertActive(@Param("lease") TurnLeasePO lease, @Param("ttlSeconds") Long ttlSeconds);

    /**
     * 读取会话当前活跃租约，供冲突提示与围栏校验使用。
     */
    TurnLeasePO findActiveBySession(@Param("sessionId") String sessionId);

    /**
     * 提交成功后回填真实轮次标识，作为「已启动」标记供终态核对使用。
     */
    int bindTurn(@Param("fenceToken") String fenceToken, @Param("expectedStatus") String expectedStatus,
                 @Param("version") Long version, @Param("turnId") String turnId);

    /**
     * 按围栏、预期状态与版本释放租约，影响行数不符预期即为旧轮次收尾。
     */
    int updateStatus(@Param("fenceToken") String fenceToken, @Param("expectedStatus") String expectedStatus,
                     @Param("version") Long version, @Param("targetStatus") String targetStatus);

    /**
     * 按围栏、预期状态与版本续租，以数据库时钟顺延到期时刻。
     */
    int heartbeat(@Param("fenceToken") String fenceToken, @Param("expectedStatus") String expectedStatus,
                  @Param("version") Long version, @Param("ttlSeconds") Long ttlSeconds);

    /**
     * 以数据库时钟判定租约过期并迁移状态，未过期时影响行数为零。
     */
    int expireStale(@Param("sessionId") String sessionId, @Param("fenceToken") String fenceToken,
                    @Param("version") Long version);
}
