package com.agentsquad.squad.service;

import com.agentsquad.squad.model.bo.TenantModelChangedEvent;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 运行时模型版本缓存失效通知
 * <p>
 * 管理端（app-admin）修改或切换企业默认模型并在事务提交后，递增 Redis 共享版本号，
 * 通知独立的运行时服务（app-runtime）在下一次对话前自动热重建 Agent 运行时实例。
 */
@Slf4j
@Service
public class RuntimeModelCacheInvalidationService {
    public static final String KEY_PREFIX = "squad:runtime:model-version:";

    public static final String GLOBAL_KEY = KEY_PREFIX + "global";

    @Resource
    private StringRedisTemplate redis;

    /**
     * 事务提交后递增企业模型版本号；涉及全局共享(0)或默认平台(100001)时同步递增全局版本号以联动回退企业刷新
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTenantModelChanged(TenantModelChangedEvent event) {
        if (event == null || event.getTenantId() == null || redis == null) {
            return;
        }
        try {
            redis.opsForValue().increment(KEY_PREFIX + event.getTenantId());
            if (event.getTenantId() == 0L || event.getTenantId() == 100001L) {
                redis.opsForValue().increment(GLOBAL_KEY);
            }
        } catch (RuntimeException exception) {
            log.warn("运行时模型版本键更新失败，tenantId={}，reason={}", event.getTenantId(), event.getReason(), exception);
        }
    }
}
