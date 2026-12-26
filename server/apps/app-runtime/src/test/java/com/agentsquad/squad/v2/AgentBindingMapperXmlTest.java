package com.agentsquad.squad.v2;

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
 * Agent 统一绑定 Mapper XML 解析验证
 * <p>
 * 真实解析 AgentBindingMapper.xml 并生成 BoundSql，验证 foreach 集合名与接口 @Param 对齐，不连接数据库。
 */
class AgentBindingMapperXmlTest {

    @Test
    void selectToolCandidatesBindsToolIdsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentBindingMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentBindingMapper.selectToolCandidates");

        BoundSql boundSql = statement.getBoundSql(Map.of("toolIds", List.of(20L, 21L)));

        assertThat(boundSql.getSql()).contains("FROM squad.sq_cfg_tool t");
        assertThat(boundSql.getParameterMappings()).hasSize(2);
    }

    @Test
    void selectSubagentCandidatesBindsSubagentIdsParam() throws IOException {
        MybatisConfiguration configuration = parse("mapper/AgentBindingMapper.xml");
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.AgentBindingMapper.selectSubagentCandidates");

        BoundSql boundSql = statement.getBoundSql(Map.of("subagentIds", List.of(30L, 31L)));

        assertThat(boundSql.getSql()).contains("FROM squad.sq_cfg_agent sub");
        assertThat(boundSql.getParameterMappings()).hasSize(2);
    }

    private MybatisConfiguration parse(String resource) throws IOException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }
}
