package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.po.VectorStorePO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.vo.VectorStoreVO;

/**
 * 向量库配置转换
 * <p>
 * 把持久化模型投影为管理视图；连接用户名脱敏，密码仅回显是否已配置。
 */
public final class VectorStoreConverter {
    private VectorStoreConverter() {
    }

    /**
     * 投影为管理视图
     */
    public static VectorStoreVO toVO(VectorStorePO store) {
        VectorStoreVO view = new VectorStoreVO();
        view.setVectorStoreId(ConfigRules.text(store.getVectorStoreId()));
        view.setTenantId(ConfigRules.text(store.getTenantId()));
        view.setStoreCode(store.getStoreCode());
        view.setStoreName(store.getStoreName());
        view.setProvider(store.getProvider());
        view.setProviderDesc(store.getProvider() == null ? "" : store.getProvider().getDesc());
        view.setHost(store.getHost());
        view.setPort(store.getPort());
        view.setUsernameMasked(mask(store.getUsername()));
        view.setHasPassword(store.getPassword() != null && !store.getPassword().isBlank());
        view.setDatabaseName(store.getDatabaseName());
        view.setTableName(store.getTableName());
        view.setDimension(store.getDimension());
        view.setConfigJson(store.getConfigJson());
        view.setStatus(store.getStatus());
        view.setReadiness(store.getReadiness());
        view.setRevision(store.getRevision());
        view.setCreateTime(store.getCreateTime());
        view.setLastUpdateTime(store.getLastUpdateTime());
        return view;
    }

    /**
     * 用户名脱敏，仅保留首字符
     */
    private static String mask(String username) {
        if (username == null || username.isBlank()) {
            return "";
        }
        return username.length() == 1 ? "*" : username.charAt(0) + "****";
    }
}
