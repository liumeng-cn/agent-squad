package com.agentsquad.squad.v2.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.v2.bo.ChatFileContentBO;
import com.agentsquad.squad.v2.service.ChatFileService;
import com.agentsquad.squad.v2.vo.ChatFileVO;
import jakarta.annotation.Resource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

/**
 * 聊天文件接口
 * <p>
 * 图片上传、预览、下载与临时文件删除；预览下载返回原始文件流，其余接口走统一业务响应。
 */
@RestController
@RequestMapping("/api/v2/files")
public class ChatFileController {
    @Resource
    private ChatFileService chatFileService;

    /**
     * 上传图片文件
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResult<ChatFileVO> upload(@RequestParam("file") MultipartFile file) {
        return ApiResult.success(chatFileService.upload(file));
    }

    /**
     * 预览图片
     */
    @GetMapping("/{fileId}/preview")
    public ResponseEntity<InputStreamResource> preview(@PathVariable String fileId) {
        ChatFileContentBO content = chatFileService.loadForPreview(fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.getFile().getMimeType()))
                .contentLength(content.getFile().getSizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(content.getFile().getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .body(new InputStreamResource(content.getStream()));
    }

    /**
     * 下载图片
     */
    @GetMapping("/{fileId}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable String fileId) {
        ChatFileContentBO content = chatFileService.loadForDownload(fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.getFile().getMimeType()))
                .contentLength(content.getFile().getSizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.getFile().getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .body(new InputStreamResource(content.getStream()));
    }

    /**
     * 删除临时文件
     */
    @DeleteMapping("/{fileId}")
    public ApiResult<Boolean> delete(@PathVariable String fileId) {
        chatFileService.deleteTempFile(fileId);
        return ApiResult.success(Boolean.TRUE);
    }
}
