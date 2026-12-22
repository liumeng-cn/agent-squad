package com.agentsquad.squad.user.server.converter;

import com.agentsquad.squad.user.api.model.vo.TenantOptionVO;
import com.agentsquad.squad.user.api.model.vo.TenantVO;
import com.agentsquad.squad.user.server.model.bo.TenantBO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 企业租户结果转换
 * <p>
 * 只转换查询投影与响应，不包含业务判断和外部调用。
 */
@Mapper
public interface TenantConverter {
    TenantConverter INSTANCE = Mappers.getMapper(TenantConverter.class);

    TenantVO tenant(TenantBO source);

    List<TenantVO> tenants(List<TenantBO> source);

    TenantOptionVO option(TenantBO source);

    List<TenantOptionVO> options(List<TenantBO> source);
}