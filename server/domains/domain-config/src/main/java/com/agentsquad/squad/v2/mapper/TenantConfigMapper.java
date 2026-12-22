package com.agentsquad.squad.v2.mapper;

import com.agentsquad.squad.v2.model.po.TenantConfigPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 企业配置访问
 * <p>
 * 简单写入使用 BaseMapper；按企业读取当前生效配置与带修订号的条件更新写在 Mapper XML。
 */
@Mapper
public interface TenantConfigMapper extends BaseMapper<TenantConfigPO> {
    TenantConfigPO selectActiveByTenantId(@Param("tenantId") long tenantId);

    int updateByRevision(TenantConfigPO config);
}
