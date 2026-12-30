package com.agentsquad.squad.mapper;

import com.agentsquad.squad.model.bo.ModelUsageCountBO;
import com.agentsquad.squad.model.po.ModelConfigPO;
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
    List<ModelConfigPO> selectActiveList(@Param("tenantId") Long tenantId);

    ModelConfigPO selectActiveByModelId(@Param("modelId") long modelId, @Param("tenantId") Long tenantId);

    ModelConfigPO selectDefaultReadyModel(@Param("tenantId") long tenantId);

    List<ModelConfigPO> selectReadyEnabledList(@Param("tenantId") long tenantId);

    int updateByRevision(ModelConfigPO model);

    int updateStatusByRevision(ModelConfigPO model);

    int clearDefaultAll(@Param("tenantId") long tenantId, @Param("lastUpdaterId") long lastUpdaterId,
                        @Param("lastUpdaterName") String lastUpdaterName);

    int setDefaultByRevision(ModelConfigPO model);

    int softDeleteByRevision(ModelConfigPO model);

    int countActiveAgentUsages(@Param("modelId") long modelId, @Param("tenantId") long tenantId);

    int countKnowledgeUsages(@Param("modelId") long modelId, @Param("activeOnly") boolean activeOnly);

    List<ModelUsageCountBO> countActiveAgentUsagesBatch(@Param("modelIds") List<Long> modelIds,
                                                        @Param("tenantId") Long tenantId);

    String selectMaxCodeByPrefix(@Param("prefix") String prefix);
}