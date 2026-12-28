package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.model.bo.FeishuConfigBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import lombok.Data;

import java.time.Instant;

/**
 * 企业配置视图
 * <p>
 * 企业文件上传开关、上传策略、界面能力与保留天数；无记录时返回平台默认视图。
 */
@Data
public class TenantConfigVO {
    /**
     * 所属企业业务ID
     */
    private String tenantId;

    /**
     * 企业类型
     */
    private String enterpriseType;

    /**
     * 是否开启文件上传能力
     */
    private Boolean fileUploadEnabled;

    /**
     * 文件上传策略
     */
    private FilePolicyBO filePolicyJson;

    /**
     * 前端界面能力配置
     */
    private UiFeatureBO uiFeatureJson;

    /**
     * 企业飞书应用集成配置（已脱敏）
     */
    private FeishuConfigBO feishuConfigJson;

    /**
     * 文件保留天数
     */
    private Integer fileRetentionDays;

    /**
     * 编辑乐观锁修订号
     */
    private Long revision;

    /**
     * 创建时间
     */
    private Instant createTime;

    /**
     * 最后更新时间
     */
    private Instant lastUpdateTime;
}
