package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.bo.AgentSummaryBO;
import com.agentsquad.squad.v2.model.bo.ConfigUsageBO;
import com.agentsquad.squad.v2.model.po.AgentPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Agent 目录访问
 * <p>
 * 简单读写使用 BaseMapper；摘要联查、引用查询、切换 Master 发布指针和启停删除按修订号条件更新。
 */
@Mapper
public interface AgentMapper extends BaseMapper<AgentPO> {
    List<AgentSummaryBO> selectSummaries(@Param("agentId") Long agentId, @Param("tenantId") Long tenantId);

    List<ConfigUsageBO> selectUsages(@Param("agentId") long agentId);

    int updateLatest(AgentPO agent);

    int switchRelease(AgentPO agent);

    int updateStatus(AgentPO agent);

    int softDelete(AgentPO agent);

    int clearActiveForTenant(@Param("tenantId") Long tenantId, @Param("updaterId") Long updaterId);

    int activateForTenantByRevision(@Param("tenantId") Long tenantId, @Param("agentId") Long agentId,
                                    @Param("revision") long revision, @Param("updaterId") Long updaterId);

    AgentPO selectActiveMasterByTenant(@Param("tenantId") Long tenantId);

    int confirmEnabledReady(@Param("agentId") long agentId);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}
