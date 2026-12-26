package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.mapper.ModelCallLogMapper;
import com.agentsquad.squad.v2.model.po.ModelCallLogPO;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 模型调用日志写入
 * <p>
 * 只追加不修改，把统一记录模型投影为监控明细；调用方负责异步化与异常吞掉。
 */
@Service
public class ModelCallLogService {
    private static final int MAX_ERROR_LENGTH = 500;

    @Resource
    private ModelCallLogMapper logs;

    /**
     * 落库一条调用明细
     */
    public void append(ModelCallRecordBO record) {
        ModelCallLogPO log = new ModelCallLogPO();
        log.setLogId(IdWorker.getId());
        log.setTenantId(record.getTenantId() != null ? record.getTenantId() : TenantContextUtils.currentTenantId());
        log.setModelId(record.getModelId());
        log.setModelCode(record.getModelCode());
        log.setModelName(record.getModelName());
        log.setProvider(record.getProvider());
        log.setCallType(record.getCallType());
        log.setScene(record.getScene().getCode());
        log.setStatus(record.getStatus());
        log.setInputToken(record.getInputToken());
        log.setOutputToken(record.getOutputToken());
        log.setTotalToken(record.getTotalToken() > 0
                ? record.getTotalToken() : record.getInputToken() + record.getOutputToken());
        log.setDurationMs(record.getDurationMs());
        log.setItemCount(record.getItemCount());
        log.setErrorMessage(truncate(record.getErrorMessage()));
        log.setSessionId(record.getSessionId());
        log.setInteractionId(record.getInteractionId());
        log.setCreatorId(0L);
        log.setCreatorName("");
        logs.insert(log);
    }

    /**
     * 截断错误信息，避免超长堆栈进入日志表
     */
    private String truncate(String message) {
        if (message == null || message.length() <= MAX_ERROR_LENGTH) {
            return message == null ? "" : message;
        }
        return message.substring(0, MAX_ERROR_LENGTH);
    }
}
