package com.agentsquad.squad.user.server.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.enums.RbacOperation;
import com.agentsquad.squad.user.api.enums.RbacStatus;
import com.agentsquad.squad.user.server.mapper.RbacMapper;
import com.agentsquad.squad.user.server.mapper.RoleMapper;
import com.agentsquad.squad.user.server.model.dto.RbacStatusDTO;
import com.agentsquad.squad.user.server.model.dto.RoleAuthorizationDTO;
import com.agentsquad.squad.user.server.model.dto.RoleCreateDTO;
import com.agentsquad.squad.user.server.model.dto.RoleUpdateDTO;
import com.agentsquad.squad.user.server.model.po.RolePO;
import com.agentsquad.squad.user.server.model.vo.RoleVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 管理角色维护
 * <p>
 * 角色资料、菜单与功能权限变更同事务提交并立即生效，使用行级乐观锁防止并发覆盖。
 */
@Service
@Slf4j
public class RoleService {
    @Resource
    private RbacMapper mapper;

    @Resource
    private RoleMapper roles;

    @Resource
    private PermissionService access;

    @Resource
    private ManagementQueryService queries;

    @Resource
    private MenuAuthorizationService authorization;

    /**
     * 创建管理角色
     */
    @Transactional
    public RoleVO create(RoleCreateDTO request) {
        access.require(PermissionCode.ROLE_CREATE);
        RolePO role = new RolePO();
        role.setRoleId(UUID.randomUUID().toString().replace("-", ""));
        role.setCode(request.getCode());
        role.setName(request.getName().strip());
        role.setDescription(request.getDescription().strip());
        role.setStatus(RbacStatus.ACTIVE);
        role.setBuiltIn(false);
        role.setVersion(0L);
        role.setCreatorId(access.actor());
        role.setLastUpdaterId(access.actor());
        try {
            roles.insert(role);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(ApiCode.CONFLICT, "角色编码已存在");
        }
        writeLog(RbacOperation.ROLE_CREATE, role.getRoleId(), "创建角色");
        return queries.role(role.getRoleId());
    }

    /**
     * 修改角色资料
     */
    @Transactional
    public RoleVO update(String roleId, RoleUpdateDTO request) {
        RolePO role = requireEditable(roleId, request.getVersion(), PermissionCode.ROLE_UPDATE);
        role.setName(request.getName().strip());
        role.setDescription(request.getDescription().strip());
        if (mapper.updateRole(role, access.actor()) != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "角色已变更，请刷新");
        }
        writeLog(RbacOperation.ROLE_EDIT, roleId, "修改角色资料");
        return queries.role(roleId);
    }

    /**
     * 切换角色状态
     */
    @Transactional
    public RoleVO status(String roleId, RbacStatusDTO request) {
        requireEditable(roleId, request.getVersion(),
                request.getStatus() == RbacStatus.ACTIVE ? PermissionCode.ROLE_ENABLE : PermissionCode.ROLE_DISABLE);
        if (request.getStatus() == RbacStatus.ACTIVE) {
            authorization.validate(authorization.roleMenus(roleId), mapper.rolePermissions(roleId));
        }
        mapper.updateRoleStatus(roleId, request.getStatus(), access.actor());
        writeLog(RbacOperation.ROLE_STATUS, roleId, request.getStatus().name());
        return queries.role(roleId);
    }

    /**
     * 保存角色授权并立即生效
     */
    @Transactional
    public RoleVO authorization(String roleId, RoleAuthorizationDTO request) {
        requireEditable(roleId, request.getVersion(), PermissionCode.ROLE_UPDATE);
        List<String> menuIds = authorization.validate(request.getMenuIds(), request.getPermissionCodes());
        authorization.replaceAuthorization(roleId, menuIds, request.getPermissionCodes(), request.getVersion());
        writeLog(RbacOperation.ROLE_EDIT, roleId, "更新菜单和功能授权");
        return queries.role(roleId);
    }

    private RolePO requireEditable(String roleId, Long version, PermissionCode permission) {
        access.require(permission);
        RolePO role = mapper.findRole(roleId);
        if (role == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "角色不存在");
        }
        if (Boolean.TRUE.equals(role.getBuiltIn())) {
            throw new BusinessException(ApiCode.FORBIDDEN, "内置平台管理员角色不可修改");
        }
        if (!role.getVersion().equals(version)) {
            throw new BusinessException(ApiCode.CONFLICT, "角色已变更，请刷新后重新确认");
        }
        return role;
    }

    private void writeLog(RbacOperation operation, String roleId, String summary) {
        mapper.insertOperationLog(operation, roleId, summary, access.actor());
        log.info("管理角色变更，operation={}，roleId={}", operation, roleId);
    }
}
