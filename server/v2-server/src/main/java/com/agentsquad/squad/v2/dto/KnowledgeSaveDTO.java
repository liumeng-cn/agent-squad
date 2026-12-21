package com.agentsquad.squad.v2.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 知识库保存请求
 * <p>
 * 新增与编辑统一提交，编码由系统生成；向量库与向量模型允许暂存为空，由服务端判定就绪状态。
 */
@Data
public class KnowledgeSaveDTO {
    /**
     * 编辑时的预期修订号，新增时为空
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 归属企业业务ID，为空归属当前企业
     */
    private Long tenantId;

    /**
     * 知识库名称
     */
    @NotBlank
    @Size(max = 120)
    private String knowledgeName;

    /**
     * 知识库描述
     */
    @Size(max = 500)
    private String description = "";

    /**
     * 封面地址
     */
    @Size(max = 500)
    private String coverUrl = "";

    /**
     * 标签，逗号分隔
     */
    @Size(max = 500)
    private String tags = "";

    /**
     * 绑定的向量库业务ID
     */
    private Long vectorStoreId;

    /**
     * 绑定的向量模型业务ID
     */
    private Long embeddingModelId;

    /**
     * 单次召回最大条数
     */
    @Min(1)
    @Max(50)
    private Integer maxResults = 5;

    /**
     * 召回最低分数阈值
     */
    @DecimalMin("0")
    @DecimalMax("1")
    private BigDecimal minScore = BigDecimal.ZERO;
}
