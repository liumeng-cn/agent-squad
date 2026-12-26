package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.McpServerProbeDTO;
import com.agentsquad.squad.v2.model.dto.McpServerSaveDTO;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.service.CredentialService;
import com.agentsquad.squad.v2.service.McpServerConfigService;
import com.agentsquad.squad.v2.model.vo.McpProbeVO;
import com.agentsquad.squad.v2.model.vo.McpServerDetailVO;
import com.agentsquad.squad.v2.model.vo.McpServerVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * MCP 服务配置接口
 * <p>
 * 维护远程 MCP 服务目录、配置版本历史、启停、逻辑删除与实时探测；MCP 不允许单独发布。
 */
@RestController
@RequestMapping("/mcp-servers")
public class McpServerConfigController {
    @Resource
    private McpServerConfigService service;

    @Resource
    private CredentialService credentials;

    /**
     * 查询服务列表
     */
    @RequirePermission(PermissionCode.MCP_QUERY)
    @GetMapping
    public ApiResult<List<McpServerVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增服务
     */
    @RequirePermission(PermissionCode.MCP_EDIT)
    @PostMapping
    public ApiResult<McpServerDetailVO> create(@Valid @RequestBody McpServerSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 测试连接
     */
    @RequirePermission(PermissionCode.MCP_EDIT)
    @PostMapping("/probe")
    public ApiResult<McpProbeVO> probe(@Valid @RequestBody McpServerProbeDTO request) {
        return ApiResult.success(service.probe(request));
    }

    /**
     * 查询凭据引用
     */
    @RequirePermission(PermissionCode.MCP_QUERY)
    @GetMapping("/credential-options")
    public ApiResult<List<String>> credentialOptions() {
        return ApiResult.success(credentials.names());
    }

    /**
     * 查询服务详情
     */
    @RequirePermission(PermissionCode.MCP_QUERY)
    @GetMapping("/{mcpServerId}")
    public ApiResult<McpServerDetailVO> detail(@PathVariable long mcpServerId) {
        return ApiResult.success(service.detail(mcpServerId));
    }

    /**
     * 保存服务改动
     */
    @RequirePermission(PermissionCode.MCP_EDIT)
    @PostMapping("/{mcpServerId}")
    public ApiResult<McpServerDetailVO> save(@PathVariable long mcpServerId,
                                             @Valid @RequestBody McpServerSaveDTO request) {
        return ApiResult.success(service.save(mcpServerId, request));
    }

    /**
     * 启用服务
     */
    @RequirePermission(PermissionCode.MCP_PUBLISH)
    @PostMapping("/{mcpServerId}/enable")
    public ApiResult<McpServerVO> enable(@PathVariable long mcpServerId,
                                         @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(mcpServerId, ConfigStatus.ENABLED, request.getRevision()));
    }

    /**
     * 停用服务
     */
    @RequirePermission(PermissionCode.MCP_PUBLISH)
    @PostMapping("/{mcpServerId}/disable")
    public ApiResult<McpServerVO> disable(@PathVariable long mcpServerId,
                                          @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(mcpServerId, ConfigStatus.DISABLED, request.getRevision()));
    }

    /**
     * 逻辑删除服务
     */
    @RequirePermission(PermissionCode.MCP_PUBLISH)
    @PostMapping("/{mcpServerId}/delete")
    public ApiResult<Void> delete(@PathVariable long mcpServerId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(mcpServerId, request.getRevision());
        return ApiResult.success(null);
    }
}
