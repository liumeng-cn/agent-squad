package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import lombok.Data;

import java.util.List;

/**
 * 工作台文件上传契约
 * <p>
 * 由平台总开关、企业开关与文件策略合并计算，前端按 accept 与 policy 渲染上传控件。
 */
@Data
public class WorkspaceFileUploadVO {
    /**
     * 是否开启文件上传
     */
    private Boolean enabled;

    /**
     * 允许上传的 MIME 类型列表
     */
    private List<String> accept;

    /**
     * 企业文件上传策略
     */
    private FilePolicyBO policy;
}
