package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 知识来源导入请求
 * <p>
 * 接收网页地址并由服务端抓取正文，统一生成知识库文档与索引任务。
 */
@Data
public class KnowledgeSourceImportDTO {
    @NotNull
    private Long knowledgeId;

    @NotBlank
    private String url;

    private String name;
}
