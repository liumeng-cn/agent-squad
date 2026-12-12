package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.bo.TurnLeaseAcquireBO;
import com.agentsquad.squad.v2.config.properties.TurnLeaseProperties;
import com.agentsquad.squad.v2.enums.TurnLeaseStatus;
import com.agentsquad.squad.v2.mapper.TurnLeaseMapper;
import com.agentsquad.squad.v2.po.TurnLeasePO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分布式 Turn 租约准入测试
 * <p>
 * 用替身验证唯一索引裁决、三重围栏收尾、快路径回滚与心跳失败语义，不依赖真实数据库与 Redis。
 */
class TurnLeaseServiceTest {
    private final TurnLeaseMapper leaseMapper = mock(TurnLeaseMapper.class);

    private final StringRedisTemplate stringRedisTemplate = mock(StringRedisTemplate.class);

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOperations = mock(ValueOperations.class);

    @SuppressWarnings("unchecked")
    private final RedisScript<Long> heartbeatScript = mock(RedisScript.class);

    @SuppressWarnings("unchecked")
    private final RedisScript<Long> releaseScript = mock(RedisScript.class);

    private final TurnLeaseProperties properties = new TurnLeaseProperties();

    private TurnLeaseService service;

    private final AtomicReference<TurnLeasePO> inserted = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        inserted.set(null);
        service = new TurnLeaseService();
        ReflectionTestUtils.setField(service, "leaseMapper", leaseMapper);
        ReflectionTestUtils.setField(service, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(service, "turnLeaseHeartbeatScript", heartbeatScript);
        ReflectionTestUtils.setField(service, "turnLeaseReleaseScript", releaseScript);
        ReflectionTestUtils.setField(service, "properties", properties);
        service.init();
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        doAnswer(invocation -> {
            inserted.set(invocation.getArgument(0));
            return 1;
        }).when(leaseMapper).insertActive(any(TurnLeasePO.class), anyLong());
        when(leaseMapper.findActiveBySession(anyString())).thenAnswer(invocation -> inserted.get());
    }

    @Test
    void 获取租约成功并返回围栏视图() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        var view = service.acquire(command());

        assertThat(view.getFenceToken()).isNotBlank();
        assertThat(view.getStatus()).isEqualTo(TurnLeaseStatus.ACTIVE);
        assertThat(view.getSessionId()).isEqualTo("session-one");
        assertThat(view.getVersion()).isEqualTo(0L);
        verify(leaseMapper).insertActive(any(TurnLeasePO.class), eq(30L));
    }

    @Test
    void 唯一索引冲突转为业务冲突且不写快路径() {
        when(leaseMapper.insertActive(any(TurnLeasePO.class), anyLong()))
                .thenThrow(new DuplicateKeyException("uk_turn_lease_session_active"));

        assertThatThrownBy(() -> service.acquire(command()))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCode()).isEqualTo(ApiCode.CONFLICT));
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void 快路径已有其他持有人时回滚账本() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class))).thenReturn(false);
        when(leaseMapper.updateStatus(anyString(), eq("ACTIVE"), eq(0L), eq("RELEASED"))).thenReturn(1);

        assertThatThrownBy(() -> service.acquire(command()))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCode()).isEqualTo(ApiCode.CONFLICT));
        verify(leaseMapper).updateStatus(anyString(), eq("ACTIVE"), eq(0L), eq("RELEASED"));
    }

    @Test
    void 围栏不匹配的收尾静默跳过() {
        when(leaseMapper.updateStatus(anyString(), eq("ACTIVE"), eq(7L), eq("RELEASED"))).thenReturn(0);

        service.release("session-one", "old-fence", 7L);

        verify(stringRedisTemplate, never()).execute(any(RedisScript.class), any(), any());
    }

    @Test
    void 心跳条件更新失败视为租约丢失() {
        when(leaseMapper.heartbeat(anyString(), eq("ACTIVE"), eq(3L), eq(30L))).thenReturn(0);

        assertThat(service.heartbeat("session-one", "fence-one", 3L)).isFalse();
    }

    private TurnLeaseAcquireBO command() {
        TurnLeaseAcquireBO command = new TurnLeaseAcquireBO();
        command.setTenantId(100001L);
        command.setSessionId("session-one");
        command.setConvId("conversation-one");
        command.setTurnId("interaction-one");
        command.setCreatorId(1L);
        command.setCreatorName("测试用户");
        return command;
    }
}
