package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.model.po.SkillPO;
import com.agentsquad.squad.v2.model.po.SkillVersionPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.model.vo.SkillVO;
import com.agentsquad.squad.v2.model.vo.SkillVersionVO;

/**
 * 技能转换
 * <p>
 * 把技能目录与配置版本投影为管理视图，不携带包内文件内容。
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
        view.setLocalPath(skill.getLocalPath());
        view.setLatestVersionId(ConfigRules.text(skill.getLatestVersionId()));
        view.setLatestVersionNo(skill.getLatestVersionNo());
        view.setLatestReadiness(skill.getLatestReadiness());
        view.setEnabled(skill.getStatus() == ConfigStatus.ENABLED);
        view.setRevision(skill.getRevision());
        view.setCreateTime(skill.getCreateTime());
        view.setLastUpdateTime(skill.getLastUpdateTime());
        return view;
    }

    /**
     * 投影为技能版本视图
     */
    public static SkillVersionVO toVersionVO(SkillVersionPO version) {
        SkillVersionVO view = new SkillVersionVO();
        view.setSkillVersionId(ConfigRules.text(version.getSkillVersionId()));
        view.setSkillId(ConfigRules.text(version.getSkillId()));
        view.setVersionNo(version.getVersionNo());
        view.setTitle(version.getTitle());
        view.setDescription(version.getDescription());
        view.setEntryFile(version.getEntryFile());
        view.setPackageSize(version.getPackageSize());
        view.setFileCount(version.getFileCount());
        view.setReadiness(version.getReadiness());
        view.setCreateTime(version.getCreateTime());
        return view;
    }
}
