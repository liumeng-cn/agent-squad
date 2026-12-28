package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.bo.AgentDelegationBO;
import com.agentsquad.squad.v2.model.bo.AgentSkillBindingBO;
import com.agentsquad.squad.v2.model.bo.AgentKnowledgeBindingBO;
import com.agentsquad.squad.v2.model.bo.AgentToolBindingBO;
import com.agentsquad.squad.v2.model.bo.SubagentOptionBO;
import com.agentsquad.squad.v2.model.po.AgentBindingPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Agent 统一关联访问
 */
@Mapper
public interface AgentBindingMapper extends BaseMapper<AgentBindingPO> {
    List<AgentToolBindingBO> selectToolBindings(@Param("agentId") long agentId);

    List<AgentDelegationBO> selectDelegations(@Param("agentId") long agentId);

    List<AgentSkillBindingBO> selectSkillBindings(@Param("agentId") long agentId);

    List<AgentKnowledgeBindingBO> selectKnowledgeBindings(@Param("agentId") long agentId);

    List<AgentKnowledgeBindingBO> selectKnowledgeCandidates(@Param("knowledgeIds") List<Long> knowledgeIds);

    List<AgentToolBindingBO> selectToolCandidates(@Param("toolIds") List<Long> toolIds);

    List<AgentDelegationBO> selectSubagentCandidates(@Param("subagentIds") List<Long> subagentIds);

    List<SubagentOptionBO> selectUsableSubagentOptions();

    int deleteByAgentId(@Param("agentId") long agentId);
}
