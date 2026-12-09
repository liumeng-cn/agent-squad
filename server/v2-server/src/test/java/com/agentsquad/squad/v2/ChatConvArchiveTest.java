package com.agentsquad.squad.v2;

import com.agentsquad.squad.common.bo.CurrentUserBO;
import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import com.agentsquad.squad.v2.mapper.ChatConvMapper;
import com.agentsquad.squad.v2.po.ChatConvPO;
import com.agentsquad.squad.v2.service.ChatConvService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 对话归档时间显式落库验证
 * <p>
 * 真实解析 Mapper XML 验证取消归档显式写 NULL；服务层验证影响行数为 0 时按不存在处理，不连接数据库。
 */
class ChatConvArchiveTest {

    @Test
    void updateArchiveTimeSqlWritesNullExplicitly() throws IOException {
        MybatisConfiguration configuration = new MybatisConfiguration();
        String resource = "mapper/ChatConvMapper.xml";
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration
                .getMappedStatement("com.agentsquad.squad.v2.mapper.ChatConvMapper.updateArchiveTime");

        Map<String, Object> params = new HashMap<>();
        params.put("id", 11L);
        params.put("userId", 7L);
        params.put("archivedAt", null);
        BoundSql boundSql = statement.getBoundSql(params);

        assertThat(boundSql.getSql()).contains("archived_at = ?");
        assertThat(boundSql.getParameterMappings()).extracting(ParameterMapping::getProperty).contains("archivedAt");
    }

    @Test
    void unarchiveClearsArchiveTimeAndRejectsMissingRow() {
        CurrentUserBO user = new CurrentUserBO();
        user.setUserId("7");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(IdentityAssertion.ATTRIBUTE, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            ChatConvMapper mapper = mock(ChatConvMapper.class);
            ChatConvPO conv = new ChatConvPO();
            conv.setId(11L);
            conv.setUserId(7L);
            conv.setConvId("conv-1");
            conv.setArchivedAt(Instant.now());
            when(mapper.selectOne(any())).thenReturn(conv);
            when(mapper.updateArchiveTime(11L, 7L, null)).thenReturn(0);

            ChatConvService service = new ChatConvService();
            ReflectionTestUtils.setField(service, "mapper", mapper);

            assertThatThrownBy(() -> service.unarchive("conv-1"))
                    .isInstanceOfSatisfying(BusinessException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ApiCode.NOT_FOUND));
            verify(mapper).updateArchiveTime(11L, 7L, null);

            when(mapper.updateArchiveTime(11L, 7L, null)).thenReturn(1);
            service.unarchive("conv-1");
            verify(mapper, times(2)).updateArchiveTime(11L, 7L, null);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}