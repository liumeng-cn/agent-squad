package com.agentsquad.squad.v2.model.bo;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 企业模型配置变更事件
 * <p>
 * 用于在模型保存、启停、删除或切换默认模型事务提交后，通知运行时注册表驱逐对应企业缓存，
 * 使下一次对话自动按最新模型参数热重建。
 */
@Getter
@AllArgsConstructor
public class TenantModelChangedEvent {
    private final Long tenantId;

    private final Long modelId;

    private final String reason;
}
