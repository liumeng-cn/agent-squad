package com.agentsquad.squad.v2.utils;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.CategoryFilePolicyBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.GlobalFileLimitBO;
import com.agentsquad.squad.v2.enums.FileCategory;

import java.util.List;
import java.util.Map;

/**
 * 企业文件策略校验
 * <p>
 * 校验文件上传策略的上下限合法性，保证保存的企业策略始终可被上传链路安全执行。
 */
public final class TenantFilePolicyValidator {
    private TenantFilePolicyValidator() {
    }

    /**
     * 校验文件策略
     * <p>
     * 校验全局限制为正数、单文件大小不超过总大小，以及各类型策略的格式白名单与尺寸限制合法。
     */
    public static void validate(FilePolicyBO policy) {
        if (policy == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件上传策略不能为空");
        }
        GlobalFileLimitBO global = policy.getGlobal();
        if (global == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件上传策略缺少全局限制配置");
        }
        requirePositive(global.getMaxFileSizeBytes(), "单文件大小上限必须大于 0");
        requirePositive(global.getMaxFilesPerMessage(), "单条消息文件数上限必须大于 0");
        requirePositive(global.getMaxTotalSizeBytes(), "单条消息总大小上限必须大于 0");
        if (global.getMaxFileSizeBytes() > global.getMaxTotalSizeBytes()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "单文件大小上限不能超过单条消息总大小上限");
        }

        Map<FileCategory, CategoryFilePolicyBO> categories = policy.getCategories();
        if (categories == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件上传策略缺少分类型配置");
        }
        categories.forEach(TenantFilePolicyValidator::validateCategory);
    }

    /**
     * 校验分类型策略
     */
    public static void validateCategory(FileCategory category, CategoryFilePolicyBO categoryPolicy) {
        if (categoryPolicy == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "文件类型 " + category.getDesc() + " 的策略不能为空");
        }
        validateCategory(category.getDesc(), categoryPolicy);
    }

    private static void validateCategory(String categoryDesc, CategoryFilePolicyBO categoryPolicy) {
        List<String> extensions = categoryPolicy.getExtensions();
        if (extensions == null || extensions.isEmpty()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, categoryDesc + "的格式白名单不能为空");
        }
        for (String extension : extensions) {
            if (extension == null || extension.isBlank()) {
                throw new BusinessException(ApiCode.BAD_REQUEST, categoryDesc + "的格式白名单包含空扩展名");
            }
        }
        requirePositive(categoryPolicy.getMaxWidth(), categoryDesc + "的最大宽度必须大于 0");
        requirePositive(categoryPolicy.getMaxHeight(), categoryDesc + "的最大高度必须大于 0");
        requirePositive(categoryPolicy.getMaxPixels(), categoryDesc + "的最大像素数必须大于 0");
    }

    private static void requirePositive(Number value, String message) {
        if (value == null || value.longValue() <= 0) {
            throw new BusinessException(ApiCode.BAD_REQUEST, message);
        }
    }
}
