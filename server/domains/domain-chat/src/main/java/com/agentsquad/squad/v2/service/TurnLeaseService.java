package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.TurnLeaseAcquireBO;
import com.agentsquad.squad.v2.model.bo.TurnLeaseBO;
import com.agentsquad.squad.v2.config.properties.TurnLeaseProperties;
import com.agentsquad.squad.v2.enums.TurnLeaseStatus;
import com.agentsquad.squad.v2.mapper.TurnLeaseMapper;
import com.agentsquad.squad.v2.model.po.TurnLeasePO;
import com.agentsquad.squad.v2.utils.TurnFenceGenerator;
import com.agentsquad.squad.v2.utils.TurnLeaseAssembler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 分布式 Turn 租约准入
 * <p>
 * PostgreSQL 账本为权威，部分唯一索引裁决同一会话的并发获取；Redis 快路径仅作加速与围栏比对。
 * 释放、心跳与状态迁移一律带围栏、预期状态与版本三重条件，旧轮次收尾无法影响新轮次。
 */
@Slf4j
@Service
public class TurnLeaseService {
    @Resource
    private TurnLeaseMapper leaseMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedisScript<Long> turnLeaseHeartbeatScript;

    @Resource
    private RedisScript<Long> turnLeaseReleaseScript;

    @Resource
    private TurnLeaseProperties properties;

    private String instanceId;

    @PostConstruct
    void init() {
        instanceId = TurnFenceGenerator.instanceId(properties.getInstanceId());
    }

    /**
     * 获取会话执行租约，冲突时给出明确的业务拒绝。
     */
    public TurnLeaseBO acquire(TurnLeaseAcquireBO command) {
        if (command == null || command.getSessionId() == null || command.getSessionId().isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "会话标识不能为空");
        }
        expireStaleActiveLease(command.getSessionId(), command.getConvId());

        String fenceToken = TurnFenceGenerator.fenceToken(instanceId);
        TurnLeasePO lease = TurnLeaseAssembler.active(command, fenceToken, instanceId);
        try {
            leaseMapper.insertActive(lease, properties.getLeaseTtlSeconds());
        } catch (DuplicateKeyException exception) {
            throw leaseConflict(command.getSessionId(), command.getConvId());
        }

        TurnLeasePO stored = leaseMapper.findActiveBySession(command.getSessionId());
        if (stored == null || !fenceToken.equals(stored.getFenceToken())) {
            rollback(command.getSessionId(), fenceToken, 0L);
            throw leaseConflict(command.getSessionId(), command.getConvId());
        }
        writeFastPath(command.getSessionId(), fenceToken, stored.getVersion());
        log.info("Turn 租约已获取，convId={}，sessionId={}，instanceId={}，fenceToken={}",
                command.getConvId(), command.getSessionId(), instanceId, fenceToken);
        return TurnLeaseAssembler.view(stored);
    }

    /**
     * 按围栏释放租约，影响行数不符预期时静默跳过旧轮次收尾。
     */
    public void release(String sessionId, String fenceToken, Long version) {
        int updated = leaseMapper.updateStatus(fenceToken, TurnLeaseStatus.ACTIVE.name(), version,
                TurnLeaseStatus.RELEASED.name());
        if (updated == 0) {
            log.info("Turn 租约收尾跳过，围栏或版本不匹配，fenceToken={}", fenceToken);
            return;
        }
        releaseFastPathQuietly(sessionId, fenceToken);
        log.info("Turn 租约已释放，sessionId={}，fenceToken={}", sessionId, fenceToken);
    }

    /**
     * 提交成功后回填真实轮次标识，让后续终态核对能区分「已启动」与「刚获取」的租约。
     */
    public void bindTurn(String fenceToken, Long version, String turnId) {
        int updated = leaseMapper.bindTurn(fenceToken, TurnLeaseStatus.ACTIVE.name(), version, turnId);
        if (updated == 0) {
            log.warn("Turn 租约轮次绑定跳过，围栏或版本已变化，fenceToken={}", fenceToken);
            return;
        }
        log.info("Turn 租约已绑定轮次，turnId={}，fenceToken={}", turnId, fenceToken);
    }

    /**
     * 续租并顺延到期时刻，权威账本更新失败即视为租约丢失。
     */
    public boolean heartbeat(String sessionId, String fenceToken, Long version) {
        int updated = leaseMapper.heartbeat(fenceToken, TurnLeaseStatus.ACTIVE.name(), version,
                properties.getLeaseTtlSeconds());
        if (updated == 0) {
            return false;
        }
        try {
            Long result = stringRedisTemplate.execute(turnLeaseHeartbeatScript,
                    List.of(TurnLeaseAssembler.leaseKey(properties.getRedisKeyPrefix(), sessionId)),
                    fenceToken, String.valueOf(properties.getLeaseTtlSeconds()));
            if (result == null || result == 0L) {
                log.warn("Turn 租约快路径续租未命中，sessionId={}，fenceToken={}", sessionId, fenceToken);
            }
        } catch (DataAccessException exception) {
            // 权威账本已续租成功，快路径缺失不影响准入正确性
            log.warn("Turn 租约快路径续租失败，sessionId={}，msg={}", sessionId, exception.getMessage());
        }
        return true;
    }

    /**
     * 读取会话当前活跃租约，供快照与围栏校验使用。
     */
    public TurnLeaseBO activeLease(String sessionId) {
        TurnLeasePO lease = leaseMapper.findActiveBySession(sessionId);
        return lease == null ? null : TurnLeaseAssembler.view(lease);
    }

    public String getInstanceId() {
        return instanceId;
    }

    public long getLeaseTtlSeconds() {
        return properties.getLeaseTtlSeconds();
    }

    public long getHeartbeatIntervalSeconds() {
        return properties.getHeartbeatIntervalSeconds();
    }

    /**
     * 用数据库时钟判定过期并清理，避免多实例时钟漂移误判。
     * 此处只释放准入层账本，原生日志终态核对由恢复扫描器负责。
     */
    private void expireStaleActiveLease(String sessionId, String convId) {
        TurnLeasePO active = leaseMapper.findActiveBySession(sessionId);
        if (active == null) {
            return;
        }
        int expired = leaseMapper.expireStale(sessionId, active.getFenceToken(), active.getVersion());
        if (expired == 0) {
            throw leaseConflict(sessionId, convId);
        }
        releaseFastPathQuietly(sessionId, active.getFenceToken());
        log.info("过期 Turn 租约已清理，convId={}，sessionId={}，fenceToken={}",
                convId, sessionId, active.getFenceToken());
    }

    /**
     * 固定顺序写入快路径：账本插入成功后才写 Redis，失败按围栏回滚账本。
     */
    private void writeFastPath(String sessionId, String fenceToken, Long version) {
        String key = TurnLeaseAssembler.leaseKey(properties.getRedisKeyPrefix(), sessionId);
        try {
            Boolean written = stringRedisTemplate.opsForValue().setIfAbsent(key, fenceToken,
                    properties.getLeaseTtlSeconds(), TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(written)) {
                return;
            }
            log.warn("Turn 租约快路径已存在其他持有人，sessionId={}，fenceToken={}", sessionId, fenceToken);
        } catch (DataAccessException exception) {
            log.warn("Turn 租约快路径写入失败，sessionId={}，fenceToken={}，msg={}",
                    sessionId, fenceToken, exception.getMessage());
            rollback(sessionId, fenceToken, version);
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE, "租约快路径暂不可用，请稍后重试");
        }
        rollback(sessionId, fenceToken, version);
        throw leaseConflict(sessionId, null);
    }

    private void rollback(String sessionId, String fenceToken, Long version) {
        int updated = leaseMapper.updateStatus(fenceToken, TurnLeaseStatus.ACTIVE.name(), version,
                TurnLeaseStatus.RELEASED.name());
        if (updated == 0) {
            log.warn("Turn 租约回滚未生效，围栏或版本已变化，sessionId={}，fenceToken={}", sessionId, fenceToken);
        }
        releaseFastPathQuietly(sessionId, fenceToken);
    }

    private void releaseFastPathQuietly(String sessionId, String fenceToken) {
        try {
            stringRedisTemplate.execute(turnLeaseReleaseScript,
                    List.of(TurnLeaseAssembler.leaseKey(properties.getRedisKeyPrefix(), sessionId)), fenceToken);
        } catch (DataAccessException exception) {
            log.warn("Turn 租约快路径清理失败，sessionId={}，msg={}", sessionId, exception.getMessage());
        }
    }

    private BusinessException leaseConflict(String sessionId, String convId) {
        TurnLeasePO holder = leaseMapper.findActiveBySession(sessionId);
        if (holder != null) {
            log.info("Turn 租约冲突，convId={}，sessionId={}，holderInstanceId={}，activeTurnId={}",
                    convId, sessionId, holder.getInstanceId(), holder.getTurnId());
        }
        return new BusinessException(ApiCode.CONFLICT, "该会话正在其他实例执行，请稍后重试或使用补充要求");
    }
}
