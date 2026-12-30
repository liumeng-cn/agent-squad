package com.agentsquad.squad.model.vo;

import com.agentsquad.squad.enums.KnowledgeRelationVerification;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 知识库实体关系视图
 * <p>
 * 展示业务实体关联定义、基数、可信度以及可下钻的证据文档标识。
 */
@Data
public class KnowledgeRelationVO {
    /**
     * 关系业务ID
     */
    private String relationId;

    /**
     * 所属知识库业务ID
     */
    private String knowledgeId;

    /**
     * 知识库内幂等关系键
     */
    private String relationKey;

    /**
     * 起点实体名称
     */
    private String subjectName;

    /**
     * 起点实体别名列表
     */
    private List<String> subjectAliases;

    /**
     * 关系谓词
     */
    private String predicate;

    /**
     * 终点实体名称
     */
    private String objectName;

    /**
     * 终点实体别名列表
     */
    private List<String> objectAliases;

    /**
     * 关联键、粒度与业务条件说明
     */
    private String conditionText;

    /**
     * 基数说明
     */
    private String cardinality;

    /**
     * 可信度等级
     */
    private KnowledgeRelationVerification verification;

    /**
     * 证据文档业务ID列表
     */
    private List<String> evidenceDocIds;

    /**
     * 证据文档名称列表
     */
    private List<String> evidenceDocNames;

    /**
     * 原始证据节点标识列表
     */
    private List<String> evidenceTokens;

    /**
     * 扩展元数据
     */
    private Map<String, Object> metaJson;
}
