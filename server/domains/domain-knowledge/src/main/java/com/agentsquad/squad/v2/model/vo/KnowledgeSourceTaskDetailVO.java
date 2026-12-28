package com.agentsquad.squad.v2.model.vo;

import lombok.Data;

import java.util.List;

/**
 * 知识来源任务详情视图
 * <p>
 * 聚合任务进度、来源配置以及该来源下已发现的对象账本列表。
 */
@Data
public class KnowledgeSourceTaskDetailVO {
    private KnowledgeSourceTaskVO task;
    private KnowledgeSourceVO source;
    private List<KnowledgeSourceItemVO> items;
}
