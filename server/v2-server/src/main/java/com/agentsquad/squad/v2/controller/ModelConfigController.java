package com.agentsquad.squad.v2.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.v2.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.dto.ModelProbeDTO;
import com.agentsquad.squad.v2.dto.ModelSaveDTO;
import com.agentsquad.squad.v2.service.ModelConfigService;
import com.agentsquad.squad.v2.vo.ModelConfigVO;
import com.agentsquad.squad.v2.vo.ModelProbeVO;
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
 * 一级模型配置接口
 * <p>
 * 维护 OpenAI 兼容模型目录、启停、逻辑删除、默认模型切换与连通性探测；密钥仅回显脱敏摘要。
 */
@RestController
@RequestMapping("/api/v2/agents/management/models")
public class ModelConfigController {
    @Resource
    private ModelConfigService service;

    /**
     * 查询模型列表
     */
    @GetMapping
    public ApiResult<List<ModelConfigVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增模型
     */
    @PostMapping
    public ApiResult<ModelConfigVO> create(@Valid @RequestBody ModelSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 测试连接
     */
    @PostMapping("/probe")
    public ApiResult<ModelProbeVO> probe(@Valid @RequestBody ModelProbeDTO request) {
        return ApiResult.success(service.probe(request));
    }

    /**
     * 查询模型详情
     */
    @GetMapping("/{modelId}")
    public ApiResult<ModelConfigVO> detail(@PathVariable long modelId) {
        return ApiResult.success(service.detail(modelId));
    }

    /**
     * 保存模型改动
     */
    @PutMapping("/{modelId}")
    public ApiResult<ModelConfigVO> save(@PathVariable long modelId,
                                         @Valid @RequestBody ModelSaveDTO request) {
        return ApiResult.success(service.save(modelId, request));
    }

    /**
     * 启用模型
     */
    @PostMapping("/{modelId}/enable")
    public ApiResult<ModelConfigVO> enable(@PathVariable long modelId,
                                           @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.enable(modelId, request));
    }

    /**
     * 停用模型
     */
    @PostMapping("/{modelId}/disable")
    public ApiResult<ModelConfigVO> disable(@PathVariable long modelId,
                                            @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.disable(modelId, request));
    }

    /**
     * 逻辑删除模型
     */
    @PostMapping("/{modelId}/delete")
    public ApiResult<Void> delete(@PathVariable long modelId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(modelId, request);
        return ApiResult.success(null);
    }

    /**
     * 设为默认模型
     */
    @PostMapping("/{modelId}/set-default")
    public ApiResult<ModelConfigVO> setDefault(@PathVariable long modelId,
                                               @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setDefault(modelId, request));
    }
}