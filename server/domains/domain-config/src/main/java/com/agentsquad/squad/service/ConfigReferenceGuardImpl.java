package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.mapper.AgentBindingMapper;
import com.agentsquad.squad.model.bo.ConfigUsageBO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 配置资源关联引用保护实现
 * <p>
 * 统一按「启用/线上发布阻断停用、任意未删除引用阻断删除」标准检查知识库与技能的上游依赖。
 */
@Service
public class ConfigReferenceGuardImpl implements ConfigReferenceGuard {
    @Resource
    private AgentBindingMapper agentBindingMapper;

    /**
     * 校验知识库是否允许停用
     */
    @Override
    public void assertKnowledgeCanDisable(long knowledgeId) {
        assertCanDisable(agentBindingMapper.selectKnowledgeUsages(knowledgeId), "知识库");
    }

    /**
     * 校验知识库是否允许删除
     */
    @Override
    public void assertKnowledgeCanDelete(long knowledgeId) {
        assertCanDelete(agentBindingMapper.selectKnowledgeUsages(knowledgeId), "知识库");
    }

    /**
     * 校验技能是否允许停用
     */
    @Override
    public void assertSkillCanDisable(long skillId) {
        assertCanDisable(agentBindingMapper.selectSkillUsages(skillId), "技能");
    }

    /**
     * 校验技能是否允许删除
     */
    @Override
    public void assertSkillCanDelete(long skillId) {
        assertCanDelete(agentBindingMapper.selectSkillUsages(skillId), "技能");
    }

    private void assertCanDisable(List<ConfigUsageBO> usages, String resourceLabel) {
        List<String> owners = usages.stream()
                .filter(usage -> usage.isActive() || usage.isReleased())
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下启用的 Agent 或线上发布正在使用该" + resourceLabel + "，请先调整关联并重新发布后再停用："
                            + String.join("、", owners));
        }
    }

    private void assertCanDelete(List<ConfigUsageBO> usages, String resourceLabel) {
        List<String> owners = usages.stream()
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下 Agent 仍引用该" + resourceLabel + "，请先解除关联并重新发布后再删除："
                            + String.join("、", owners));
        }
    }
}
