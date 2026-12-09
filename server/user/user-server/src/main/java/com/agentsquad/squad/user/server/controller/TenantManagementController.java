package com.agentsquad.squad.user.server.controller;

import com.agentsquad.squad.common.enums.TenantStatus;
import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.dto.TenantSaveDTO;
import com.agentsquad.squad.user.api.vo.TenantOptionVO;
import com.agentsquad.squad.user.api.vo.TenantVO;
import com.agentsquad.squad.user.server.service.TenantManagementService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 企业租户管理接口
 *
 * 只处理企业维护的协议入参；权限校验、版本冲突与默认企业保护由 Service 承担。
 */
@RestController
@RequestMapping("/api/v2/users/management/tenants")
public class TenantManagementController {
    @Resource
    private TenantManagementService tenants;

    /**
     * 查询企业列表
     */
    @GetMapping
    public ApiResult<List<TenantVO>> list(@RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String status) {
        return ApiResult.success(tenants.list(keyword, status));
    }

    /**
     * 查询企业选项
     */
    @GetMapping("/options")
    public ApiResult<List<TenantOptionVO>> options() {
        return ApiResult.success(tenants.options());
    }

    /**
     * 新增企业
     */
    @PostMapping
    public ApiResult<TenantVO> create(@Valid @RequestBody TenantSaveDTO request) {
        return ApiResult.success(tenants.create(request));
    }

    /**
     * 修改企业
     */
    @PutMapping("/{tenantId}")
    public ApiResult<TenantVO> update(@PathVariable long tenantId, @Valid @RequestBody TenantSaveDTO request) {
        return ApiResult.success(tenants.update(tenantId, request));
    }

    /**
     * 启用企业
     */
    @PostMapping("/{tenantId}/enable")
    public ApiResult<TenantVO> enable(@PathVariable long tenantId) {
        return ApiResult.success(tenants.changeStatus(tenantId, TenantStatus.ACTIVE.name()));
    }

    /**
     * 停用企业
     */
    @PostMapping("/{tenantId}/disable")
    public ApiResult<TenantVO> disable(@PathVariable long tenantId) {
        return ApiResult.success(tenants.changeStatus(tenantId, TenantStatus.DISABLED.name()));
    }
}