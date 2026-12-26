package com.agentsquad.squad.controller;

import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.enums.TenantStatus;
import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.model.dto.TenantSaveDTO;
import com.agentsquad.squad.user.api.model.vo.TenantOptionVO;
import com.agentsquad.squad.user.api.model.vo.TenantVO;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.user.server.service.TenantManagementService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 企业租户管理接口
 * <p>
 * 只处理企业维护的协议入参；权限校验、版本冲突与默认企业保护由 Service 承担。
 */
@RestController
@RequestMapping("/tenants")
public class TenantManagementController {
    @Resource
    private TenantManagementService tenants;

    /**
     * 查询企业列表
     */
    @RequirePermission(PermissionCode.TENANT_QUERY)
    @GetMapping
    public ApiResult<List<TenantVO>> list(@RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String status) {
        return ApiResult.success(tenants.list(keyword, status));
    }

    /**
     * 查询企业选项
     */
    @RequirePermission(PermissionCode.TENANT_QUERY)
    @GetMapping("/options")
    public ApiResult<List<TenantOptionVO>> options() {
        return ApiResult.success(tenants.options());
    }

    /**
     * 新增企业
     */
    @RequirePermission(PermissionCode.TENANT_CREATE)
    @PostMapping
    public ApiResult<TenantVO> create(@Valid @RequestBody TenantSaveDTO request) {
        return ApiResult.success(tenants.create(request));
    }

    /**
     * 修改企业
     */
    @RequirePermission(PermissionCode.TENANT_UPDATE)
    @PostMapping("/{tenantId}")
    public ApiResult<TenantVO> update(@PathVariable long tenantId, @Valid @RequestBody TenantSaveDTO request) {
        return ApiResult.success(tenants.update(tenantId, request));
    }

    /**
     * 启用企业
     */
    @RequirePermission(PermissionCode.TENANT_STATUS)
    @PostMapping("/{tenantId}/enable")
    public ApiResult<TenantVO> enable(@PathVariable long tenantId) {
        return ApiResult.success(tenants.changeStatus(tenantId, TenantStatus.ACTIVE.name()));
    }

    /**
     * 停用企业
     */
    @RequirePermission(PermissionCode.TENANT_STATUS)
    @PostMapping("/{tenantId}/disable")
    public ApiResult<TenantVO> disable(@PathVariable long tenantId) {
        return ApiResult.success(tenants.changeStatus(tenantId, TenantStatus.DISABLED.name()));
    }
}