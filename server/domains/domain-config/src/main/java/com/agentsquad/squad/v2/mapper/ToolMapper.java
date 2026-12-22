package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.bo.ConfigUsageBO;
import com.agentsquad.squad.v2.model.bo.ToolSummaryBO;
import com.agentsquad.squad.v2.model.po.ToolPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 工具目录访问
 * <p>
 * 简单读写使用 BaseMapper；摘要联查、引用查询和带修订号的条件更新写在 Mapper XML。
 */
@Mapper
public interface ToolMapper extends BaseMapper<ToolPO> {
    List<ToolSummaryBO> selectSummaries(@Param("toolId") Long toolId, @Param("tenantId") Long tenantId);

    List<ConfigUsageBO> selectUsages(@Param("toolId") long toolId);

    int updateLatest(ToolPO tool);

    int updateStatus(ToolPO tool);

    int softDelete(ToolPO tool);

    int confirmEnabledReady(@Param("toolId") long toolId);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}
