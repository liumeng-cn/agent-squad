package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 知识库召回测试请求
 *
 * 用于管理台验证指定知识空间的关键词和向量混合召回结果。
 */
@Data
public class KnowledgeRetrieveTestDTO {
    @NotNull
    private Long knowledgeId;

    @NotBlank
    private String keyword;

    @Min(1)
    @Max(20)
    private Integer limit = 5;
}
