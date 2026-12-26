package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.KnowledgeDocSaveDTO;
import com.agentsquad.squad.v2.service.KnowledgeDocService;
import com.agentsquad.squad.v2.model.vo.KnowledgeDocVO;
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
 * 知识库文档接口
 * <p>
 * 维护目录树与文本、链接节点，以及文档是否参与检索。
 */
@RestController
@RequestMapping("/knowledge-docs")
public class KnowledgeDocController {
    @Resource
    private KnowledgeDocService service;

    /**
     * 查询文档列表
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping
    public ApiResult<List<KnowledgeDocVO>> list(@RequestParam long knowledgeId) {
        return ApiResult.success(service.list(knowledgeId));
    }

    /**
     * 新增文档节点
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping
    public ApiResult<KnowledgeDocVO> create(@Valid @RequestBody KnowledgeDocSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 查询文档详情
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/{docId}")
    public ApiResult<KnowledgeDocVO> detail(@PathVariable long docId) {
        return ApiResult.success(service.detail(docId));
    }

    /**
     * 保存文档改动
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{docId}")
    public ApiResult<KnowledgeDocVO> save(@PathVariable long docId,
                                          @Valid @RequestBody KnowledgeDocSaveDTO request) {
        return ApiResult.success(service.save(docId, request));
    }

    /**
     * 设置参与检索
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{docId}/enable")
    public ApiResult<KnowledgeDocVO> enable(@PathVariable long docId,
                                            @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setEnabled(docId, true, request));
    }

    /**
     * 取消参与检索
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{docId}/disable")
    public ApiResult<KnowledgeDocVO> disable(@PathVariable long docId,
                                             @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setEnabled(docId, false, request));
    }

    /**
     * 删除文档
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{docId}/delete")
    public ApiResult<Void> delete(@PathVariable long docId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(docId, request);
        return ApiResult.success(null);
    }
}
