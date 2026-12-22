package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.AgentVersionBindingPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Agent 配置版本统一关联 Mapper
 */
@Mapper
public interface AgentVersionBindingMapper extends BaseMapper<AgentVersionBindingPO> {
    int insertBatch(@Param("bindings") List<AgentVersionBindingPO> bindings);
}
