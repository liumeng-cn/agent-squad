package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.ModelProvider;
import com.agentsquad.squad.v2.po.ModelConfigPO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模型配置 XML 解析验证
 * <p>
 * 真实解析 Mapper XML 并生成 BoundSql，验证乐观锁条件、默认模型切换与批量统计 foreach 绑定，不连接数据库。
 */
class ModelConfigMapperXmlTest {
    private static final String NAMESPACE = "com.agentsquad.squad.v2.mapper.ModelConfigMapper.";

    @Test
    void activeListOrdersDefaultFirst() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "selectActiveList");

        BoundSql boundSql = statement.getBoundSql(null);

        assertThat(boundSql.getSql()).contains("FROM squad_chat.sq_model_config");
        assertThat(boundSql.getSql().replaceAll("\\s+", " "))
                .contains("ORDER BY is_default DESC, last_update_time DESC");
    }

    @Test
    void activeListTenantFilterIsOptional() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "selectActiveList");

        BoundSql allTenants = statement.getBoundSql(new HashMap<String, Object>());
        assertThat(allTenants.getSql()).doesNotContain("tenant_id = ?");

        Map<String, Object> params = new HashMap<>();
        params.put("tenantId", 100001L);
        BoundSql scoped = statement.getBoundSql(params);
        assertThat(scoped.getSql()).contains("AND tenant_id = ?");
        assertThat(scoped.getParameterMappings()).hasSize(1);
    }

    @Test
    void defaultReadyModelRequiresEnabledReady() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "selectDefaultReadyModel");

        BoundSql boundSql = statement.getBoundSql(null);

        assertThat(boundSql.getSql()).contains("is_default = TRUE");
        assertThat(boundSql.getSql()).contains("status = 'ENABLED'");
        assertThat(boundSql.getSql()).contains("readiness = 'READY'");
    }

    @Test
    void updateByRevisionBindsOptimisticCondition() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "updateByRevision");

        BoundSql boundSql = statement.getBoundSql(formRow());

        assertThat(boundSql.getSql()).contains("UPDATE squad_chat.sq_model_config");
        assertThat(boundSql.getSql()).contains("revision + 1");
        assertThat(boundSql.getSql()).contains("AND revision = ?");
        assertThat(boundSql.getSql()).contains("AND tenant_id = ?");
        assertThat(boundSql.getParameterMappings()).hasSize(19);
    }

    @Test
    void setDefaultByRevisionGuardsStatusAndReadiness() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "setDefaultByRevision");

        BoundSql boundSql = statement.getBoundSql(revisionRow());

        assertThat(boundSql.getSql()).contains("is_default");
        assertThat(boundSql.getSql()).contains("TRUE");
        assertThat(boundSql.getSql()).contains("AND status = 'ENABLED'");
        assertThat(boundSql.getSql()).contains("AND readiness = 'READY'");
        assertThat(boundSql.getSql()).contains("AND revision = ?");
    }

    @Test
    void clearDefaultAllBindsUpdaterParams() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "clearDefaultAll");

        BoundSql boundSql = statement.getBoundSql(Map.of("tenantId", 100001L, "lastUpdaterId", 1L, "lastUpdaterName", ""));

        assertThat(boundSql.getSql()).contains("is_default");
        assertThat(boundSql.getSql()).contains("FALSE");
        assertThat(boundSql.getSql()).contains("WHERE tenant_id = ?");
        assertThat(boundSql.getParameterMappings()).hasSize(3);
    }

    @Test
    void usageBatchBindsModelIdsParam() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "countActiveAgentUsagesBatch");

        BoundSql boundSql = statement.getBoundSql(Map.of("modelIds", List.of(100L, 101L), "tenantId", 100001L));

        assertThat(boundSql.getSql()).contains("JOIN squad_chat.sq_agent_version av");
        assertThat(boundSql.getSql()).contains("GROUP BY av.model_id");
        assertThat(boundSql.getParameterMappings()).hasSize(3);
    }

    @Test
    void softDeleteBindsRevisionCondition() throws IOException {
        MybatisConfiguration configuration = parse();
        MappedStatement statement = configuration.getMappedStatement(NAMESPACE + "softDeleteByRevision");

        BoundSql boundSql = statement.getBoundSql(revisionRow());

        assertThat(boundSql.getSql()).contains("deleted_at");
        assertThat(boundSql.getSql()).contains("CURRENT_TIMESTAMP");
        assertThat(boundSql.getSql()).contains("AND revision = ?");
        assertThat(boundSql.getParameterMappings()).hasSize(5);
    }

    private MybatisConfiguration parse() throws IOException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        String resource = "mapper/ModelConfigMapper.xml";
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }

    private ModelConfigPO formRow() {
        ModelConfigPO row = revisionRow();
        row.setModelName("本地联调模型");
        row.setDescription("");
        row.setProvider(ModelProvider.LM_STUDIO);
        row.setBaseUrl("http://127.0.0.1:1234/v1");
        row.setModelIdentifier("qwen2.5-7b-instruct");
        row.setApiKey("");
        row.setTimeoutSeconds(60);
        row.setEnableThinking(Boolean.FALSE);
        row.setReadiness(ConfigReadiness.READY);
        return row;
    }

    private ModelConfigPO revisionRow() {
        ModelConfigPO row = new ModelConfigPO();
        row.setModelId(100L);
        row.setRevision(3L);
        row.setStatus(ConfigStatus.ENABLED);
        row.setLastUpdaterId(1L);
        row.setLastUpdaterName("");
        return row;
    }
}