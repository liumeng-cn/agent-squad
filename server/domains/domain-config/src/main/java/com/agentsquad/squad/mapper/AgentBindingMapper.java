package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.AgentDelegationBO;
import com.agentsquad.squad.model.bo.AgentSkillBindingBO;
import com.agentsquad.squad.model.bo.AgentKnowledgeBindingBO;
import com.agentsquad.squad.model.bo.AgentToolBindingBO;
import com.agentsquad.squad.model.bo.ConfigUsageBO;
import com.agentsquad.squad.model.bo.SubagentOptionBO;
import com.agentsquad.squad.model.po.AgentBindingPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Agent 统一关联访问
 */
@Mapper
public interface AgentBindingMapper extends BaseMapper<AgentBindingPO> {
    List<AgentToolBindingBO> selectToolBindings(@Param("masterAgentId") long masterAgentId,
                                                @Param("agentId") long agentId);

    List<AgentDelegationBO> selectDelegations(@Param("masterAgentId") long masterAgentId);

    List<AgentSkillBindingBO> selectSkillBindings(@Param("masterAgentId") long masterAgentId,
                                                  @Param("agentId") long agentId);

    List<AgentKnowledgeBindingBO> selectKnowledgeBindings(@Param("masterAgentId") long masterAgentId,
                                                          @Param("agentId") long agentId);

    List<AgentKnowledgeBindingBO> selectKnowledgeCandidates(@Param("knowledgeIds") List<Long> knowledgeIds);

    List<AgentToolBindingBO> selectToolCandidates(@Param("toolIds") List<Long> toolIds);

    List<AgentDelegationBO> selectSubagentCandidates(@Param("subagentIds") List<Long> subagentIds);

    List<SubagentOptionBO> selectUsableSubagentOptions(@Param("ownerTenantId") Long ownerTenantId);

    List<ConfigUsageBO> selectKnowledgeUsages(@Param("knowledgeId") long knowledgeId);

    List<ConfigUsageBO> selectSkillUsages(@Param("skillId") long skillId);

    int deleteByMasterAgentId(@Param("masterAgentId") long masterAgentId);

    int deleteByAgentId(@Param("agentId") long agentId);
}
