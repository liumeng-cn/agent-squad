// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import ToolListView from './ToolListView.vue'
import { getTool, listTools } from '../api/agentConfigApi'
import type { Tool } from '../model/agentConfig'

const access = vi.hoisted(() => ({ codes: [] as string[] }))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: vi.fn() }),
  useRoute: () => ({ path: '/management/tools', meta: { menuPath: '/management/tools' }, query: {} }),
}))
vi.mock('../../iam/stores/management', () => ({
  useManagementStore: () => ({ menus: [], can: (code: string) => access.codes.includes(code) }),
}))
vi.mock('../../auth/stores/auth', () => ({ useAuthStore: () => ({ user: { effectiveDisplayName: '管理员' } }) }))
vi.mock('../../../layouts/management/components/confirmManagement', () => ({ confirmManagement: vi.fn(() => Promise.resolve(true)) }))
vi.mock('../api/agentConfigApi', () => ({
  listTools: vi.fn(),
  getTool: vi.fn(),
  getToolVersion: vi.fn(),
  getMcpServer: vi.fn(),
  getMcpServerVersion: vi.fn(),
  getAgent: vi.fn(),
  getAgentVersion: vi.fn(),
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
    toolCode: 'TOOL-H-20261124-001',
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
    lastUpdateTime: '2026-11-24T08:00:00Z',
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

it('renders tool list rows and filters by type pill', async () => {
  vi.mocked(listTools).mockResolvedValue([
    tool({}),
    tool({ toolId: '2', toolCode: 'TOOL-B-20261124-001', toolName: '当前时间', displayAlias: '', toolType: 'BUILTIN', exposedName: 'current_time' }),
  ])
  const view = mountView()
  await flushPromises()
  expect(view.findAll('.management-business-table tbody tr')).toHaveLength(2)
  expect(view.find('.management-business-table thead').text()).toContain('别称')
  expect(view.findAll('.management-business-table tbody tr')[0]!.text()).toContain('查订单')
  expect(view.find('.catalog-code-link').text()).toBe('TOOL-H-20261124-001')

  const builtinPill = view.findAll('.studio-pill').find(p => p.text().includes('内置工具'))!
  await builtinPill.trigger('click')
  const rows = view.findAll('.management-business-table tbody tr')
  expect(rows).toHaveLength(1)
  expect(rows[0]!.text()).toContain('当前时间')
  expect(rows[0]!.text()).toContain('TOOL-B-20261124-001')
  view.unmount()
})

it('switches to card view and remembers the choice', async () => {
  vi.mocked(listTools).mockResolvedValue([tool({})])
  const view = mountView()
  await flushPromises()

  const cardButton = view.findAll('.catalog-view-btn').find(b => b.text().includes('卡片'))!
  await cardButton.trigger('click')
  expect(view.findAll('.studio-card')).toHaveLength(1)
  expect(localStorage.getItem('squad.management.catalogViewMode')).toBe('card')

  const listButton = view.findAll('.catalog-view-btn').find(b => b.text().includes('列表'))!
  await listButton.trigger('click')
  expect(localStorage.getItem('squad.management.catalogViewMode')).toBe('list')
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
  vi.mocked(listTools).mockResolvedValue([tool({}), tool({ toolId: '2', toolCode: 'TOOL-H-20261124-002', usageCount: 0 })])
  const view = mountView()
  await flushPromises()

  const deleteButtons = view.findAll('.catalog-actions .el-button').filter(b => b.text() === '删除')
  expect(deleteButtons).toHaveLength(2)
  expect(deleteButtons[0]!.attributes('disabled')).toBeDefined()
  expect(deleteButtons[0]!.attributes('title')).toContain('已被 Agent 关联')
  expect(deleteButtons[1]!.attributes('disabled')).toBeUndefined()
  view.unmount()
})

it('opens the config version history dialog from the version link', async () => {
  vi.mocked(listTools).mockResolvedValue([tool({})])
  vi.mocked(getTool).mockResolvedValue({
    tool: tool({}),
    latestVersion: null,
    versions: [{ versionId: '11', versionNo: 2, readiness: 'READY', lastUpdateTime: '2026-11-24T08:00:00Z' }],
    usages: [],
  })
  const view = mountView()
  await flushPromises()

  await view.find('.catalog-version-link').trigger('click')
  await flushPromises()
  expect(getTool).toHaveBeenCalledWith('1')
  expect(document.body.textContent).toContain('历史版本列表 · 订单查询')
  expect(document.body.textContent).toContain('v2')
  view.unmount()
})
