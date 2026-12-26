package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.ToolSaveDTO;
import com.agentsquad.squad.v2.model.dto.ToolTestRunDTO;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.service.CredentialService;
import com.agentsquad.squad.v2.service.McpServerConfigService;
import com.agentsquad.squad.v2.service.ToolConfigService;
import com.agentsquad.squad.v2.model.vo.*;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 工具配置接口
 * <p>
 * 维护内置、HTTP 与 MCP 三类工具目录、配置版本历史、启停、逻辑删除与试运行；工具不允许单独发布。
 */
@RestController
@RequestMapping("/tools")
public class ToolConfigController {
    @Resource
    private ToolConfigService service;

    @Resource
    private McpServerConfigService mcpServers;

    @Resource
    private CredentialService credentials;

    /**
     * 查询工具列表
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping
    public ApiResult<List<ToolVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增工具
     */
    @RequirePermission(PermissionCode.TOOL_EDIT)
    @PostMapping
    public ApiResult<ToolDetailVO> create(@Valid @RequestBody ToolSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 试运行工具
     */
    @RequirePermission(PermissionCode.TOOL_EDIT)
    @PostMapping("/test-run")
    public ApiResult<ToolTestRunVO> testRun(@Valid @RequestBody ToolTestRunDTO request) {
        return ApiResult.success(service.testRun(request));
    }

    /**
     * 查询内置实现
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping("/builtin-options")
    public ApiResult<List<BuiltinToolOptionVO>> builtinOptions() {
        return ApiResult.success(service.builtinOptions());
    }

    /**
     * 查询可选 MCP 服务（仅启用且就绪）
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping("/mcp-options")
    public ApiResult<List<McpServerOptionVO>> mcpOptions() {
        return ApiResult.success(mcpServers.options());
    }

    /**
     * 发现指定 MCP 服务当前配置版本的远程工具
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping("/mcp-options/{mcpServerId}/remote-tools")
    public ApiResult<List<McpRemoteToolVO>> remoteTools(@PathVariable long mcpServerId) {
        return ApiResult.success(mcpServers.remoteTools(mcpServerId));
    }

    /**
     * 查询凭据引用
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping("/credential-options")
    public ApiResult<List<String>> credentialOptions() {
        return ApiResult.success(credentials.names());
    }

    /**
     * 查询工具详情
     */
    @RequirePermission(PermissionCode.TOOL_QUERY)
    @GetMapping("/{toolId}")
    public ApiResult<ToolDetailVO> detail(@PathVariable long toolId) {
        return ApiResult.success(service.detail(toolId));
    }

    /**
     * 保存工具改动
     */
    @RequirePermission(PermissionCode.TOOL_EDIT)
    @PostMapping("/{toolId}")
    public ApiResult<ToolDetailVO> save(@PathVariable long toolId, @Valid @RequestBody ToolSaveDTO request) {
        return ApiResult.success(service.save(toolId, request));
    }

    /**
     * 启用工具
     */
    @RequirePermission(PermissionCode.TOOL_PUBLISH)
    @PostMapping("/{toolId}/enable")
    public ApiResult<ToolVO> enable(@PathVariable long toolId, @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(toolId, ConfigStatus.ENABLED, request.getRevision()));
    }

    /**
     * 停用工具
     */
    @RequirePermission(PermissionCode.TOOL_PUBLISH)
    @PostMapping("/{toolId}/disable")
    public ApiResult<ToolVO> disable(@PathVariable long toolId, @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(toolId, ConfigStatus.DISABLED, request.getRevision()));
    }

    /**
     * 逻辑删除工具
     */
    @RequirePermission(PermissionCode.TOOL_PUBLISH)
    @PostMapping("/{toolId}/delete")
    public ApiResult<Void> delete(@PathVariable long toolId, @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(toolId, request.getRevision());
        return ApiResult.success(null);
    }
}
