package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 知识库索引请求
 * <p>
 * 指定文档提交异步索引任务；重复提交时由服务端按未完成幂等处理。
 */
@Data
public class KnowledgeIndexRequestDTO {
    /**
     * 目标文档业务ID
     */
    @NotNull
    private Long docId;

    /**
     * 是否强制重建已有切片
     */
    private boolean rebuild = false;
}
