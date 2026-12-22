package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.model.po.AgentVersionSubagentPO;
import com.agentsquad.squad.v2.model.po.AgentVersionToolPO;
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
 * Agent 绑定批量写入 XML 解析验证
 * <p>
 * 真实解析 Mapper XML 并生成 BoundSql，验证 foreach 集合名与接口 @Param 对齐，不连接数据库。
 */
class AgentBindingMapperXmlTest {

    @Test
    void toolInsertBatchBindsBindingsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentVersionToolMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentVersionToolMapper.insertBatch");

        BoundSql boundSql = statement.getBoundSql(Map.of("bindings", List.of(toolRow(100L, 20L, 0), toolRow(100L, 21L, 1))));

        assertThat(boundSql.getSql()).contains("INSERT INTO squad.sq_cfg_agent_version_tool");
        assertThat(boundSql.getParameterMappings()).hasSize(10);
    }

    @Test
    void subagentInsertBatchBindsDelegationsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentVersionSubagentMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentVersionSubagentMapper.insertBatch");

        BoundSql boundSql = statement.getBoundSql(Map.of("delegations",
                List.of(delegationRow(100L, 30L, "query_order", 0), delegationRow(100L, 31L, "query_stock", 1))));

        assertThat(boundSql.getSql()).contains("INSERT INTO squad.sq_cfg_agent_version_subagent");
        assertThat(boundSql.getParameterMappings()).hasSize(16);
    }

    private MybatisConfiguration parse(String resource) throws IOException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private AgentVersionToolPO toolRow(long versionId, long toolId, int sortNo) {
        AgentVersionToolPO row = new AgentVersionToolPO();
        row.setAgentVersionId(versionId);
        row.setToolId(toolId);
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }

    private AgentVersionSubagentPO delegationRow(long versionId, long subagentId, String name, int sortNo) {
        AgentVersionSubagentPO row = new AgentVersionSubagentPO();
        row.setMasterVersionId(versionId);
        row.setSubagentId(subagentId);
        row.setDelegationName(name);
        row.setDelegationDescription("委派说明");
        row.setDisplayAlias("");
        row.setSortNo(sortNo);
        row.setCreatorId(1L);
        row.setLastUpdaterId(1L);
        return row;
    }
}