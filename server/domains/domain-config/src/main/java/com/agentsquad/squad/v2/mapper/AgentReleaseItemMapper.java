package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.AgentReleaseItemPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Master 发布定格统一明细快照 Mapper
 */
@Mapper
public interface AgentReleaseItemMapper extends BaseMapper<AgentReleaseItemPO> {
    int insertBatch(@Param("items") List<AgentReleaseItemPO> items);
}
