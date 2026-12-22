package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.AgentVersionSkillPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * Agent 配置版本技能关联访问
 * <p>
 * 仅做单表关联维护，使用 BaseMapper 即可；发布定格时的批量读取由调用方按版本过滤。
 */
@Mapper
public interface AgentVersionSkillMapper extends BaseMapper<AgentVersionSkillPO> {
}
