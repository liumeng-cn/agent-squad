package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.SkillSaveDTO;
import com.agentsquad.squad.service.SkillService;
import com.agentsquad.squad.model.vo.SkillVO;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 技能管理接口
 * <p>
 * 维护技能包安装、启停与逻辑删除；上传仅接受 zip 技能包。
 */
@RestController
@RequestMapping("/skills")
public class SkillController {
    @Resource
    private SkillService service;

    /**
     * 查询技能列表
     */
    @RequirePermission(PermissionCode.SKILL_QUERY)
    @GetMapping
    public ApiResult<List<SkillVO>> list(@RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.list(tenantId));
    }

    /**
     * 安装技能包（超管可指定所属公司 tenantId，普通用户默认归属当前公司）
     */
    @RequirePermission(PermissionCode.SKILL_EDIT)
    @PostMapping("/install")
    public ApiResult<SkillVO> install(@RequestParam("file") MultipartFile file,
                                      @RequestParam(required = false) String tags,
                                      @RequestParam(required = false) Long tenantId) {
        try {
            return ApiResult.success(service.install(file.getBytes(), file.getOriginalFilename(), tags, tenantId));
        } catch (IOException failure) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "技能包读取失败");
        }
    }

    /**
     * 查询技能详情
     */
    @RequirePermission(PermissionCode.SKILL_QUERY)
    @GetMapping("/{skillId}")
    public ApiResult<SkillVO> detail(@PathVariable long skillId) {
        return ApiResult.success(service.detail(skillId));
    }

    /**
     * 保存技能改动
     */
    @RequirePermission(PermissionCode.SKILL_EDIT)
    @PostMapping("/{skillId}")
    public ApiResult<SkillVO> save(@PathVariable long skillId,
                                   @Valid @RequestBody SkillSaveDTO request) {
        return ApiResult.success(service.save(skillId, request));
    }

    /**
     * 启用技能
     */
    @RequirePermission(PermissionCode.SKILL_PUBLISH)
    @PostMapping("/{skillId}/enable")
    public ApiResult<SkillVO> enable(@PathVariable long skillId,
                                     @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setEnabled(skillId, true, request));
    }

    /**
     * 停用技能
     */
    @RequirePermission(PermissionCode.SKILL_PUBLISH)
    @PostMapping("/{skillId}/disable")
    public ApiResult<SkillVO> disable(@PathVariable long skillId,
                                      @Valid @RequestBody ConfigRevisionDTO request) {
        return ApiResult.success(service.setEnabled(skillId, false, request));
    }

    /**
     * 删除技能
     */
    @RequirePermission(PermissionCode.SKILL_PUBLISH)
    @PostMapping("/{skillId}/delete")
    public ApiResult<Void> delete(@PathVariable long skillId,
                                  @Valid @RequestBody ConfigRevisionDTO request) {
        service.delete(skillId, request);
        return ApiResult.success(null);
    }

    /**
     * 预览技能文档
     */
    @RequirePermission(PermissionCode.SKILL_QUERY)
    @GetMapping("/document")
    public ApiResult<String> document(@RequestParam(required = false) Long skillId,
                                      @RequestParam(required = false) String skillCode,
                                      @RequestParam(required = false) String path,
                                      @RequestParam(required = false) Long tenantId) {
        return ApiResult.success(service.readDocument(skillId, skillCode, path, tenantId));
    }
}
