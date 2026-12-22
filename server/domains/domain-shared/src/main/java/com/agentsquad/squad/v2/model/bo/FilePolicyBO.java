package com.agentsquad.squad.v2.model.bo;

import com.agentsquad.squad.v2.enums.FileCategory;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 企业文件上传策略
 * <p>
 * 由全局总量限制与分类型策略组成，作为企业配置 file_policy_json 的结构化模型持久化。
 */
@Data
public class FilePolicyBO {
    /**
     * 全局总量限制
     */
    private GlobalFileLimitBO global;

    /**
     * 分类型策略，键为文件类型；未包含的类型不开放上传
     */
    private Map<FileCategory, CategoryFilePolicyBO> categories;

    /**
     * 平台默认策略：全局限制加默认图片策略
     */
    public static FilePolicyBO defaults() {
        FilePolicyBO policy = new FilePolicyBO();
        policy.setGlobal(GlobalFileLimitBO.defaults());
        Map<FileCategory, CategoryFilePolicyBO> categories = new LinkedHashMap<>();
        categories.put(FileCategory.IMAGE, CategoryFilePolicyBO.defaultImage());
        policy.setCategories(categories);
        return policy;
    }
}
