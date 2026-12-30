package com.agentsquad.squad.user.server.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.api.enums.TenantStatus;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.user.api.model.dto.TenantSaveDTO;
import com.agentsquad.squad.user.api.model.dto.UserTenantAssignDTO;
import com.agentsquad.squad.user.api.model.vo.TenantOptionVO;
import com.agentsquad.squad.user.api.model.vo.TenantVO;
import com.agentsquad.squad.user.server.converter.TenantConverter;
import com.agentsquad.squad.user.server.mapper.TenantMapper;
import com.agentsquad.squad.user.server.mapper.UserMapper;
import com.agentsquad.squad.user.server.model.po.TenantPO;
import com.agentsquad.squad.user.server.model.po.UserPO;
import com.agentsquad.squad.user.server.model.vo.ManagementUserVO;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 企业租户维护
 * <p>
 * 企业编码唯一由数据库约束裁决，资料与状态按版本号条件更新；默认企业保护与变更同事务。
 */
@Slf4j
@Service
public class TenantManagementService {
    private static final long DEFAULT_TENANT_ID = 100001L;

    @Resource
    private TenantMapper tenants;

    @Resource
    private UserMapper users;

    @Resource
    private PermissionService access;

    @Resource
    private ManagementQueryService queries;

    /**
     * 查询企业列表
     */
    public List<TenantVO> list(String keyword, String status) {
        access.require(PermissionCode.TENANT_QUERY);
        return TenantConverter.INSTANCE.tenants(tenants.tenantList(keyword, parseStatus(status)));
    }

    /**
     * 查询企业选项
     */
    public List<TenantOptionVO> options() {
        access.require(PermissionCode.TENANT_QUERY);
        return TenantConverter.INSTANCE.options(tenants.tenantOptions());
    }

    /**
     * 新增企业
     */
    @Transactional
    public TenantVO create(TenantSaveDTO request) {
        access.require(PermissionCode.TENANT_CREATE);
        String code = request.getTenantCode().strip();
        requireCodeAvailable(code, null);

        TenantPO tenant = new TenantPO();
        tenant.setTenantId(tenants.nextTenantId());
        tenant.setTenantCode(code);
        tenant.setTenantName(request.getTenantName().strip());
        tenant.setStatus(TenantStatus.ACTIVE);
        tenant.setRevision(0L);
        tenant.setCreatorId(access.actor());
        tenant.setLastUpdaterId(access.actor());
        try {
            tenants.insert(tenant);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(ApiCode.CONFLICT, "企业编码或编号已存在，请重试");
        }

        log.info("企业创建完成 tenantId={}", tenant.getTenantId());
        return detail(tenant.getTenantId());
    }

    /**
     * 修改企业资料
     */
    @Transactional
    public TenantVO update(long tenantId, TenantSaveDTO request) {
        access.require(PermissionCode.TENANT_UPDATE);
        TenantPO tenant = requireTenant(tenantId);
        String code = request.getTenantCode().strip();
        if (tenantId == DEFAULT_TENANT_ID && !tenant.getTenantCode().equals(code)) {
            throw new BusinessException(ApiCode.FORBIDDEN, "默认企业编码不允许修改");
        }
        if (!tenant.getTenantCode().equals(code)) {
            requireCodeAvailable(code, tenantId);
        }

        int changed = tenants.updateTenant(tenantId, code, request.getTenantName().strip(), tenant.getRevision(), access.actor());
        if (changed != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "企业已变更，请刷新后重试");
        }

        log.info("企业资料更新完成 tenantId={}", tenantId);
        return detail(tenantId);
    }

    /**
     * 切换企业状态
     */
    @Transactional
    public TenantVO changeStatus(long tenantId, String status) {
        access.require(PermissionCode.TENANT_STATUS);
        TenantStatus target = parseStatus(status);
        if (target == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "企业状态无效");
        }
        TenantPO tenant = requireTenant(tenantId);
        if (tenantId == DEFAULT_TENANT_ID && target == TenantStatus.DISABLED) {
            throw new BusinessException(ApiCode.CONFLICT, "默认企业不允许停用");
        }

        int changed = tenants.updateTenantStatus(tenantId, target, tenant.getRevision(), access.actor());
        if (changed != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "企业已变更，请刷新后重试");
        }

        log.info("企业状态更新完成 tenantId={}，status={}", tenantId, target);
        return detail(tenantId);
    }

    /**
     * 分配用户企业
     */
    @Transactional
    public ManagementUserVO assignUserTenant(String userId, UserTenantAssignDTO request) {
        access.require(PermissionCode.USER_ASSIGN_TENANT);
        Long id = access.userId(userId);
        TenantPO tenant = requireTenant(request.getTenantId());
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "目标企业已停用，不能分配");
        }
        UserPO user = users.selectOne(Wrappers.<UserPO>lambdaQuery()
                .eq(UserPO::getUserId, id)
                .isNull(UserPO::getDeletedAt));
        if (user == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "账号不存在");
        }

        int changed = users.updateUserTenant(id, request.getTenantId(), access.actor());
        if (changed != 1) {
            throw new BusinessException(ApiCode.CONFLICT, "账号已变更，请刷新后重试");
        }

        log.info("用户归属企业更新完成 userId={}，tenantId={}", id, request.getTenantId());
        return queries.member(id);
    }

    private TenantPO requireTenant(Long tenantId) {
        TenantPO tenant = tenants.selectOne(Wrappers.<TenantPO>lambdaQuery()
                .eq(TenantPO::getTenantId, tenantId));
        if (tenant == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "企业不存在");
        }
        return tenant;
    }

    private void requireCodeAvailable(String code, Long excludeTenantId) {
        Long count = tenants.selectCount(Wrappers.<TenantPO>lambdaQuery()
                .eq(TenantPO::getTenantCode, code)
                .ne(excludeTenantId != null, TenantPO::getTenantId, excludeTenantId));
        if (count > 0) {
            throw new BusinessException(ApiCode.CONFLICT, "企业编码已存在");
        }
    }

    private TenantVO detail(Long tenantId) {
        return TenantConverter.INSTANCE.tenant(tenants.tenantDetail(tenantId));
    }

    private TenantStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        TenantStatus parsed = TenantStatus.parse(status);
        if (parsed == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "企业状态无效");
        }
        return parsed;
    }
}