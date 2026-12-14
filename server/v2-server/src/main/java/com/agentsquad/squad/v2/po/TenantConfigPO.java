package com.agentsquad.squad.v2.po;

import com.agentsquad.squad.v2.bo.FilePolicyBO;
import com.agentsquad.squad.v2.bo.UiFeatureBO;
import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 企业级文件上传与界面能力配置
 * <p>
 * 映射 sq_tenant_config，维护每企业一条的文件上传开关、上传策略、界面能力与保留天数。
 */
@Data
@TableName(value = "sq_tenant_config", schema = "squad_chat", autoResultMap = true)
public class TenantConfigPO {
    /**
     * 内部存储主键，不对外暴露
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * 企业类型
     */
    private String enterpriseType = "ASSISTANT";

    /**
     * 是否开启文件上传能力
     */
    private Boolean fileUploadEnabled = Boolean.FALSE;

    /**
     * 文件上传策略
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private FilePolicyBO filePolicyJson;

    /**
     * 前端界面能力配置
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private UiFeatureBO uiFeatureJson;

    /**
     * 文件保留天数，0 表示不自动清理
     */
    private Integer fileRetentionDays = 90;

    /**
     * 编辑乐观锁修订号
     */
    private Long revision = 0L;

    /**
     * 创建人业务ID
     */
    private Long creatorId;

    /**
     * 创建人姓名
     */
    private String creatorName;

    /**
     * 创建时间，由数据库默认值填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后更新人业务ID
     */
    private Long lastUpdaterId;

    /**
     * 最后更新人姓名
     */
    private String lastUpdaterName;

    /**
     * 最后更新时间，由数据库维护
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    /**
     * 逻辑删除时间，未删除为空
     */
    private Instant deletedAt;
}
