package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.ModelProbeDTO;
import com.agentsquad.squad.v2.model.dto.ModelSaveDTO;
import com.agentsquad.squad.v2.service.ModelConfigService;
import com.agentsquad.squad.v2.model.vo.ModelConfigVO;
import com.agentsquad.squad.v2.model.vo.ModelProbeVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 一级模型配置接口
 * <p>
 * 维护 OpenAI 兼容模型目录、启停、逻辑删除、默认模型切换与连通性探测；密钥仅回显脱敏摘要。
 */
@RestController
@RequestMapping("/models")
public class ModelConfigController {
    @Resource
    private ModelConfigService service;

    /**
     * 查询模型列表
     */
    @RequirePermission(PermissionCode.MODEL_QUERY)
    @GetMapping
    public ApiResult<List<ModelConfigVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增模型
     */
    @RequirePermission(PermissionCode.MODEL_EDIT)
    @PostMapping
    public ApiResult<ModelConfigVO> create(@Valid @RequestBody ModelSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 测试连接
     */
    @RequirePermission(PermissionCode.MODEL_EDIT)
    @PostMapping("/probe")
    public ApiResult<ModelProbeVO> probe(@Valid @RequestBody ModelProbeDTO request) {
        return ApiResult.success(service.probe(request));
    }

    /**
     * 查询模型详情
     */
    @RequirePermission(PermissionCode.MODEL_QUERY)
    @GetMapping("/{modelId}")
    public ApiResult<ModelConfigVO> detail(@PathVariable long modelId) {
        return ApiResult.success(service.detail(modelId));
    }

    /**
     * 保存模型改动
     */
    @RequirePermission(PermissionCode.MODEL_EDIT)
    @PostMapping("/{modelId}")
    public ApiResult<ModelConfigVO> save(@PathVariable long modelId,
                                         @Valid @RequestBody ModelSaveDTO request) {
        return ApiResult.success(service.save(modelId, request));
    }

    /**
     * 启用模型
     */
    @RequirePermission(PermissionCode.MODEL_PUBLISH)
    @PostMapping("/{modelId}/enable")
    public ApiResult<ModelConfigVO> enable(@PathVariable long modelId,
                                           @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.enable(modelId, request));
    }

    /**
     * 停用模型
     */
    @RequirePermission(PermissionCode.MODEL_PUBLISH)
    @PostMapping("/{modelId}/disable")
    public ApiResult<ModelConfigVO> disable(@PathVariable long modelId,
                                            @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.disable(modelId, request));
    }

    /**
     * 逻辑删除模型
     */
    @RequirePermission(PermissionCode.MODEL_PUBLISH)
    @PostMapping("/{modelId}/delete")
    public ApiResult<Void> delete(@PathVariable long modelId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(modelId, request);
        return ApiResult.success(null);
    }

    /**
     * 设为默认模型
     */
    @RequirePermission(PermissionCode.MODEL_PUBLISH)
    @PostMapping("/{modelId}/set-default")
    public ApiResult<ModelConfigVO> setDefault(@PathVariable long modelId,
                                               @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setDefault(modelId, request));
    }
}