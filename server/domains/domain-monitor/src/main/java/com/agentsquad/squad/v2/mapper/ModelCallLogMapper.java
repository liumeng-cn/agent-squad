package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.ModelCallLogPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * 模型调用日志访问
 * <p>
 * 新增使用 BaseMapper；监控总览按租户与时间窗口一次性读出明细，由应用侧聚合出图表结构。
 */
@Mapper
public interface ModelCallLogMapper extends BaseMapper<ModelCallLogPO> {
    List<ModelCallLogPO> selectWindow(@Param("tenantId") Long tenantId, @Param("windowStart") Instant windowStart);
}
