package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.bo.ModelUsageCountBO;
import com.agentsquad.squad.v2.po.ModelConfigPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 一级模型配置访问
 * <p>
 * 简单读写使用 BaseMapper；默认模型切换、带修订号的条件更新和 Agent 引用统计写在 Mapper XML。
 */
@Mapper
public interface ModelConfigMapper extends BaseMapper<ModelConfigPO> {
    List<ModelConfigPO> selectActiveList();

    ModelConfigPO selectActiveByModelId(@Param("modelId") long modelId);

    ModelConfigPO selectDefaultReadyModel();

    List<ModelConfigPO> selectReadyEnabledList();

    int updateByRevision(ModelConfigPO model);

    int updateStatusByRevision(ModelConfigPO model);

    int clearDefaultAll(@Param("lastUpdaterId") long lastUpdaterId, @Param("lastUpdaterName") String lastUpdaterName);

    int setDefaultByRevision(ModelConfigPO model);

    int softDeleteByRevision(ModelConfigPO model);

    int countActiveAgentUsages(@Param("modelId") long modelId);

    List<ModelUsageCountBO> countActiveAgentUsagesBatch(@Param("modelIds") List<Long> modelIds);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}