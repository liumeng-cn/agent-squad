import { apiGet, apiPost, apiPut } from '../../../shared/http/http'
import type { Member } from '../model/management'

export interface TenantItem {
  tenantId: string
  tenantCode: string
  tenantName: string
  status: 'ACTIVE' | 'DISABLED'
  userCount: number
  createTime: string
  lastUpdateTime: string
}

export interface TenantOption {
  tenantId: string
  tenantCode: string
  tenantName: string
  status: 'ACTIVE' | 'DISABLED'
}

export interface TenantSaveInput {
  tenantCode: string
  tenantName: string
}

const base = '/user-server/api/v2/users/management/tenants'

export function fetchTenants(params?: { keyword?: string; status?: string }): Promise<TenantItem[]> {
  const search = new URLSearchParams()
  if (params?.keyword) {
    search.set('keyword', params.keyword)
  }
  if (params?.status) {
    search.set('status', params.status)
  }
  const suffix = search.toString()
  return apiGet<TenantItem[]>(suffix ? `${base}?${suffix}` : base)
}

export const fetchTenantOptions = () => apiGet<TenantOption[]>(`${base}/options`)
export const createTenant = (payload: TenantSaveInput) => apiPost<TenantItem>(base, payload)
export const updateTenant = (tenantId: string, payload: TenantSaveInput) => apiPut<TenantItem>(`${base}/${encodeURIComponent(tenantId)}`, payload)
export const enableTenant = (tenantId: string) => apiPost<TenantItem>(`${base}/${encodeURIComponent(tenantId)}/enable`)
export const disableTenant = (tenantId: string) => apiPost<TenantItem>(`${base}/${encodeURIComponent(tenantId)}/disable`)
export const assignUserTenant = (userId: string, tenantId: number | string) =>
  apiPut<Member>(`/user-server/api/v2/users/management/users/${encodeURIComponent(userId)}/tenant`, { tenantId: Number(tenantId) })