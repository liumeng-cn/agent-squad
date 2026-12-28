package com.agentsquad.squad.v2.model.dto;

import lombok.Data;

import java.util.List;

/**
 * 重试知识来源失败项入参
 * <p>
 * 指定需要重试的来源对象ID集合；为空时默认重试当前来源下全部失败对象。
 */
@Data
public class KnowledgeSourceRetryDTO {
    /**
     * 待重试的来源对象ID列表
     */
    private List<Long> itemIds;
}
