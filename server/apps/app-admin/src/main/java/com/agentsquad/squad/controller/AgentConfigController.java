package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.model.dto.AgentPublishDTO;
import com.agentsquad.squad.model.dto.AgentSaveDTO;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.AgentReleaseDraftDTO;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.service.AgentConfigService;
import com.agentsquad.squad.service.ModelConfigService;
import com.agentsquad.squad.model.vo.*;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Agent 配置与 Master 发布定格接口
 * <p>
 * 维护 Master 与 Sub 的配置、工具与委派关联，并提供仅面向 Master 的发布预检、发布定格及发布快照只读穿透查询。
 */
@RestController
@RequestMapping("/agents")
public class AgentConfigController {
    @Resource
    private AgentConfigService service;

    @Resource
    private ModelConfigService modelConfigService;

    /**
     * 查询 Agent 列表
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping
    public ApiResult<List<AgentConfigVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增 Agent
     */
    @RequirePermission(PermissionCode.AGENT_EDIT)
    @PostMapping
    public ApiResult<AgentDetailVO> create(@Valid @RequestBody AgentSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 查询可绑定工具（仅启用且就绪，排除系统内部工具）
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/tool-options")
    public ApiResult<List<ToolOptionVO>> toolOptions(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.toolOptions(tenantId));
    }

    /**
     * 查询可绑定知识库（仅启用且就绪，含全局共享）
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/knowledge-options")
    public ApiResult<List<KnowledgeOptionVO>> knowledgeOptions(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.knowledgeOptions(tenantId));
    }

    /**
     * 查询可绑定技能（仅启用且就绪，含全局共享）
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/skill-options")
    public ApiResult<List<SkillOptionVO>> skillOptions(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.skillOptions(tenantId));
    }

    /**
     * 查询可委派子 Agent（仅启用且就绪）
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/subagent-options")
    public ApiResult<List<SubagentOptionVO>> subagentOptions(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.subagentOptions(tenantId));
    }

    /**
     * 查询可关联模型（按目标企业与用途过滤，仅启用且就绪）
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/model-options")
    public ApiResult<List<ModelOptionVO>> modelOptions(
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) com.agentsquad.squad.enums.ModelPurpose purpose) {
        return ApiResult.success(modelConfigService.listOptions(tenantId, purpose));
    }

    /**
     * 查询 Agent 详情
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}")
    public ApiResult<AgentDetailVO> detail(@PathVariable long agentId) {
        return ApiResult.success(service.detail(agentId));
    }

    /**
     * 查询智能体工作台
     *
     * 返回智能体基础配置、最新版本和能力绑定，供工作台概览与编辑页面使用。
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}/workspace")
    public ApiResult<AgentDetailVO> workspace(@PathVariable long agentId) {
        return ApiResult.success(service.detail(agentId));
    }

    /**
     * 保存 Agent 改动
     */
    @RequirePermission(PermissionCode.AGENT_EDIT)
    @PostMapping("/{agentId}")
    public ApiResult<AgentDetailVO> save(@PathVariable long agentId, @Valid @RequestBody AgentSaveDTO request) {
        return ApiResult.success(service.save(agentId, request));
    }

    /**
     * 查询发布工作区
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}/release-workspace")
    public ApiResult<AgentReleaseWorkspaceVO> releaseWorkspace(@PathVariable long agentId) {
        return ApiResult.success(service.releaseWorkspace(agentId));
    }

    /**
     * 保存发布关系
     */
    @RequirePermission(PermissionCode.AGENT_EDIT)
    @PutMapping("/{agentId}/release-draft")
    public ApiResult<AgentReleaseWorkspaceVO> releaseDraft(@PathVariable long agentId,
            @Valid @RequestBody AgentReleaseDraftDTO request) {
        return ApiResult.success(service.saveReleaseDraft(agentId, request));
    }

    /**
     * 启用 Agent
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/enable")
    public ApiResult<AgentConfigVO> enable(@PathVariable long agentId, @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(agentId, ConfigStatus.ENABLED, request.getRevision()));
    }

    /**
     * 停用 Agent
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/disable")
    public ApiResult<AgentConfigVO> disable(@PathVariable long agentId, @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.changeStatus(agentId, ConfigStatus.DISABLED, request.getRevision()));
    }

    /**
     * 逻辑删除 Agent
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/delete")
    public ApiResult<Void> delete(@PathVariable long agentId, @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(agentId, request.getRevision());
        return ApiResult.success(null);
    }

    /**
     * Master 发布预检
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @GetMapping("/{agentId}/publish-preview")
    public ApiResult<AgentPublishPreviewVO> publishPreview(@PathVariable long agentId) {
        return ApiResult.success(service.publishPreview(agentId));
    }

    /**
     * Master 确认发布并定格快照
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/publish")
    public ApiResult<AgentConfigVO> publish(@PathVariable long agentId, @Valid @RequestBody AgentPublishDTO request) {
        return ApiResult.success(service.publish(agentId, request));
    }

    /**
     * 切换或回滚 Master 生效快照版本
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/releases/{releaseId}/activate")
    public ApiResult<AgentConfigVO> activateRelease(@PathVariable long agentId,
                                                    @PathVariable long releaseId,
                                                    @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.activateRelease(agentId, releaseId, request.getRevision()));
    }

    /**
     * 显式下线当前激活的 Master
     */
    @RequirePermission(PermissionCode.AGENT_PUBLISH)
    @PostMapping("/{agentId}/deactivate")
    public ApiResult<AgentConfigVO> deactivate(@PathVariable long agentId,
                                               @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.deactivate(agentId, request.getRevision()));
    }

    /**
     * 只读查看 Master 发布快照详情
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}/releases/{releaseId}")
    public ApiResult<AgentReleaseDetailVO> release(@PathVariable long agentId, @PathVariable long releaseId) {
        return ApiResult.success(service.readRelease(agentId, releaseId));
    }

    /**
     * 沿发布快照上下文只读查看定格的 Sub 详情
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}/releases/{releaseId}/subagents/{subagentId}")
    public ApiResult<AgentReleaseSubagentDetailVO> releaseSubagent(@PathVariable long agentId,
                                                                   @PathVariable long releaseId,
                                                                   @PathVariable long subagentId) {
        return ApiResult.success(service.readReleaseSubagent(agentId, releaseId, subagentId));
    }

    /**
     * 沿发布快照上下文只读查看定格的工具与 MCP 详情
     */
    @RequirePermission(PermissionCode.AGENT_QUERY)
    @GetMapping("/{agentId}/releases/{releaseId}/tools/{toolId}")
    public ApiResult<AgentReleaseToolDetailVO> releaseTool(@PathVariable long agentId,
                                                           @PathVariable long releaseId,
                                                           @PathVariable long toolId) {
        return ApiResult.success(service.readReleaseTool(agentId, releaseId, toolId));
    }
}
