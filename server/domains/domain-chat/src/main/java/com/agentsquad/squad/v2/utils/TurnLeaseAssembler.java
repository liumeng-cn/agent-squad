package com.agentsquad.squad.v2.utils;

import com.agentsquad.squad.v2.model.bo.TurnLeaseAcquireBO;
import com.agentsquad.squad.v2.model.bo.TurnLeaseBO;
import com.agentsquad.squad.v2.enums.TurnLeaseStatus;
import com.agentsquad.squad.v2.model.po.TurnLeasePO;

/**
 * Turn 租约封装
 * <p>
 * 纯内存完成命令到持久化对象、持久化对象到业务视图的转换，不执行任何外部调用。
 */
public final class TurnLeaseAssembler {
    private TurnLeaseAssembler() {
    }

    /**
     * 生成租约快路径键。
     */
    public static String leaseKey(String prefix, String sessionId) {
        return prefix + ":lease:" + sessionId;
    }

    /**
     * 由获取命令封装待插入的活跃租约，到期时刻交由数据库时钟决定。
     */
    public static TurnLeasePO active(TurnLeaseAcquireBO command, String fenceToken, String instanceId) {
        TurnLeasePO lease = new TurnLeasePO();
        lease.setTenantId(command.getTenantId());
        lease.setSessionId(command.getSessionId());
        lease.setConvId(command.getConvId());
        lease.setTurnId(command.getTurnId());
        lease.setRunId(command.getRunId());
        lease.setFenceToken(fenceToken);
        lease.setInstanceId(instanceId);
        lease.setStatus(TurnLeaseStatus.ACTIVE);
        lease.setVersion(0L);
        lease.setCreatorId(command.getCreatorId());
        lease.setCreatorName(command.getCreatorName());
        lease.setLastUpdaterId(command.getCreatorId());
        lease.setLastUpdaterName(command.getCreatorName());
        return lease;
    }

    /**
     * 由持久化对象封装业务视图。
     */
    public static TurnLeaseBO view(TurnLeasePO lease) {
        TurnLeaseBO view = new TurnLeaseBO();
        view.setSessionId(lease.getSessionId());
        view.setConvId(lease.getConvId());
        view.setTurnId(lease.getTurnId());
        view.setRunId(lease.getRunId());
        view.setFenceToken(lease.getFenceToken());
        view.setInstanceId(lease.getInstanceId());
        view.setStatus(lease.getStatus());
        view.setLeaseUntil(lease.getLeaseUntil());
        view.setVersion(lease.getVersion());
        return view;
    }
}
