package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.SkillVersionPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 技能版本访问
 * <p>
 * 版本历史与最新版本查询写在 Mapper XML，新增使用 BaseMapper。
 */
@Mapper
public interface SkillVersionMapper extends BaseMapper<SkillVersionPO> {
    List<SkillVersionPO> selectBySkill(@Param("skillId") long skillId);

    SkillVersionPO selectById(@Param("skillVersionId") long skillVersionId);
}
