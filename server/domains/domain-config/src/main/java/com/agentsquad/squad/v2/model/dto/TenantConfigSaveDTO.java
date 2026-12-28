package com.agentsquad.squad.v2.model.dto;

import com.agentsquad.squad.v2.model.bo.FeishuConfigBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 企业配置保存请求
 * <p>
 * 每企业仅一条配置，首次保存修订号为 0，之后按修订号条件更新；策略与界面配置缺省使用平台默认。
 */
@Data
public class TenantConfigSaveDTO {
    /**
     * 预期修订号，首次保存时为 0
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 归属企业业务ID，仅平台超管可指定，为空归属当前企业
     */
    private Long tenantId;

    /**
     * 企业类型，当前固定为 ASSISTANT
     */
    @Size(max = 64)
    private String enterpriseType = "ASSISTANT";

    /**
     * 是否开启文件上传能力
     */
    private Boolean fileUploadEnabled = Boolean.FALSE;

    /**
     * 文件上传策略，为空使用平台默认策略
     */
    private FilePolicyBO filePolicyJson;

    /**
     * 前端界面能力配置，为空使用平台默认
     */
    private UiFeatureBO uiFeatureJson;

    /**
     * 企业飞书应用集成配置，为空保留默认或已有密钥
     */
    private FeishuConfigBO feishuConfigJson;

    /**
     * 文件保留天数，0 表示不自动清理
     */
    @Min(0)
    @Max(3650)
    private Integer fileRetentionDays = 90;
}
