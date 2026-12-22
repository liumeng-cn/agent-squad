package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.agent.ActiveMasterRuntime;
import com.agentsquad.squad.v2.model.bo.CategoryFilePolicyBO;
import com.agentsquad.squad.v2.model.bo.FilePolicyBO;
import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.v2.model.bo.UiFeatureBO;
import com.agentsquad.squad.v2.config.properties.ChatFileProperties;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.model.vo.TenantConfigVO;
import com.agentsquad.squad.v2.model.vo.WorkspaceActiveModelVO;
import com.agentsquad.squad.v2.model.vo.WorkspaceBootstrapVO;
import com.agentsquad.squad.v2.model.vo.WorkspaceFileUploadVO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 聊天工作台初始化
 * <p>
 * 汇总企业配置、生效模型与文件上传契约，供页面打开工作台时一次性渲染能力入口。
 */
@Service
public class ChatWorkspaceService {
    /**
     * 图片扩展名到 MIME 的映射，仅覆盖平台受支持的图片格式
     */
    private static final Map<String, String> IMAGE_EXTENSION_MIMES = mimes();

    @Resource
    private TenantConfigService tenantConfigService;

    @Resource
    private AgentRuntimeRegistry runtimeRegistry;

    @Resource
    private ChatFileProperties fileProperties;

    /**
     * 组装工作台初始化视图
     */
    public WorkspaceBootstrapVO bootstrap() {
        long tenantId = TenantContextUtils.currentTenantId();
        TenantConfigVO config = tenantConfigService.getConfig(tenantId);

        WorkspaceBootstrapVO view = new WorkspaceBootstrapVO();
        view.setTenantId(String.valueOf(tenantId));
        view.setEnterpriseType(config.getEnterpriseType());
        view.setUiFeatures(config.getUiFeatureJson() == null
                ? UiFeatureBO.defaults() : config.getUiFeatureJson());
        view.setActiveModel(activeModel(tenantId));
        view.setFileUpload(fileUpload(config));
        return view;
    }

    /**
     * 当前生效模型摘要；内置兜底无发布快照时关键字段为空
     */
    private WorkspaceActiveModelVO activeModel(long tenantId) {
        ActiveMasterRuntime runtime = runtimeRegistry.resolveTenantActiveRuntime(tenantId);
        ResolvedModelSpecBO spec = runtime.getModelSpec();
        WorkspaceActiveModelVO model = new WorkspaceActiveModelVO();
        if (spec == null) {
            return model;
        }
        model.setModelId(spec.getModelId() == null ? null : String.valueOf(spec.getModelId()));
        model.setModelName(spec.getModelName());
        model.setSupportsImageInput(spec.getSupportsImageInput());
        return model;
    }

    /**
     * 文件上传契约：平台总开关与企业开关合并计算，accept 按图片策略白名单推导
     */
    private WorkspaceFileUploadVO fileUpload(TenantConfigVO config) {
        WorkspaceFileUploadVO upload = new WorkspaceFileUploadVO();
        upload.setEnabled(fileProperties.isEnabled() && Boolean.TRUE.equals(config.getFileUploadEnabled()));
        FilePolicyBO policy = config.getFilePolicyJson() == null
                ? FilePolicyBO.defaults() : config.getFilePolicyJson();
        upload.setPolicy(policy);
        upload.setAccept(acceptMimes(policy));
        return upload;
    }

    private List<String> acceptMimes(FilePolicyBO policy) {
        if (policy == null || policy.getCategories() == null) {
            return List.of();
        }
        CategoryFilePolicyBO imagePolicy = policy.getCategories().get(FileCategory.IMAGE);
        if (imagePolicy == null || imagePolicy.getExtensions() == null) {
            return List.of();
        }
        List<String> mimes = new ArrayList<>();
        for (String extension : imagePolicy.getExtensions()) {
            String mime = IMAGE_EXTENSION_MIMES.get(extension);
            if (mime != null && !mimes.contains(mime)) {
                mimes.add(mime);
            }
        }
        return mimes;
    }

    private static Map<String, String> mimes() {
        Map<String, String> mimes = new LinkedHashMap<>();
        mimes.put("jpg", "image/jpeg");
        mimes.put("jpeg", "image/jpeg");
        mimes.put("png", "image/png");
        mimes.put("webp", "image/webp");
        return mimes;
    }
}
