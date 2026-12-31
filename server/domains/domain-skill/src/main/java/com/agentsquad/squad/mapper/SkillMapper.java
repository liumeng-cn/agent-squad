package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.po.SkillPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 技能目录访问
 * <p>
 * 列表、按标识查询、带修订号的条件更新与逻辑删除写在 Mapper XML。
 */
@Mapper
public interface SkillMapper extends BaseMapper<SkillPO> {
    List<SkillPO> selectActiveList(@Param("tenantId") Long tenantId);

    SkillPO selectActiveById(@Param("skillId") long skillId, @Param("tenantId") Long tenantId);

    SkillPO selectActiveByCode(@Param("skillCode") String skillCode, @Param("tenantId") Long tenantId);

    List<SkillPO> selectActiveListByCode(@Param("skillCode") String skillCode, @Param("tenantId") Long tenantId);

    SkillPO selectActiveByPackageName(@Param("packageName") String packageName, @Param("tenantId") Long tenantId);

    String selectLatestCodeByPrefix(@Param("prefix") String prefix);

    List<SkillPO> selectActiveByIds(@Param("tenantId") long tenantId, @Param("skillIds") List<Long> skillIds);

    int updateByRevision(SkillPO skill);

    int updatePackageByRevision(SkillPO skill);

    int updateStatusByRevision(SkillPO skill);

    int softDeleteByRevision(SkillPO skill);
}
