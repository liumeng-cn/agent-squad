package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.model.bo.KnowledgeOutlineDocBO;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库渐进式导航视图
 * <p>
 * 汇聚入口页、业务全景页、本体页与主题页摘要，以及各角色文档数量分布。
 */
@Data
public class KnowledgeOutlineVO {
    /**
     * 入口导航文档列表
     */
    private List<KnowledgeOutlineDocBO> indexDocs = new ArrayList<>();

    /**
     * 业务全景文档列表
     */
    private List<KnowledgeOutlineDocBO> overviewDocs = new ArrayList<>();

    /**
     * 实体本体文档列表
     */
    private List<KnowledgeOutlineDocBO> ontologyDocs = new ArrayList<>();

    /**
     * 主题汇总文档列表
     */
    private List<KnowledgeOutlineDocBO> topicDocs = new ArrayList<>();

    /**
     * 按文档角色统计的数量
     */
    private Map<String, Integer> roleCounts = new LinkedHashMap<>();
}
