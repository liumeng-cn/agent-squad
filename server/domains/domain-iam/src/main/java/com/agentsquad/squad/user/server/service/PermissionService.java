package com.agentsquad.squad.user.server.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.CurrentUserContext;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.model.vo.ManagementAccessVO;
import com.agentsquad.squad.user.api.model.vo.MenuVO;
import com.agentsquad.squad.user.server.mapper.RbacMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 管理权限校验
 * <p>
 * 实时读取生效授权，供方法级权限拦截器与业务层按需校验；普通用户返回空权限。
 */
@Service
public class PermissionService {
    @Resource
    private RbacMapper mapper;

    @Resource
    private MenuAuthorizationService authorization;

    /**
     * 查询管理准入
     */
    public ManagementAccessVO current() {
        List<String> codes = mapper.effectivePermissions(actor());
        List<MenuVO> menus = authorization.effectiveTree(actor());
        boolean allowed = authorization.hasPage(menus);
        ManagementAccessVO result = new ManagementAccessVO();
        result.setCanAccess(allowed);
        result.setMenus(menus);
        result.setPermissionCodes(allowed ? codes : List.of());
        return result;
    }

    /**
     * 校验管理权限
     */
    public void require(PermissionCode permission) {
        ManagementAccessVO access = current();
        if (!access.isCanAccess() || !access.getPermissionCodes().contains(permission.getCode())) {
            throw new BusinessException(ApiCode.FORBIDDEN, "没有该管理操作权限");
        }
    }

    public Long actor() {
        return Long.valueOf(CurrentUserContext.getUserId());
    }

    public Long userId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,17}")) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "用户编号无效");
        }
        return Long.valueOf(value);
    }
}
