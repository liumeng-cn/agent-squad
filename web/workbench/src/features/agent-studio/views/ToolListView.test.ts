// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import ToolListView from './ToolListView.vue'
import { listTools } from '../api/agentConfigApi'
import type { Tool } from '../model/agentConfig'

const access = vi.hoisted(() => ({ codes: [] as string[] }))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  useRoute: () => ({ path: '/management/tools', meta: { menuPath: '/management/tools' }, query: {} }),
}))
vi.mock('../../iam/stores/management', () => ({
  useManagementStore: () => ({ menus: [], can: (code: string) => access.codes.includes(code) }),
}))
vi.mock('../../auth/stores/auth', () => ({ useAuthStore: () => ({ user: { effectiveDisplayName: '管理员' } }) }))
vi.mock('../../../layouts/management/components/confirmManagement', () => ({ confirmManagement: vi.fn(() => Promise.resolve(true)) }))
vi.mock('../../../layouts/management/composables/useTenantFilter', () => ({
  GLOBAL_TENANT_ID: '0',
  isGlobalTenant: (tenantId?: string) => tenantId === '0',
  useTenantFilter: () => ({
    selectedTenantId: ref(''),
    canFilterTenant: ref(false),
    tenantOptions: ref([]),
    tenantNameOf: (tenantId?: string) => (tenantId === '0' ? '全局共享' : '默认企业'),
    isGlobalTenant: (tenantId?: string) => tenantId === '0',
    isReadOnlyGlobal: (tenantId?: string) => tenantId === '0',
    loadTenants: vi.fn(() => Promise.resolve()),
  }),
}))
vi.mock('../api/agentConfigApi', () => ({
  listTools: vi.fn(),
  enableTool: vi.fn(),
  disableTool: vi.fn(),
  deleteTool: vi.fn(),
}))

const RouterLink = {
  props: ['to', 'custom'],
  template: '<slot v-if="custom" :navigate="() => {}" /><a v-else :href="String(to)"><slot /></a>',
}

function tool(overrides: Partial<Tool>): Tool {
  return {
    toolId: '1',
    toolCode: 'TOOLH20261230001',
    toolName: '订单查询',
    displayAlias: '查订单',
    toolType: 'HTTP',
    status: 'ENABLED',
    revision: 3,
    latestVersionId: '11',
    latestVersionNo: 2,
    latestReadiness: 'READY',
    exposedName: 'query_order',
    description: '查询订单',
    readOnly: true,
    usageCount: 1,
    lastUpdateTime: '2026-12-30T08:00:00Z',
    tenantId: '100001',
    ...overrides,
  }
}

function mountView() {
  return mount(ToolListView, { global: { stubs: { RouterLink } } })
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  access.codes = ['management:tool:query', 'management:tool:edit', 'management:tool:publish']
})

it('renders pure table rows, hides BUILTIN tools, and filters by visible type pill', async () => {
  vi.mocked(listTools).mockResolvedValue([
    tool({}),
    tool({ toolId: '2', toolCode: 'TOOLM20261230001', toolName: '物流轨迹', displayAlias: '', toolType: 'MCP', exposedName: 'track_order' }),
    tool({ toolId: '3', toolCode: 'TOOLB20261230001', toolName: '当前时间', displayAlias: '', toolType: 'BUILTIN', exposedName: 'current_time' }),
  ])
  const view = mountView()
  await flushPromises()

  expect(view.find('.catalog-view-btn').exists()).toBe(false)
  expect(view.find('.management-business-table thead').text()).toContain('所属范围')
  expect(view.findAll('.management-business-table tbody tr')).toHaveLength(2)
  expect(view.text()).not.toContain('当前时间')
  expect(view.text()).not.toContain('内置工具')
  expect(view.findAll('.management-business-table tbody tr')[0]!.text()).toContain('TOOLH20261230001')

  const mcpPill = view.findAll('.studio-pill').find(p => p.text().includes('MCP'))!
  await mcpPill.trigger('click')
  const rows = view.findAll('.management-business-table tbody tr')
  expect(rows).toHaveLength(1)
  expect(rows[0]!.text()).toContain('物流轨迹')
  expect(rows[0]!.text()).toContain('TOOLM20261230001')
  view.unmount()
})

it('shows global shared resources as readonly for tenant users', async () => {
  vi.mocked(listTools).mockResolvedValue([tool({ tenantId: '0', usageCount: 0 })])
  const view = mountView()
  await flushPromises()

  const rowText = view.find('.management-business-table tbody tr').text()
  expect(rowText).toContain('全局共享')
  const actions = view.findAll('.catalog-actions .el-button')
  expect(actions).toHaveLength(1)
  expect(actions[0]!.text()).toBe('查看')
  view.unmount()
})

it('hides write actions without edit or publish permission', async () => {
  access.codes = ['management:tool:query']
  vi.mocked(listTools).mockResolvedValue([tool({})])
  const view = mountView()
  await flushPromises()

  expect(view.text()).not.toContain('新增工具')
  expect(view.findAll('.catalog-actions .el-button')).toHaveLength(1)
  expect(view.text()).toContain('查看')
  view.unmount()
})

it('disables delete for tools already referenced by an agent', async () => {
  vi.mocked(listTools).mockResolvedValue([tool({}), tool({ toolId: '2', toolCode: 'TOOLH20261230002', usageCount: 0 })])
  const view = mountView()
  await flushPromises()

  const deleteButtons = view.findAll('.catalog-actions .el-button').filter(b => b.text() === '删除')
  expect(deleteButtons).toHaveLength(2)
  expect(deleteButtons[0]!.attributes('disabled')).toBeDefined()
  expect(deleteButtons[0]!.attributes('title')).toContain('已被 Agent 关联')
  expect(deleteButtons[1]!.attributes('disabled')).toBeUndefined()
  view.unmount()
})
