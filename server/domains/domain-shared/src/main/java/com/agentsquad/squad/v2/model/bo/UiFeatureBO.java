package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 前端界面能力配置
 * <p>
 * 作为企业配置 ui_feature_json 的结构化模型，控制聊天前端与文件相关的展示入口与交互能力。
 */
@Data
public class UiFeatureBO {
    /**
     * 聊天输入区是否展示图片上传入口
     */
    private Boolean imageUploadEntry = Boolean.TRUE;

    /**
     * 消息内图片是否支持点击预览
     */
    private Boolean imagePreview = Boolean.TRUE;

    /**
     * 平台默认界面能力
     */
    public static UiFeatureBO defaults() {
        return new UiFeatureBO();
    }
}
