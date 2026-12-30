package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.AgentReleaseSummaryBO;
import com.agentsquad.squad.model.po.AgentReleasePO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Master 发布定格快照访问
 */
@Mapper
public interface AgentReleaseMapper extends BaseMapper<AgentReleasePO> {
    int nextReleaseNo(@Param("masterAgentId") long masterAgentId);

    List<AgentReleaseSummaryBO> selectSummaries(@Param("masterAgentId") long masterAgentId);
}
