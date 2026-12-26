package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.KnowledgeIndexRequestDTO;
import com.agentsquad.squad.v2.service.KnowledgeIndexService;
import com.agentsquad.squad.v2.model.vo.KnowledgeIndexStatusVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识库索引接口
 * <p>
 * 提交异步索引任务并查询进度；任务由后台轮询领取，看门狗负责超时回收。
 */
@RestController
@RequestMapping("/knowledge-indices")
public class KnowledgeIndexController {
    @Resource
    private KnowledgeIndexService service;

    /**
     * 提交索引任务
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/submit")
    public ApiResult<KnowledgeIndexStatusVO> submit(@Valid @RequestBody KnowledgeIndexRequestDTO request) {
        return ApiResult.success(service.submit(request.getDocId(), request.isRebuild()));
    }

    /**
     * 查询任务状态
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/status")
    public ApiResult<KnowledgeIndexStatusVO> status(@RequestParam long docId) {
        return ApiResult.success(service.status(docId));
    }
}
