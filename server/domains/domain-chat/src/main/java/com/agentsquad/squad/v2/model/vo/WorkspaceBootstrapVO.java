package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import lombok.Data;

/**
 * 聊天工作台初始化视图
 * <p>
 * 页面打开工作台时一次性下发的企业能力、生效模型与文件上传契约，前端据此渲染上传入口。
 */
@Data
public class WorkspaceBootstrapVO {
    /**
     * 所属企业业务ID
     */
    private String tenantId;

    /**
     * 企业类型
     */
    private String enterpriseType;

    /**
     * 前端界面能力配置
     */
    private UiFeatureBO uiFeatures;

    /**
     * 当前生效模型摘要
     */
    private WorkspaceActiveModelVO activeModel;

    /**
     * 文件上传契约
     */
    private WorkspaceFileUploadVO fileUpload;
}
