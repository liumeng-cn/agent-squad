package com.agentsquad.squad.v2.po;

import com.agentsquad.squad.v2.bo.ModelCapabilitiesBO;
import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.ModelProvider;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 一级模型配置
 * <p>
 * 映射 sq_model_config，维护 OpenAI 兼容模型的连接参数、多模态能力声明、默认模型标记、启停与就绪状态和逻辑删除标记。
 */
@Data
@TableName(value = "sq_model_config", schema = "squad_chat", autoResultMap = true)
public class ModelConfigPO {
    /**
     * 内部存储主键，不对外暴露
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 模型业务ID
     */
    private Long modelId;

    /**
     * 所属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * 系统自动生成的模型编码
     */
    private String modelCode;

    /**
     * 后台展示名称
     */
    private String modelName;

    /**
     * 模型用途说明
     */
    private String description;

    /**
     * 模型供应商
     */
    private ModelProvider provider;

    /**
     * OpenAI 兼容接口地址
     */
    private String baseUrl;

    /**
     * 上游真实模型标识
     */
    private String modelIdentifier;

    /**
     * 模型访问密钥，接口回显脱敏
     */
    private String apiKey;

    /**
     * 采样温度，为空时使用模型默认值
     */
    private BigDecimal temperature;

    /**
     * 单次最大输出 Token 数，为空时不限
     */
    private Integer maxTokens;

    /**
     * 请求超时秒数
     */
    private Integer timeoutSeconds;

    /**
     * 是否开启深度思考模式
     */
    private Boolean enableThinking;

    /**
     * 是否显式声明支持图片输入
     */
    private Boolean supportsImageInput = Boolean.FALSE;

    /**
     * 模型能力声明
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private ModelCapabilitiesBO capabilitiesJson;

    /**
     * 多模态调用参数
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private ModelMultimodalParamsBO multimodalParamsJson;

    /**
     * 是否为平台默认模型
     */
    private Boolean isDefault;

    /**
     * 启停状态
     */
    private ConfigStatus status;

    /**
     * 就绪状态
     */
    private ConfigReadiness readiness;

    /**
     * 编辑乐观锁修订号
     */
    private Long revision;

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