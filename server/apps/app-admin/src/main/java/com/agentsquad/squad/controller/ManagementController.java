package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.common.model.vo.PageVO;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.enums.RbacStatus;
import com.agentsquad.squad.user.api.model.dto.UserTenantAssignDTO;
import com.agentsquad.squad.user.api.model.vo.MenuVO;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.user.server.model.dto.*;
import com.agentsquad.squad.user.server.model.vo.ManagementUserVO;
import com.agentsquad.squad.user.server.model.vo.PermissionVO;
import com.agentsquad.squad.user.server.model.vo.RoleVO;
import com.agentsquad.squad.user.server.service.*;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户平台管理接口
 * <p>
 * 只处理用户角色权限的协议入参；事务、授权生效和最后管理员保护由 Service 承担。
 */
@RestController
@RequestMapping("")
public class ManagementController {
    @Resource
    private ManagementQueryService queries;

    @Resource
    private RoleService roles;

    @Resource
    private UserRoleService members;

    @Resource
    private MenuAuthorizationService authorization;

    @Resource
    private TenantManagementService tenants;

    /**
     * 分页查询用户
     */
    @RequirePermission(PermissionCode.USER_QUERY)
    @PostMapping("/users/page")
    public ApiResult<PageVO<ManagementUserVO>> users(@Valid @RequestBody ManagementPageDTO query) {
        return ApiResult.success(queries.members(query));
    }

    /**
     * 查找已有账号
     */
    @RequirePermission(PermissionCode.USER_QUERY)
    @GetMapping("/users/by-phone")
    public ApiResult<ManagementUserVO> byPhone(@RequestParam String phone) {
        return ApiResult.success(queries.byPhone(phone));
    }

    /**
     * 应用用户角色
     */
    @RequirePermission(PermissionCode.USER_ASSIGN_ROLE)
    @PostMapping("/users/{userId}/roles")
    public ApiResult<ManagementUserVO> memberRoles(@PathVariable String userId, @Valid @RequestBody UserRolesDTO request) {
        return ApiResult.success(members.roles(userId, request));
    }

    /**
     * 分配用户企业
     */
    @RequirePermission(PermissionCode.USER_ASSIGN_TENANT)
    @PostMapping("/users/{userId}/tenant")
    public ApiResult<ManagementUserVO> userTenant(@PathVariable String userId, @Valid @RequestBody UserTenantAssignDTO request) {
        return ApiResult.success(tenants.assignUserTenant(userId, request));
    }

    /**
     * 启用管理资格
     */
    @RequirePermission(PermissionCode.USER_ENABLE)
    @PostMapping("/users/{userId}/enable")
    public ApiResult<ManagementUserVO> usersenable(@PathVariable String userId, @Valid @RequestBody RbacVersionDTO request) {
        RbacStatusDTO status = new RbacStatusDTO();
        status.setVersion(request.getVersion());
        status.setStatus(RbacStatus.ACTIVE);
        return ApiResult.success(members.status(userId, status));
    }

    /**
     * 禁用管理资格
     */
    @RequirePermission(PermissionCode.USER_DISABLE)
    @PostMapping("/users/{userId}/disable")
    public ApiResult<ManagementUserVO> usersdisable(@PathVariable String userId, @Valid @RequestBody RbacVersionDTO request) {
        RbacStatusDTO status = new RbacStatusDTO();
        status.setVersion(request.getVersion());
        status.setStatus(RbacStatus.DISABLED);
        return ApiResult.success(members.status(userId, status));
    }

    /**
     * 分页查询角色
     */
    @RequirePermission(PermissionCode.ROLE_QUERY)
    @PostMapping("/roles/page")
    public ApiResult<PageVO<RoleVO>> roles(@Valid @RequestBody ManagementPageDTO query) {
        return ApiResult.success(queries.roles(query));
    }

    /**
     * 查看角色详情
     */
    @RequirePermission(PermissionCode.ROLE_QUERY)
    @GetMapping("/roles/{roleId}")
    public ApiResult<RoleVO> role(@PathVariable String roleId) {
        return ApiResult.success(queries.role(roleId));
    }

    /**
     * 新增管理角色
     */
    @RequirePermission(PermissionCode.ROLE_CREATE)
    @PostMapping("/roles")
    public ApiResult<RoleVO> createRole(@Valid @RequestBody RoleCreateDTO request) {
        return ApiResult.success(roles.create(request));
    }

    /**
     * 修改角色资料
     */
    @RequirePermission(PermissionCode.ROLE_UPDATE)
    @PostMapping("/roles/{roleId}")
    public ApiResult<RoleVO> updateRole(@PathVariable String roleId, @Valid @RequestBody RoleUpdateDTO request) {
        return ApiResult.success(roles.update(roleId, request));
    }

    /**
     * 启用角色
     */
    @RequirePermission(PermissionCode.ROLE_ENABLE)
    @PostMapping("/roles/{roleId}/enable")
    public ApiResult<RoleVO> rolesenable(@PathVariable String roleId, @Valid @RequestBody RbacVersionDTO request) {
        RbacStatusDTO status = new RbacStatusDTO();
        status.setVersion(request.getVersion());
        status.setStatus(RbacStatus.ACTIVE);
        return ApiResult.success(roles.status(roleId, status));
    }

    /**
     * 禁用角色
     */
    @RequirePermission(PermissionCode.ROLE_DISABLE)
    @PostMapping("/roles/{roleId}/disable")
    public ApiResult<RoleVO> rolesdisable(@PathVariable String roleId, @Valid @RequestBody RbacVersionDTO request) {
        RbacStatusDTO status = new RbacStatusDTO();
        status.setVersion(request.getVersion());
        status.setStatus(RbacStatus.DISABLED);
        return ApiResult.success(roles.status(roleId, status));
    }

    /**
     * 查询可授角色
     */
    @RequirePermission(PermissionCode.USER_QUERY)
    @GetMapping("/users/role-options")
    public ApiResult<List<RoleVO>> roleOptions() {
        return ApiResult.success(queries.roleOptions());
    }

    /**
     * 查询授权树
     */
    @RequirePermission(PermissionCode.ROLE_QUERY)
    @GetMapping("/authorization-tree")
    public ApiResult<List<MenuVO>> tree() {
        return ApiResult.success(authorization.catalogTree());
    }

    /**
     * 查询角色授权
     */
    @RequirePermission(PermissionCode.ROLE_QUERY)
    @GetMapping("/roles/{roleId}/authorization")
    public ApiResult<RoleVO> authorization(@PathVariable String roleId) {
        return ApiResult.success(queries.role(roleId));
    }

    /**
     * 保存角色授权（立即生效）
     */
    @RequirePermission(PermissionCode.ROLE_UPDATE)
    @PostMapping("/roles/{roleId}/authorization")
    public ApiResult<RoleVO> saveAuthorization(@PathVariable String roleId, @Valid @RequestBody RoleAuthorizationDTO request) {
        return ApiResult.success(roles.authorization(roleId, request));
    }

    /**
     * 分页查询权限
     */
    @RequirePermission(PermissionCode.PERMISSION_QUERY)
    @PostMapping("/permissions/page")
    public ApiResult<PageVO<PermissionVO>> permissions(@Valid @RequestBody ManagementPageDTO query) {
        return ApiResult.success(queries.permissions(query));
    }
}
