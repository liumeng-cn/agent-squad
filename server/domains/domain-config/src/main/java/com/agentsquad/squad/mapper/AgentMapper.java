package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.AgentSummaryBO;
import com.agentsquad.squad.model.bo.ConfigUsageBO;
import com.agentsquad.squad.model.po.AgentPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Agent 配置访问
 */
@Mapper
public interface AgentMapper extends BaseMapper<AgentPO> {
    List<AgentSummaryBO> selectSummaries(@Param("agentId") Long agentId, @Param("tenantId") Long tenantId);

    List<ConfigUsageBO> selectUsages(@Param("agentId") long agentId);

    int updateConfig(AgentPO agent);

    int advanceRevision(AgentPO agent);

    int switchRelease(AgentPO agent);

    int updateStatus(AgentPO agent);

    int softDelete(AgentPO agent);

    int clearActiveForTenant(@Param("tenantId") Long tenantId, @Param("excludeAgentId") Long excludeAgentId,
                             @Param("updaterId") Long updaterId);

    int activateForTenantByRevision(@Param("tenantId") Long tenantId, @Param("agentId") Long agentId,
                                    @Param("revision") long revision, @Param("updaterId") Long updaterId);

    AgentPO selectActiveMasterByTenant(@Param("tenantId") Long tenantId);

    int confirmEnabledReady(@Param("agentId") long agentId);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}
