package com.agentsquad.squad.utils;

import com.agentsquad.squad.common.model.bo.CurrentUserBO;
import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.common.utils.IdentityAssertion;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Objects;

/**
 * 当前租户解析
 * <p>
 * 从当前请求的已验签用户身份取企业业务ID；非请求线程或身份缺失时回退默认企业，供运行链路与后台任务兜底。
 * 默认企业成员视为平台超管，可跨企业查询与操作各配置；普通用户一律限定本租户。
 */
public final class TenantContextUtils {
    /**
     * 平台共享资源归属企业ID（全租户共享默认 Agent 等平台级配置）
     */
    public static final long PLATFORM_SHARED_TENANT_ID = 0L;

    private static final long DEFAULT_TENANT_ID = 100001L;

    private TenantContextUtils() {
    }

    /**
     * 当前企业业务ID
     */
    public static long currentTenantId() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return DEFAULT_TENANT_ID;
        }
        Object value = attributes.getRequest().getAttribute(IdentityAssertion.ATTRIBUTE);
        if (!(value instanceof CurrentUserBO user) || user.getTenantId() == null || user.getTenantId().isBlank()) {
            return DEFAULT_TENANT_ID;
        }
        try {
            return Long.parseLong(user.getTenantId().trim());
        } catch (NumberFormatException invalid) {
            return DEFAULT_TENANT_ID;
        }
    }

    /**
     * 是否平台超管（以已验签身份中的显式超管标记为准，非请求线程默认 false）
     */
    public static boolean isPlatformAdmin() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return false;
        }
        Object value = attributes.getRequest().getAttribute(IdentityAssertion.ATTRIBUTE);
        return value instanceof CurrentUserBO user && user.isPlatformAdmin();
    }

    /**
     * 解析列表查询企业ID
     * <p>
     * 超管按请求指定企业过滤，传空表示查全部企业；普通用户强制限定本租户。
     */
    public static Long resolveQueryTenantId(Long requestedTenantId) {
        if (isPlatformAdmin()) {
            return requestedTenantId;
        }
        return currentTenantId();
    }

    /**
     * 解析新增归属企业ID
     * <p>
     * 平台超管新增默认归属全局共享（0），显式指定时按指定企业落库；普通用户始终归属当前企业。
     */
    public static long resolveCreateTenantId(Long requestedTenantId) {
        if (isPlatformAdmin()) {
            return requestedTenantId == null ? PLATFORM_SHARED_TENANT_ID : requestedTenantId;
        }
        return currentTenantId();
    }

    /**
     * 校验记录可读
     * <p>
     * 平台超管可读全部；普通用户可读本企业与全局共享（0）资源，他企业资源按不存在处理。
     */
    public static void assertReadable(Long recordTenantId) {
        if (isPlatformAdmin()) {
            return;
        }
        if (Objects.equals(recordTenantId, PLATFORM_SHARED_TENANT_ID)
                || Objects.equals(recordTenantId, currentTenantId())) {
            return;
        }
        throw new BusinessException(ApiCode.NOT_FOUND, "配置不存在");
    }

    /**
     * 判断当前用户是否可编辑指定租户资源
     * <p>
     * 平台超管可编辑全部；普通用户仅可编辑本企业资源，对全局共享（0）资源只读。
     */
    public static boolean canWrite(Long recordTenantId) {
        if (isPlatformAdmin()) {
            return true;
        }
        return Objects.equals(recordTenantId, currentTenantId());
    }

    /**
     * 校验记录可写（编辑、启停、删除等）
     * <p>
     * 普通用户尝试修改全局共享资源时返回 403；尝试修改他企业资源时返回 404。
     */
    public static void assertWritable(Long recordTenantId) {
        if (isPlatformAdmin()) {
            return;
        }
        if (Objects.equals(recordTenantId, currentTenantId())) {
            return;
        }
        if (Objects.equals(recordTenantId, PLATFORM_SHARED_TENANT_ID)) {
            throw new BusinessException(ApiCode.FORBIDDEN, "全局共享资源不可编辑，仅可关联使用");
        }
        throw new BusinessException(ApiCode.NOT_FOUND, "配置不存在");
    }

    /**
     * 判断归属主体是否可绑定目标资源
     * <p>
     * 平台共享主体（0）仅可绑定平台共享资源（0）；企业主体可绑定本企业或平台共享资源（0）。
     */
    public static boolean canBindResource(Long ownerTenantId, Long resourceTenantId) {
        if (ownerTenantId == null || resourceTenantId == null) {
            return false;
        }
        if (ownerTenantId == PLATFORM_SHARED_TENANT_ID) {
            return resourceTenantId == PLATFORM_SHARED_TENANT_ID;
        }
        return Objects.equals(ownerTenantId, resourceTenantId)
                || resourceTenantId == PLATFORM_SHARED_TENANT_ID;
    }
}