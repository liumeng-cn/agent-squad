package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.TenantConfigSaveDTO;
import com.agentsquad.squad.v2.service.TenantConfigService;
import com.agentsquad.squad.v2.model.vo.TenantConfigVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 企业配置接口
 * <p>
 * 查询与保存企业级文件上传开关、上传策略、界面能力与保留天数。
 */
@RestController
@RequestMapping("/tenant-configs")
public class TenantConfigController {
    @Resource
    private TenantConfigService tenantConfigService;

    /**
     * 查询企业配置
     */
    @RequirePermission(PermissionCode.TENANT_QUERY)
    @GetMapping
    public ApiResult<TenantConfigVO> getConfig(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(tenantConfigService.getConfig(tenantId));
    }

    /**
     * 保存企业配置
     */
    @RequirePermission(PermissionCode.TENANT_UPDATE)
    @PostMapping
    public ApiResult<TenantConfigVO> save(@Valid @RequestBody TenantConfigSaveDTO request) {
        return ApiResult.success(tenantConfigService.save(request));
    }
}
