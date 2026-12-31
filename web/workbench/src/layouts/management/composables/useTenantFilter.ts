import { computed, ref } from 'vue'
import { apiGet } from '../../../shared/http/http'
import { useAuthStore } from '../../../features/auth/stores/auth'

/**
 * 企业筛选组合式函数
 *
 * 供模型 / MCP / 工具 / Agent / 知识库 / 技能页面共用：加载并缓存当前账号可见的企业选项，
 * 无权限或请求失败时静默降级为空列表（即不展示企业筛选），并优先从登录用户企业名称解析展示。
 */
export interface TenantOption {
  tenantId: string
  tenantCode: string
  tenantName: string
  status: string
}

export const GLOBAL_TENANT_ID = '0'

export const GLOBAL_TENANT_OPTION: TenantOption = {
  tenantId: GLOBAL_TENANT_ID,
  tenantCode: 'GLOBAL',
  tenantName: '全局共享',
  status: 'ENABLED',
}

const sharedTenantOptions = ref<TenantOption[]>([])

export function isGlobalTenant(tenantId?: string | number): boolean {
  return String(tenantId ?? '') === GLOBAL_TENANT_ID
}

async function fetchTenantOptionsSafe(): Promise<TenantOption[]> {
  try {
    const options = await apiGet<TenantOption[]>('/admin/tenants/options')
    const list = options ?? []
    if (!list.length) {
      return []
    }
    const hasGlobal = list.some(item => String(item.tenantId) === GLOBAL_TENANT_ID)
    return hasGlobal ? list : [GLOBAL_TENANT_OPTION, ...list]
  } catch {
    return []
  }
}

export function useTenantFilter() {
  const selectedTenantId = ref('')

  const canFilterTenant = computed(() => sharedTenantOptions.value.length > 0)

  function currentUser() {
    try {
      return useAuthStore().user
    } catch {
      return null
    }
  }

  function tenantNameOf(tenantId?: string | number): string {
    const id = tenantId == null ? '' : String(tenantId).trim()
    if (id === GLOBAL_TENANT_ID) {
      return '全局共享'
    }
    const matched = sharedTenantOptions.value.find(option => String(option.tenantId) === id)
    if (matched) {
      return matched.tenantName
    }
    const user = currentUser()
    if (user?.tenantId != null && String(user.tenantId) === id && user.tenantName) {
      return user.tenantName
    }
    if (id === '100001') {
      return '默认企业'
    }
    return id || user?.tenantName || '默认企业'
  }

  /**
   * 普通企业用户查看全局共享（tenantId = 0）资源时仅允许只读浏览与关联使用
   */
  function isReadOnlyGlobal(tenantId?: string | number): boolean {
    return isGlobalTenant(tenantId) && !canFilterTenant.value
  }

  async function loadTenants(): Promise<void> {
    sharedTenantOptions.value = await fetchTenantOptionsSafe()
  }

  return {
    tenantOptions: sharedTenantOptions,
    selectedTenantId,
    canFilterTenant,
    tenantNameOf,
    isGlobalTenant,
    isReadOnlyGlobal,
    loadTenants,
  }
}