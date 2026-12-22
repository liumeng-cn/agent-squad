package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 模型多模态调用参数
 * <p>
 * 作为模型配置 multimodal_params_json 的结构化模型，描述图片入参的数量、尺寸与压缩策略。
 */
@Data
public class ModelMultimodalParamsBO {
    /**
     * 默认单次调用最多图片数
     */
    private static final int DEFAULT_MAX_IMAGES_PER_CALL = 4;

    /**
     * 默认图片最大宽度像素
     */
    private static final int DEFAULT_MAX_IMAGE_WIDTH = 1536;

    /**
     * 默认图片最大高度像素
     */
    private static final int DEFAULT_MAX_IMAGE_HEIGHT = 1536;

    /**
     * 默认图片压缩质量
     */
    private static final double DEFAULT_IMAGE_COMPRESSION_QUALITY = 0.85;

    /**
     * 默认图片压缩格式
     */
    private static final String DEFAULT_PREFERRED_IMAGE_FORMAT = "jpeg";

    /**
     * 单次调用最多图片数
     */
    private Integer maxImagesPerCall;

    /**
     * 图片最大宽度像素，超出按比例压缩
     */
    private Integer maxImageWidth;

    /**
     * 图片最大高度像素，超出按比例压缩
     */
    private Integer maxImageHeight;

    /**
     * 图片压缩质量，取值 0 到 1
     */
    private Double imageCompressionQuality;

    /**
     * 压缩后的首选图片格式
     */
    private String preferredImageFormat;

    /**
     * 平台默认多模态参数
     */
    public static ModelMultimodalParamsBO defaults() {
        ModelMultimodalParamsBO params = new ModelMultimodalParamsBO();
        params.setMaxImagesPerCall(DEFAULT_MAX_IMAGES_PER_CALL);
        params.setMaxImageWidth(DEFAULT_MAX_IMAGE_WIDTH);
        params.setMaxImageHeight(DEFAULT_MAX_IMAGE_HEIGHT);
        params.setImageCompressionQuality(DEFAULT_IMAGE_COMPRESSION_QUALITY);
        params.setPreferredImageFormat(DEFAULT_PREFERRED_IMAGE_FORMAT);
        return params;
    }
}
