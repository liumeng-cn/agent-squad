package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.model.dto.SegmentContentUpdateDTO;
import com.agentsquad.squad.v2.service.KnowledgeSegmentService;
import com.agentsquad.squad.v2.model.vo.KnowledgeSegmentVO;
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
 * 知识库切片接口
 * <p>
 * 提供切片查询与人工修正；修正后重算摘要并等待下一次索引任务。
 */
@RestController
@RequestMapping("/knowledge-segments")
public class KnowledgeSegmentController {
    @Resource
    private KnowledgeSegmentService service;

    /**
     * 查询文档切片
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping
    public ApiResult<List<KnowledgeSegmentVO>> list(@RequestParam long docId) {
        return ApiResult.success(service.listByDoc(docId));
    }

    /**
     * 修正切片正文
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{segmentId}")
    public ApiResult<KnowledgeSegmentVO> update(@PathVariable long segmentId,
                                                @Valid @RequestBody SegmentContentUpdateDTO request) {
        return ApiResult.success(service.updateContent(segmentId, request));
    }
}
