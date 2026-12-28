package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceCreateDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceResolveDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceRetryDTO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceResolveVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceTaskDetailVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceTaskVO;
import com.agentsquad.squad.v2.service.FeishuSourceService;
import com.agentsquad.squad.v2.service.KnowledgeSourceTaskService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 知识来源接口
 * <p>
 * 提供飞书链接同步预检、来源任务创建、任务列表与详情查询、增量同步及失败项重试。
 */
@RestController
@RequestMapping("/knowledge-sources")
public class KnowledgeSourceController {
    @Resource
    private FeishuSourceService feishuSourceService;

    @Resource
    private KnowledgeSourceTaskService knowledgeSourceTaskService;

    /**
     * 预检飞书链接
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/resolve")
    public ApiResult<KnowledgeSourceResolveVO> resolve(@Valid @RequestBody KnowledgeSourceResolveDTO request) {
        return ApiResult.success(feishuSourceService.resolve(request));
    }

    /**
     * 创建来源任务
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/tasks")
    public ApiResult<KnowledgeSourceTaskVO> createTask(@Valid @RequestBody KnowledgeSourceCreateDTO request) {
        return ApiResult.success(knowledgeSourceTaskService.createAndStart(request));
    }

    /**
     * 查询来源任务
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/tasks")
    public ApiResult<List<KnowledgeSourceTaskVO>> listTasks(@RequestParam("knowledgeId") long knowledgeId) {
        return ApiResult.success(knowledgeSourceTaskService.listTasksByKnowledge(knowledgeId));
    }

    /**
     * 查询任务详情
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/tasks/{taskId}")
    public ApiResult<KnowledgeSourceTaskDetailVO> taskDetail(@PathVariable("taskId") long taskId) {
        return ApiResult.success(knowledgeSourceTaskService.getTaskDetail(taskId));
    }

    /**
     * 重试失败对象
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/tasks/{taskId}/retry")
    public ApiResult<KnowledgeSourceTaskVO> retryTask(
            @PathVariable("taskId") long taskId,
            @RequestBody(required = false) KnowledgeSourceRetryDTO request) {
        return ApiResult.success(knowledgeSourceTaskService.retryFailed(taskId, request));
    }

    /**
     * 触发增量同步
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{sourceId}/sync")
    public ApiResult<KnowledgeSourceTaskVO> triggerSync(@PathVariable("sourceId") long sourceId) {
        return ApiResult.success(knowledgeSourceTaskService.triggerSync(sourceId));
    }
}
