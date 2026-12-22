package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.config.properties.ModelCallLogProperties;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.Executor;

/**
 * 模型调用记录器
 * <p>
 * 监控埋点的统一入口：中间件与业务调用点都汇入这里异步落库；监控是旁路能力，
 * 任何记录失败都不能影响主流程，也不能拖慢模型响应。
 */
@Slf4j
@Service
public class ModelCallRecorder {
    @Resource
    private ModelCallLogProperties properties;

    @Resource
    private ModelCallLogService logService;

    @Resource
    private Executor modelCallLogExecutor;

    /**
     * 异步记录一次模型调用
     */
    public void record(ModelCallRecordBO record) {
        if (record == null || !properties.isEnabled()) {
            return;
        }
        try {
            modelCallLogExecutor.execute(() -> persist(record));
        } catch (RuntimeException rejected) {
            persist(record);
        }
    }

    /**
     * 落库并吞掉异常
     */
    private void persist(ModelCallRecordBO record) {
        try {
            logService.append(record);
        } catch (RuntimeException failure) {
            log.warn("模型调用日志写入失败，scene={}，msg={}", record.getScene(), failure.getMessage());
        }
    }
}
