package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

import java.util.List;

/**
 * 分类型文件策略
 * <p>
 * 对某一文件类型生效的格式白名单与尺寸限制，未配置的类型不开放上传。
 */
@Data
public class CategoryFilePolicyBO {
    /**
     * 默认图片最大像素边长，4096
     */
    private static final int DEFAULT_IMAGE_MAX_EDGE = 4096;

    /**
     * 默认图片最大总像素数，16777216
     */
    private static final long DEFAULT_IMAGE_MAX_PIXELS = 16777216L;

    /**
     * 允许的扩展名白名单，不含点，统一小写
     */
    private List<String> extensions;

    /**
     * 最大宽度像素，为空不限制
     */
    private Integer maxWidth;

    /**
     * 最大高度像素，为空不限制
     */
    private Integer maxHeight;

    /**
     * 最大总像素数（宽乘高），为空不限制
     */
    private Long maxPixels;

    /**
     * 平台默认图片策略：jpg/jpeg/png/webp，最大 4096x4096，最大 16777216 像素
     */
    public static CategoryFilePolicyBO defaultImage() {
        CategoryFilePolicyBO policy = new CategoryFilePolicyBO();
        policy.setExtensions(List.of("jpg", "jpeg", "png", "webp"));
        policy.setMaxWidth(DEFAULT_IMAGE_MAX_EDGE);
        policy.setMaxHeight(DEFAULT_IMAGE_MAX_EDGE);
        policy.setMaxPixels(DEFAULT_IMAGE_MAX_PIXELS);
        return policy;
    }
}
