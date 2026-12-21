package com.agentsquad.squad.v2.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.v2.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.dto.VectorStoreSaveDTO;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.service.VectorStoreService;
import com.agentsquad.squad.v2.vo.VectorStoreVO;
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
 * 向量库配置接口
 * <p>
 * 维护外部向量存储连接目录、启停与逻辑删除；密码不出现在任何响应中。
 */
@RestController
@RequestMapping("/api/v2/agents/management/vector-stores")
public class VectorStoreController {
    @Resource
    private VectorStoreService service;

    /**
     * 查询向量库列表
     */
    @GetMapping
    public ApiResult<List<VectorStoreVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增向量库
     */
    @PostMapping
    public ApiResult<VectorStoreVO> create(@Valid @RequestBody VectorStoreSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 查询向量库详情
     */
    @GetMapping("/{vectorStoreId}")
    public ApiResult<VectorStoreVO> detail(@PathVariable long vectorStoreId) {
        return ApiResult.success(service.detail(vectorStoreId));
    }

    /**
     * 保存向量库改动
     */
    @PutMapping("/{vectorStoreId}")
    public ApiResult<VectorStoreVO> save(@PathVariable long vectorStoreId,
                                         @Valid @RequestBody VectorStoreSaveDTO request) {
        return ApiResult.success(service.save(vectorStoreId, request));
    }

    /**
     * 启用向量库
     */
    @PostMapping("/{vectorStoreId}/enable")
    public ApiResult<VectorStoreVO> enable(@PathVariable long vectorStoreId,
                                           @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.saveStatus(vectorStoreId, ConfigStatus.ENABLED, request));
    }

    /**
     * 停用向量库
     */
    @PostMapping("/{vectorStoreId}/disable")
    public ApiResult<VectorStoreVO> disable(@PathVariable long vectorStoreId,
                                            @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.saveStatus(vectorStoreId, ConfigStatus.DISABLED, request));
    }

    /**
     * 删除向量库
     */
    @PostMapping("/{vectorStoreId}/delete")
    public ApiResult<Void> delete(@PathVariable long vectorStoreId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(vectorStoreId, request);
        return ApiResult.success(null);
    }
}
