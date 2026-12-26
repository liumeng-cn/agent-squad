import { computed, ref } from 'vue'
import { apiGet } from '../../../shared/http/http'

/**
 * 企业筛选组合式函数
 *
 * 供模型 / MCP / 工具 / Agent 列表页共用：加载当前账号可见的企业选项，
 * 无权限或请求失败时静默降级为空列表（即不展示企业筛选）。
 */
export interface TenantOption {
  tenantId: string
  tenantCode: string
  tenantName: string
  status: string
}

async function fetchTenantOptionsSafe(): Promise<TenantOption[]> {
  try {
    const options = await apiGet<TenantOption[]>('/admin/tenants/options')
    return options ?? []
  } catch {
    return []
  }
}

export function useTenantFilter() {
  const tenantOptions = ref<TenantOption[]>([])
  const selectedTenantId = ref('')

  const canFilterTenant = computed(() => tenantOptions.value.length > 0)

  function tenantNameOf(tenantId?: string): string {
    const matched = tenantOptions.value.find(option => option.tenantId === tenantId)
    if (matched) {
      return matched.tenantName
    }
    if (tenantId === '0') {
      return '全租户共享'
    }
    if (tenantId === '100001') {
      return '默认企业'
    }
    return tenantId ? `企业 ${tenantId}` : '默认企业'
  }

  async function loadTenants(): Promise<void> {
    tenantOptions.value = await fetchTenantOptionsSafe()
  }

  return { tenantOptions, selectedTenantId, canFilterTenant, tenantNameOf, loadTenants }
}