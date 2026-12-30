package com.agentsquad.squad.service;

/**
 * 配置资源关联引用保护端口
 * <p>
 * 统一在停用或删除知识库、技能等跨模块资源前校验上游 Agent 草稿绑定与线上生效发布快照。
 */
public interface ConfigReferenceGuard {
    /**
     * 校验知识库是否允许停用
     */
    void assertKnowledgeCanDisable(long knowledgeId);

    /**
     * 校验知识库是否允许删除
     */
    void assertKnowledgeCanDelete(long knowledgeId);

    /**
     * 校验技能是否允许停用
     */
    void assertSkillCanDisable(long skillId);

    /**
     * 校验技能是否允许删除
     */
    void assertSkillCanDelete(long skillId);
}
