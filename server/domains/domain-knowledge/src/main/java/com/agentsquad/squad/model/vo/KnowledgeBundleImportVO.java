package com.agentsquad.squad.model.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 渐进式知识包导入结果
 * <p>
 * 汇总本次幂等导入的新增、更新、跳过文档数、实体关系数及提交索引任务数。
 */
@Data
public class KnowledgeBundleImportVO {
    /**
     * 目标知识库业务ID
     */
    private String knowledgeId;

    /**
     * 新增文档数
     */
    private int createdDocs;

    /**
     * 更新文档数
     */
    private int updatedDocs;

    /**
     * 内容未变化跳过文档数
     */
    private int skippedDocs;

    /**
     * 导入或更新实体关系数
     */
    private int relationsImported;

    /**
     * 提交异步向量索引任务数
     */
    private int indexTasksSubmitted;

    /**
     * 非阻断告警信息
     */
    private List<String> warnings = new ArrayList<>();
}
