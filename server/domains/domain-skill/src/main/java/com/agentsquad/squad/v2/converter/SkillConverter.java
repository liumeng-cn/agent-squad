package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.model.po.SkillPO;
import com.agentsquad.squad.v2.model.vo.SkillVO;
import com.agentsquad.squad.v2.utils.ConfigRules;

/**
 * 技能转换
 * <p>
 * 把技能目录投影为管理视图，不携带包内文件内容。
 */
public final class SkillConverter {
    private SkillConverter() {
    }

    /**
     * 投影为技能管理视图
     */
    public static SkillVO toVO(SkillPO skill) {
        SkillVO view = new SkillVO();
        view.setSkillId(ConfigRules.text(skill.getSkillId()));
        view.setTenantId(ConfigRules.text(skill.getTenantId()));
        view.setSkillCode(skill.getSkillCode());
        view.setTitle(skill.getTitle());
        view.setDescription(skill.getDescription());
        view.setLicense(skill.getLicense());
        view.setTags(skill.getTags());
        view.setEntryFile(skill.getEntryFile());
        view.setPackageSize(skill.getPackageSize());
        view.setFileCount(skill.getFileCount());
        view.setPackageFilename(skill.getPackageFilename());
        view.setLatestReadiness(skill.getLatestReadiness());
        view.setEnabled(skill.getStatus() == ConfigStatus.ENABLED);
        view.setRevision(skill.getRevision());
        view.setCreateTime(skill.getCreateTime());
        view.setLastUpdateTime(skill.getLastUpdateTime());
        return view;
    }
}
