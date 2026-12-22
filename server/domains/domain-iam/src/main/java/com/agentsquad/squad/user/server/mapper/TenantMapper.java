package com.agentsquad.squad.user.server.mapper;

import com.agentsquad.squad.user.api.enums.TenantStatus;
import com.agentsquad.squad.user.server.model.bo.TenantBO;
import com.agentsquad.squad.user.server.model.po.TenantPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 企业租户数据访问
 * <p>
 * 单表 CRUD 走 BaseMapper，统计投影与条件更新集中在对应 XML。
 */
@Mapper
public interface TenantMapper extends BaseMapper<TenantPO> {
    Long nextTenantId();

    List<TenantBO> tenantList(@Param("keyword") String keyword, @Param("status") TenantStatus status);

    List<TenantBO> tenantOptions();

    TenantBO tenantDetail(@Param("tenantId") Long tenantId);

    int updateTenant(@Param("tenantId") Long tenantId, @Param("tenantCode") String tenantCode,
                     @Param("tenantName") String tenantName, @Param("revision") Long revision,
                     @Param("actor") Long actor);

    int updateTenantStatus(@Param("tenantId") Long tenantId, @Param("status") TenantStatus status,
                           @Param("revision") Long revision, @Param("actor") Long actor);
}