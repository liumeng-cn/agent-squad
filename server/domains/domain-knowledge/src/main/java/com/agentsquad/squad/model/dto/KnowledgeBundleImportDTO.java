package com.agentsquad.squad.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 渐进式知识包导入请求
 * <p>
 * 指定目标知识库与本地知识包目录路径，控制是否自动触发向量索引及是否导入参考级画板连线。
 */
@Data
public class KnowledgeBundleImportDTO {
    /**
     * 目标知识库业务ID
     */
    @NotNull(message = "目标知识库不能为空")
    private Long knowledgeId;

    /**
     * 本地知识包目录绝对路径
     */
    @NotBlank(message = "知识包目录路径不能为空")
    private String bundlePath;

    /**
     * 是否为新增或变更文档自动提交异步向量索引
     */
    private Boolean autoIndex = Boolean.TRUE;

    /**
     * 是否将 board-edges.json 作为参考级关系入库
     */
    private Boolean includeBoardEdges = Boolean.FALSE;
}
