/**
 * 管理台跨业务域共享的基础查询与乐观锁模型。
 */
export interface ChoiceOption<T extends string> { value: T; label: string }
export interface TenantScopedQuery { tenantId?: string }
export interface RevisionRequest { revision: number }
