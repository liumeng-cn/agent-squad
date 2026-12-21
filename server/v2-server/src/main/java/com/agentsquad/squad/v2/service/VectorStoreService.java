package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.converter.VectorStoreConverter;
import com.agentsquad.squad.v2.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.dto.VectorStoreSaveDTO;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.mapper.VectorStoreMapper;
import com.agentsquad.squad.v2.po.VectorStorePO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.vo.VectorStoreVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量库配置管理
 * <p>
 * 维护外部向量存储的连接目录、启停与逻辑删除；密码只进不出，接口一律回显脱敏摘要。
 */
@Slf4j
@Service
public class VectorStoreService {
    private static final String CONFLICT = "向量库已被其他操作修改，请刷新后重试";

    @Resource
    private VectorStoreMapper stores;

    /**
     * 查询向量库列表
     */
    public List<VectorStoreVO> list(Long tenantId) {
        Long queryTenantId = TenantContextUtils.resolveQueryTenantId(tenantId);
        return stores.selectActiveList(queryTenantId).stream().map(VectorStoreConverter::toVO).toList();
    }

    /**
     * 查询向量库详情
     */
    public VectorStoreVO detail(long vectorStoreId) {
        return VectorStoreConverter.toVO(requireStore(vectorStoreId));
    }

    /**
     * 新增向量库
     */
    @Transactional
    public VectorStoreVO create(VectorStoreSaveDTO request) {
        long actorId = ConfigRules.actor();
        VectorStorePO store = new VectorStorePO();
        store.setVectorStoreId(IdWorker.getId());
        store.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        store.setStoreCode("vs-" + store.getVectorStoreId());
        applyForm(store, request, "");
        store.setStatus(ConfigStatus.ENABLED);
        store.setRevision(0L);
        store.setCreatorId(actorId);
        store.setCreatorName("");
        store.setLastUpdaterId(actorId);
        store.setLastUpdaterName("");
        stores.insert(store);
        log.info("向量库已创建，vectorStoreId={}，provider={}", store.getVectorStoreId(), store.getProvider());
        return detail(store.getVectorStoreId());
    }

    /**
     * 保存向量库改动
     */
    @Transactional
    public VectorStoreVO save(long vectorStoreId, VectorStoreSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        VectorStorePO existing = requireStore(vectorStoreId);
        VectorStorePO update = new VectorStorePO();
        update.setVectorStoreId(vectorStoreId);
        update.setTenantId(existing.getTenantId());
        applyForm(update, request, existing.getPassword());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(stores.updateByRevision(update), CONFLICT);
        return detail(vectorStoreId);
    }

    /**
     * 启用或停用向量库
     */
    @Transactional
    public VectorStoreVO saveStatus(long vectorStoreId, ConfigStatus status, ConfigRevisionDTO request) {
        VectorStorePO existing = requireStore(vectorStoreId);
        VectorStorePO update = new VectorStorePO();
        update.setVectorStoreId(vectorStoreId);
        update.setTenantId(existing.getTenantId());
        update.setStatus(status);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        int changed = stores.updateStatusByRevision(update);
        ConfigRules.requireChanged(changed, CONFLICT);
        return detail(vectorStoreId);
    }

    /**
     * 逻辑删除向量库
     */
    @Transactional
    public void delete(long vectorStoreId, ConfigRevisionDTO request) {
        VectorStorePO existing = requireStore(vectorStoreId);
        VectorStorePO update = new VectorStorePO();
        update.setVectorStoreId(vectorStoreId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(stores.softDeleteByRevision(update), CONFLICT);
    }

    /**
     * 读取可操作的向量库
     */
    public VectorStorePO requireStore(long vectorStoreId) {
        VectorStorePO store = stores.selectActiveById(vectorStoreId, TenantContextUtils.resolveQueryTenantId(null));
        if (store == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "向量库不存在");
        }
        TenantContextUtils.assertReadable(store.getTenantId());
        return store;
    }

    /**
     * 纯内存封装表单并判定就绪状态
     */
    private void applyForm(VectorStorePO store, VectorStoreSaveDTO request, String existingPassword) {
        store.setStoreName(request.getStoreName());
        store.setProvider(request.getProvider());
        store.setHost(request.getHost());
        store.setPort(request.getPort());
        store.setUsername(request.getUsername());
        String password = request.getPassword() == null || request.getPassword().isBlank()
                ? existingPassword : request.getPassword();
        store.setPassword(password == null ? "" : password);
        store.setDatabaseName(request.getDatabaseName());
        store.setTableName(request.getTableName());
        store.setDimension(request.getDimension());
        Map<String, Object> config = request.getConfigJson() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(request.getConfigJson());
        store.setConfigJson(config);
        boolean ready = !store.getHost().isBlank() && store.getDimension() != null;
        store.setReadiness(ready ? ConfigReadiness.READY : ConfigReadiness.INCOMPLETE);
    }
}
