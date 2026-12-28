package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.KnowledgeSourceResolveDTO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceResolveVO;
import com.agentsquad.squad.v2.service.FeishuSourceService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识来源接口
 * <p>
 * 在创建异步导入任务前完成外部来源链接和权限预检。
 */
@RestController
@RequestMapping("/knowledge-sources")
public class KnowledgeSourceController {
    @Resource
    private FeishuSourceService feishuSourceService;

    /**
     * 预检飞书链接
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/resolve")
    public ApiResult<KnowledgeSourceResolveVO> resolve(@Valid @RequestBody KnowledgeSourceResolveDTO request) {
        return ApiResult.success(feishuSourceService.resolve(request));
    }
}
