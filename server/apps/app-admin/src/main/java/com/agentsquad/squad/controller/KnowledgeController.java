package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.KnowledgeSaveDTO;
import com.agentsquad.squad.model.dto.KnowledgeRetrieveTestDTO;
import com.agentsquad.squad.model.bo.KnowledgeSearchHitBO;
import com.agentsquad.squad.model.vo.KnowledgeOutlineVO;
import com.agentsquad.squad.model.vo.KnowledgeRelationVO;
import com.agentsquad.squad.model.vo.KnowledgeRetrieveHitVO;
import com.agentsquad.squad.service.KnowledgeProgressiveService;
import com.agentsquad.squad.service.KnowledgeSearchService;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.service.KnowledgeService;
import com.agentsquad.squad.model.vo.KnowledgeVO;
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
 * 知识库管理接口
 * <p>
 * 维护知识库目录、召回参数、启停与逻辑删除，列表附带文档与切片规模。
 */
@RestController
@RequestMapping("/knowledges")
public class KnowledgeController {
    @Resource
    private KnowledgeService service;

    @Resource
    private KnowledgeSearchService searchService;

    @Resource
    private KnowledgeProgressiveService knowledgeProgressiveService;

    /**
     * 查询知识库列表
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping
    public ApiResult<List<KnowledgeVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 新增知识库
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping
    public ApiResult<KnowledgeVO> create(@Valid @RequestBody KnowledgeSaveDTO request) {
        return ApiResult.success(service.create(request));
    }

    /**
     * 查询知识库详情
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/{knowledgeId}")
    public ApiResult<KnowledgeVO> detail(@PathVariable long knowledgeId) {
        return ApiResult.success(service.detail(knowledgeId));
    }

    /**
     * 保存知识库改动
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{knowledgeId}")
    public ApiResult<KnowledgeVO> save(@PathVariable long knowledgeId,
                                       @Valid @RequestBody KnowledgeSaveDTO request) {
        return ApiResult.success(service.save(knowledgeId, request));
    }

    /**
     * 启用知识库
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{knowledgeId}/enable")
    public ApiResult<KnowledgeVO> enable(@PathVariable long knowledgeId,
                                         @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.saveStatus(knowledgeId, ConfigStatus.ENABLED, request));
    }

    /**
     * 停用知识库
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{knowledgeId}/disable")
    public ApiResult<KnowledgeVO> disable(@PathVariable long knowledgeId,
                                          @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.saveStatus(knowledgeId, ConfigStatus.DISABLED, request));
    }

    /**
     * 删除知识库
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{knowledgeId}/delete")
    public ApiResult<Void> delete(@PathVariable long knowledgeId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(knowledgeId, request);
        return ApiResult.success(null);
    }

    /**
     * 查询渐进式导航大纲
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/{knowledgeId}/outline")
    public ApiResult<KnowledgeOutlineVO> outline(@PathVariable long knowledgeId) {
        var knowledge = service.requireKnowledge(knowledgeId);
        return ApiResult.success(knowledgeProgressiveService.getOutline(knowledge.getTenantId(), List.of(knowledgeId)));
    }

    /**
     * 查询实体关系图谱
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/{knowledgeId}/relations")
    public ApiResult<List<KnowledgeRelationVO>> relations(@PathVariable long knowledgeId,
                                                          @RequestParam(required = false) String entity,
                                                          @RequestParam(defaultValue = "1") int hops) {
        var knowledge = service.requireKnowledge(knowledgeId);
        return ApiResult.success(knowledgeProgressiveService.queryRelations(
                knowledge.getTenantId(), List.of(knowledgeId), entity, hops));
    }

    /**
     * 测试知识召回
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @PostMapping("/retrieve-test")
    public ApiResult<List<KnowledgeRetrieveHitVO>> retrieveTest(@Valid @RequestBody KnowledgeRetrieveTestDTO request) {
        var knowledge = service.requireKnowledge(request.getKnowledgeId());
        List<KnowledgeSearchHitBO> hits = searchService.search(knowledge.getTenantId(), knowledge.getKnowledgeCode(),
                request.getKeyword(), request.getLimit());
        return ApiResult.success(hits.stream().map(this::toRetrieveHit).toList());
    }

    private KnowledgeRetrieveHitVO toRetrieveHit(KnowledgeSearchHitBO source) {
        KnowledgeRetrieveHitVO view = new KnowledgeRetrieveHitVO();
        view.setSegmentId(String.valueOf(source.getSegmentId()));
        view.setDocId(String.valueOf(source.getDocId()));
        view.setKnowledgeId(String.valueOf(source.getKnowledgeId()));
        view.setName(source.getName());
        view.setContent(source.getContent());
        view.setScore(source.getScore());
        return view;
    }

}
