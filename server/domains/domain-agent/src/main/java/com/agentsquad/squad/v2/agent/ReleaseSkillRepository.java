package com.agentsquad.squad.v2.agent;

import com.agentsquad.squad.v2.model.bo.CompiledSkillSpecBO;
import com.agentsquad.squad.v2.service.SkillService;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;
import io.agentscope.core.skill.util.SkillUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于发布快照与统一文件存储的 AgentScope 原生技能仓库
 * <p>
 * 按企业与发布定格版本从 {@link SkillService}（底层走 {@code FileStorageAdapter}）装载 {@link AgentSkill}，
 * 直接接入 {@code HarnessAgent.Builder#skillRepository}，由底座原生完成技能清单提示词注入与按需加载。
 */
@Slf4j
public class ReleaseSkillRepository implements AgentSkillRepository {
    private final long tenantId;
    private final String source;
    private final Map<String, AgentSkill> skillsByName;

    public ReleaseSkillRepository(long tenantId, List<CompiledSkillSpecBO> specs, SkillService skillService) {
        this.tenantId = tenantId;
        this.source = "squad_tenant_" + tenantId;
        Map<String, AgentSkill> loaded = new LinkedHashMap<>();
        if (specs != null && skillService != null) {
            for (CompiledSkillSpecBO spec : specs) {
                if (spec == null || spec.getSkillCode() == null || spec.getSkillVersionId() == null) {
                    continue;
                }
                try {
                    AgentSkill skill = loadSkill(tenantId, spec, skillService);
                    loaded.put(skill.getName(), skill);
                } catch (RuntimeException failure) {
                    log.warn("装载发布快照技能失败，tenantId={}，skillCode={}，versionId={}",
                            tenantId, spec.getSkillCode(), spec.getSkillVersionId(), failure);
                }
            }
        }
        this.skillsByName = Map.copyOf(loaded);
    }

    private AgentSkill loadSkill(long tenantId, CompiledSkillSpecBO spec, SkillService skillService) {
        Map<String, String> allFiles = skillService.readVersionFiles(tenantId, spec.getSkillVersionId());
        String entryFile = (spec.getEntryFile() == null || spec.getEntryFile().isBlank())
                ? "SKILL.md" : spec.getEntryFile();
        String skillMd = allFiles.get(entryFile);
        Map<String, String> resources = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : allFiles.entrySet()) {
            if (!entry.getKey().equals(entryFile)) {
                resources.put(entry.getKey(), entry.getValue());
            }
        }
        if (skillMd != null && !skillMd.isBlank()) {
            return SkillUtil.createFrom(skillMd, resources, source);
        }
        String desc = (spec.getDescription() == null || spec.getDescription().isBlank())
                ? spec.getTitle() : spec.getDescription();
        return new AgentSkill(spec.getSkillCode(), desc, desc, resources, source);
    }

    public boolean isEmpty() {
        return skillsByName.isEmpty();
    }

    @Override
    public AgentSkill getSkill(String name) {
        AgentSkill skill = skillsByName.get(name);
        if (skill == null) {
            throw new IllegalArgumentException("Skill not found: " + name);
        }
        return skill;
    }

    @Override
    public List<String> getAllSkillNames() {
        return new ArrayList<>(skillsByName.keySet());
    }

    @Override
    public List<AgentSkill> getAllSkills() {
        return new ArrayList<>(skillsByName.values());
    }

    @Override
    public boolean save(List<AgentSkill> skills, boolean force) {
        return false;
    }

    @Override
    public boolean delete(String skillName) {
        return false;
    }

    @Override
    public boolean skillExists(String skillName) {
        return skillsByName.containsKey(skillName);
    }

    @Override
    public AgentSkillRepositoryInfo getRepositoryInfo() {
        return new AgentSkillRepositoryInfo("squad_file_storage", "tenant:" + tenantId, false);
    }

    @Override
    public String getSource() {
        return source;
    }

    @Override
    public void setWriteable(boolean writeable) {
        // 发布快照技能仓库只读
    }

    @Override
    public boolean isWriteable() {
        return false;
    }
}
