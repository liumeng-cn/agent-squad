export type RbacStatus = 'ACTIVE' | 'DISABLED'
export type MemberStatus = RbacStatus | 'UNASSIGNED'
export type PermissionCode = 'management:user:query' | 'management:user:assign-role' | 'management:user:assign-tenant' | 'management:user:enable' | 'management:user:disable' | 'management:tenant:query' | 'management:tenant:create' | 'management:tenant:update' | 'management:tenant:status' | 'management:role:query' | 'management:role:create' | 'management:role:update' | 'management:role:apply' | 'management:role:enable' | 'management:role:disable' | 'management:permission:query' | 'management:agent:query' | 'management:agent:edit' | 'management:agent:publish' | 'management:tool:query' | 'management:tool:edit' | 'management:tool:publish' | 'management:mcp:query' | 'management:mcp:edit' | 'management:mcp:publish' | 'management:model:query' | 'management:model:edit' | 'management:model:publish' | 'management:knowledge:query' | 'management:knowledge:edit' | 'management:knowledge:publish' | 'management:vector-store:query' | 'management:vector-store:edit' | 'management:vector-store:publish' | 'management:skill:query' | 'management:skill:edit' | 'management:skill:publish' | 'management:monitor:query'
export interface Access { canAccess: boolean; permissionCodes: PermissionCode[]; menus: Menu[] }
export interface Query { keyword: string; status: MemberStatus | null; tenantId?: string; current: number; size: number }
export interface Role {
  roleId: string; code: string; name: string; description: string; status: RbacStatus; builtIn: boolean
  version: number; appliedVersion: number | null; memberCount: number; lastUpdateTime: string
  draftMenuIds: string[]; appliedMenuIds: string[]
  draftPermissionCodes: PermissionCode[] | null; appliedPermissionCodes: PermissionCode[] | null
}
export interface Member {
  userId: string; username: string; displayName: string; phone: string; status: MemberStatus
  tenantId?: string; tenantName?: string
  version: number; roleNames: string; roleIds: string[]; lastUpdateTime: string
}
export interface Permission { code: PermissionCode; name: string; module: string; description: string }
export interface RoleDraft { code: string; name: string; description: string }

export interface MenuFunction { code: PermissionCode; name: string; menuId: string; status: RbacStatus; selectable: boolean; disabledReason: string | null }
export interface Menu { menuId: string; parentMenuId: string | null; code: string; name: string; type: 'DIRECTORY' | 'PAGE'; routeName: string | null; routePath: string | null; status: RbacStatus; selectable: boolean; disabledReason: string | null; children: Menu[]; functions: MenuFunction[] }
