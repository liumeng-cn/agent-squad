package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.KnowledgeBundleImportDTO;
import com.agentsquad.squad.model.dto.KnowledgeDocSaveDTO;
import com.agentsquad.squad.model.dto.KnowledgeSourceImportDTO;
import com.agentsquad.squad.model.vo.KnowledgeBundleImportVO;
import com.agentsquad.squad.model.vo.KnowledgeDocVersionVO;
import com.agentsquad.squad.service.KnowledgeBundleImportService;
import com.agentsquad.squad.service.KnowledgeDocVersionService;
import com.agentsquad.squad.service.KnowledgeIngestionService;
import com.agentsquad.squad.service.KnowledgeDocService;
import com.agentsquad.squad.model.vo.KnowledgeDocVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;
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

    @Resource
    private KnowledgeDocVersionService versionService;

    @Resource
    private KnowledgeIngestionService ingestionService;

    @Resource
    private KnowledgeBundleImportService knowledgeBundleImportService;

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
     * 仅保存文档元信息（保留正文与解析元数据）
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{docId}/meta")
    public ApiResult<KnowledgeDocVO> saveMeta(@PathVariable long docId,
                                              @Valid @RequestBody KnowledgeDocSaveDTO request) {
        return ApiResult.success(service.saveMeta(docId, request));
    }

    /**
     * 独立保存文档正文
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{docId}/content")
    public ApiResult<KnowledgeDocVO> saveContent(@PathVariable long docId,
                                                 @Valid @RequestBody KnowledgeDocSaveDTO request) {
        return ApiResult.success(service.saveContent(docId, request));
    }

    /**
     * 上传知识文件
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping(value = "/import-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResult<KnowledgeDocVO> importFile(@RequestParam long knowledgeId,
                                                @RequestPart("file") MultipartFile file) {
        return ApiResult.success(ingestionService.importFile(knowledgeId, file));
    }

    /**
     * 导入网页正文
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/import-url")
    public ApiResult<KnowledgeDocVO> importUrl(@Valid @RequestBody KnowledgeSourceImportDTO request) {
        return ApiResult.success(ingestionService.importUrl(request));
    }

    /**
     * 导入渐进式知识包
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/import-bundle")
    public ApiResult<KnowledgeBundleImportVO> importBundle(@Valid @RequestBody KnowledgeBundleImportDTO request) {
        return ApiResult.success(knowledgeBundleImportService.importBundle(request));
    }

    /**
     * 查询文档版本
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_QUERY)
    @GetMapping("/{docId}/versions")
    public ApiResult<List<KnowledgeDocVersionVO>> versions(@PathVariable long docId) {
        return ApiResult.success(versionService.list(docId));
    }

    /**
     * 创建文档版本
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_EDIT)
    @PostMapping("/{docId}/versions")
    public ApiResult<KnowledgeDocVersionVO> createVersion(@PathVariable long docId) {
        return ApiResult.success(versionService.createDraft(docId));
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
     * 发布文档索引
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/{docId}/publish")
    public ApiResult<KnowledgeDocVO> publish(@PathVariable long docId,
                                             @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setEnabled(docId, true, request));
    }

    /**
     * 发布文档版本
     */
    @RequirePermission(PermissionCode.KNOWLEDGE_PUBLISH)
    @PostMapping("/versions/{docVersionId}/publish")
    public ApiResult<KnowledgeDocVersionVO> publishVersion(@PathVariable long docVersionId) {
        return ApiResult.success(versionService.publish(docVersionId));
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
