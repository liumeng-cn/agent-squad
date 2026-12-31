package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.ConfigUsageBO;
import com.agentsquad.squad.model.bo.McpServerOptionBO;
import com.agentsquad.squad.model.bo.McpServerSummaryBO;
import com.agentsquad.squad.model.po.McpServerPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * MCP 服务配置访问
 */
@Mapper
public interface McpServerMapper extends BaseMapper<McpServerPO> {
    List<McpServerSummaryBO> selectSummaries(@Param("mcpServerId") Long mcpServerId, @Param("tenantId") Long tenantId);

    List<ConfigUsageBO> selectUsages(@Param("mcpServerId") long mcpServerId);

    List<McpServerOptionBO> selectUsableOptions(@Param("ownerTenantId") Long ownerTenantId);

    int updateConfig(McpServerPO server);

    int updateStatus(McpServerPO server);

    int softDelete(McpServerPO server);

    int confirmEnabledReady(@Param("mcpServerId") long mcpServerId);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}
