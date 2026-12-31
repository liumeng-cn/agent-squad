// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import { reactive, ref } from 'vue'
import AgentEditView from './AgentEditView.vue'
import {
  getAgentWorkspace,
  listAgentModelOptions,
  saveAgent,
} from '../api/agentConfigApi'
import type { AgentDetail } from '../model/agentConfig'

const route = vi.hoisted(() => ({
  value: null as unknown as {
    params: Record<string, string>
    query: Record<string, string>
    path: string
    meta: Record<string, string>
  },
}))

const tenantState = vi.hoisted(() => ({ canFilterTenant: false }))
const router = vi.hoisted(() => ({ replace: vi.fn(), push: vi.fn() }))

vi.mock('vue-router', () => ({
  useRoute: () => route.value,
  useRouter: () => router,
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
}))
vi.mock('../../iam/stores/management', () => ({ useManagementStore: () => ({ menus: [], can: () => true }) }))
vi.mock('../../auth/stores/auth', () => ({ useAuthStore: () => ({ user: { effectiveDisplayName: '管理员' } }) }))
vi.mock('../../../layouts/management/components/confirmManagement', () => ({ confirmManagement: vi.fn(() => Promise.resolve(true)) }))
vi.mock('../../../layouts/management/composables/useTenantFilter', () => ({
  GLOBAL_TENANT_ID: '0',
  isGlobalTenant: (tenantId?: string) => tenantId === '0',
  useTenantFilter: () => ({
    canFilterTenant: ref(tenantState.canFilterTenant),
    tenantNameOf: (tenantId?: string) => (tenantId === '0' ? '全局共享' : '默认企业'),
    isGlobalTenant: (tenantId?: string) => tenantId === '0',
    isReadOnlyGlobal: (tenantId?: string) => tenantId === '0' && !tenantState.canFilterTenant,
    loadTenants: vi.fn(() => Promise.resolve()),
  }),
}))
vi.mock('../api/agentConfigApi', () => ({
  getAgentWorkspace: vi.fn(),
  listAgentModelOptions: vi.fn(() => Promise.resolve([])),
  createAgent: vi.fn(),
  saveAgent: vi.fn(),
}))

const RouterLink = { props: ['to'], template: '<a :href="String(to)"><slot /></a>' }

function detail(overrides: Partial<AgentDetail> = {}): AgentDetail {
  return {
    agent: {
      agentId: '10',
      agentCode: 'AGTM20261230001',
      agentName: '订单助手',
      displayAlias: '订单专员',
      agentType: 'MASTER',
      status: 'ENABLED',
      revision: 7,
      latestVersionId: '101',
      latestVersionNo: 1,
      latestReadiness: 'READY',
      description: '订单相关问题',
      currentReleaseId: null,
      currentReleaseNo: null,
      currentReleaseAt: null,
      publishState: 'UNPUBLISHED',
      toolCount: 1,
      subagentCount: 0,
      usageCount: 0,
      lastUpdateTime: '2026-12-30T08:00:00Z',
      tenantId: '100001',
    },
    latestVersion: {
      agentVersionId: '101',
      agentId: '10',
      versionNo: 1,
      readiness: 'READY',
      description: '订单相关问题',
      promptMode: 'STRUCTURED',
      promptSections: {
        role: '你是订单助手',
        goal: '解答订单状态',
        workflow: '',
        constraints: '',
        outputFormat: '',
      },
      systemPrompt: '## 角色与定位\n你是订单助手\n\n## 核心目标\n解答订单状态',
      maxIters: null,
      modelId: null,
      lastUpdateTime: '2026-12-30T08:00:00Z',
      tools: [],
      skills: [],
      knowledges: [],
      subagents: [],
    },
    versions: [{ versionId: '101', versionNo: 1, readiness: 'READY', lastUpdateTime: '2026-12-30T08:00:00Z' }],
    releases: [],
    usages: [],
    ...overrides,
  }
}

function mountView() {
  return mount(AgentEditView, { global: { stubs: { RouterLink } }, attachTo: document.body })
}

function button(view: ReturnType<typeof mountView>, text: string) {
  return view.findAll('button').find(item => item.text().trim() === text)!
}

beforeEach(() => {
  vi.clearAllMocks()
  tenantState.canFilterTenant = false
  route.value = reactive({ params: { id: '10' }, query: {}, path: '/management/agents/10', meta: { menuPath: '/management/agents' } })
  vi.mocked(getAgentWorkspace).mockResolvedValue(detail())
  vi.mocked(listAgentModelOptions).mockResolvedValue([])
})

it('opens directly in edit mode for own tenant agent and saves without horizontal bindings', async () => {
  const saved = detail()
  saved.agent.latestVersionNo = 2
  saved.agent.revision = 8
  vi.mocked(saveAgent).mockResolvedValue(saved)

  const view = mountView()
  await flushPromises()

  expect(listAgentModelOptions).toHaveBeenCalledWith('100001', 'CHAT')
  expect(view.text()).toContain('AGTM20261230001')
  expect(view.text()).toContain('基础信息')
  expect(view.text()).toContain('系统提示词')
  expect(view.text()).toContain('横向关联与发布已收口至「版本发布」')
  expect(button(view, '保存')).toBeDefined()

  await button(view, '保存').trigger('click')
  await flushPromises()

  expect(saveAgent).toHaveBeenCalledWith(
    '10',
    expect.objectContaining({
      revision: 7,
      agentName: '订单助手',
      displayAlias: '订单专员',
      promptMode: 'STRUCTURED',
      toolIds: [],
      skillIds: [],
      knowledgeIds: [],
      subagents: [],
    }),
  )
  view.unmount()
})

it('opens global shared agent as readonly for tenant users', async () => {
  const globalDetail = detail()
  globalDetail.agent.tenantId = '0'
  vi.mocked(getAgentWorkspace).mockResolvedValue(globalDetail)

  const view = mountView()
  await flushPromises()

  expect(view.text()).toContain('全局共享')
  expect(view.text()).toContain('只读')
  expect(button(view, '保存')).toBeUndefined()
  view.unmount()
})

it('switches to MARKDOWN prompt mode and previews rendered content', async () => {
  const saved = detail()
  vi.mocked(saveAgent).mockResolvedValue(saved)

  const view = mountView()
  await flushPromises()

  const mdRadio = view.findAll('.el-radio-button').find(item => item.text().trim() === '整体 Markdown')!
  await mdRadio.find('input').setValue(true)
  await flushPromises()

  expect(view.find('.md-prompt-wrap').exists()).toBe(true)
  expect(view.find('.md-prompt-preview').text()).toContain('你是订单助手')

  await button(view, '保存').trigger('click')
  await flushPromises()

  expect(saveAgent).toHaveBeenCalledWith(
    '10',
    expect.objectContaining({
      promptMode: 'MARKDOWN',
      systemPrompt: expect.stringContaining('你是订单助手'),
    }),
  )
  view.unmount()
})
