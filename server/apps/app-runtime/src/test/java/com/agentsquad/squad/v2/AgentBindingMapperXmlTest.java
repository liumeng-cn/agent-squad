package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.enums.AgentBindingTargetType;
import com.agentsquad.squad.v2.model.po.AgentReleaseItemPO;
import com.agentsquad.squad.v2.model.po.AgentVersionBindingPO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Agent 统一绑定与发布明细批量写入 XML 解析验证
 * <p>
 * 真实解析 Mapper XML 并生成 BoundSql，验证 foreach 集合名与接口 @Param 对齐，不连接数据库。
 */
class AgentBindingMapperXmlTest {

    @Test
    void versionBindingInsertBatchBindsBindingsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentVersionBindingMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentVersionBindingMapper.insertBatch");

        BoundSql boundSql = statement.getBoundSql(Map.of("bindings",
                List.of(toolBindingRow(100L, 20L, 0), subagentBindingRow(100L, 30L, "query_order", 0))));

        assertThat(boundSql.getSql()).contains("INSERT INTO squad.sq_cfg_agent_version_binding");
        assertThat(boundSql.getParameterMappings()).hasSize(20);
    }

    @Test
    void releaseItemInsertBatchBindsItemsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentReleaseItemMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentReleaseItemMapper.insertBatch");

        BoundSql boundSql = statement.getBoundSql(Map.of("items",
                List.of(releaseToolRow(500L, 10L, 100L, 20L, 200L, 0),
                        releaseSubagentRow(500L, 10L, 100L, 30L, 300L, "query_order", 0))));

        assertThat(boundSql.getSql()).contains("INSERT INTO squad.sq_cfg_agent_release_item");
        assertThat(boundSql.getParameterMappings()).hasSize(32);
    }

    private MybatisConfiguration parse(String resource) throws IOException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private AgentVersionBindingPO toolBindingRow(long versionId, long toolId, int sortNo) {
        AgentVersionBindingPO row = new AgentVersionBindingPO();
        row.setTenantId(100001L);
        row.setAgentVersionId(versionId);
        row.setTargetType(AgentBindingTargetType.TOOL);
        row.setTargetId(toolId);
        row.setBindingMeta(Map.of());
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }

    private AgentVersionBindingPO subagentBindingRow(long versionId, long subagentId, String name, int sortNo) {
        AgentVersionBindingPO row = new AgentVersionBindingPO();
        row.setTenantId(100001L);
        row.setAgentVersionId(versionId);
        row.setTargetType(AgentBindingTargetType.SUB_AGENT);
        row.setTargetId(subagentId);
        row.setBindingName(name);
        row.setBindingMeta(Map.of("delegationDescription", "委派说明", "displayAlias", ""));
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }

    private AgentReleaseItemPO releaseToolRow(long releaseId, long ownerId, long ownerVersionId,
                                              long toolId, long toolVersionId, int sortNo) {
        AgentReleaseItemPO row = new AgentReleaseItemPO();
        row.setReleaseId(releaseId);
        row.setOwnerAgentId(ownerId);
        row.setOwnerAgentVersionId(ownerVersionId);
        row.setTargetType(AgentBindingTargetType.TOOL);
        row.setTargetId(toolId);
        row.setTargetVersionId(toolVersionId);
        row.setTargetName("订单查询");
        row.setDisplayAlias("查订单");
        row.setSnapshotJson(Map.of());
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }

    private AgentReleaseItemPO releaseSubagentRow(long releaseId, long ownerId, long ownerVersionId,
                                                  long subagentId, long subagentVersionId, String name, int sortNo) {
        AgentReleaseItemPO row = new AgentReleaseItemPO();
        row.setReleaseId(releaseId);
        row.setOwnerAgentId(ownerId);
        row.setOwnerAgentVersionId(ownerVersionId);
        row.setTargetType(AgentBindingTargetType.SUB_AGENT);
        row.setTargetId(subagentId);
        row.setTargetVersionId(subagentVersionId);
        row.setTargetName("订单子助手");
        row.setDisplayAlias("订单专家");
        row.setBindingName(name);
        row.setSnapshotJson(Map.of("delegationDescription", "委派说明"));
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }
}
