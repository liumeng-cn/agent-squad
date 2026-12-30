package com.agentsquad.squad.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 租户资源绑定边界单元测试
 */
class TenantContextUtilsTest {
    @Test
    void shouldAllowSharedOwnerBindOnlySharedResources() {
        assertTrue(TenantContextUtils.canBindResource(0L, 0L));
        assertFalse(TenantContextUtils.canBindResource(0L, 100001L));
    }

    @Test
    void shouldAllowTenantOwnerBindSelfOrSharedResourcesOnly() {
        assertTrue(TenantContextUtils.canBindResource(100001L, 100001L));
        assertTrue(TenantContextUtils.canBindResource(100001L, 0L));
        assertFalse(TenantContextUtils.canBindResource(100001L, 100002L));
    }

    @Test
    void shouldRejectNullTenantIds() {
        assertFalse(TenantContextUtils.canBindResource(null, 0L));
        assertFalse(TenantContextUtils.canBindResource(100001L, null));
    }
}
