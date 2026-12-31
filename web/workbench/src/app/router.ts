import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useManagementStore } from '../features/iam/stores/management'
import { useAuthStore } from '../features/auth/stores/auth'
import type { PermissionCode } from '../features/iam/model/management'

declare module 'vue-router' {
  interface RouteMeta {
    public?: boolean
    /** 管理页所属分区 */
    managementSection?: string
    /** 侧栏高亮与菜单授权使用的页面路径；编辑页指向所属列表页 */
    menuPath?: string
    /** 进入页面所需的功能权限 */
    permission?: PermissionCode
    /** 编辑页以 new 作为 ID 新建资源时额外需要的功能权限 */
    createPermission?: PermissionCode
  }
}

const managementView = () => import('../features/iam/views/ManagementView.vue')

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: { name: 'chat' } },
  { path: '/login', name: 'login', component: () => import('../features/auth/views/AuthView.vue'), meta: { public: true } },
  { path: '/register', name: 'register', component: () => import('../features/auth/views/AuthView.vue'), meta: { public: true } },
  { path: '/chat/:convId', name: 'chat-session', component: () => import('../features/chat/workspace/ChatWorkspaceView.vue') },
  { path: '/chat', name: 'chat', component: () => import('../features/chat/workspace/ChatWorkspaceView.vue') },
  { path: '/management', redirect: '/management/roles' },
  {
    path: '/management/tenants',
    name: 'management-tenants',
    component: () => import('../features/iam/views/TenantListView.vue'),
    meta: { managementSection: 'tenants', menuPath: '/management/tenants', permission: 'management:tenant:query' },
  },
  {
    path: '/management/tenants/:id/config',
    name: 'management-tenant-config',
    component: () => import('../features/agent-studio/views/TenantConfigEditView.vue'),
    meta: { managementSection: 'tenants', menuPath: '/management/tenants', permission: 'management:tenant:query' },
  },
  { path: '/management/users', component: managementView, meta: { managementSection: 'users', menuPath: '/management/users', permission: 'management:user:query' } },
  { path: '/management/roles', component: managementView, meta: { managementSection: 'roles', menuPath: '/management/roles', permission: 'management:role:query' } },
  { path: '/management/permissions', component: managementView, meta: { managementSection: 'permissions', menuPath: '/management/permissions', permission: 'management:permission:query' } },
  {
    path: '/management/models',
    name: 'management-models',
    component: () => import('../features/agent-studio/views/ModelListView.vue'),
    meta: { managementSection: 'models', menuPath: '/management/models', permission: 'management:model:query' },
  },
  {
    path: '/management/models/:id',
    name: 'management-model',
    component: () => import('../features/agent-studio/views/ModelEditView.vue'),
    meta: { managementSection: 'models', menuPath: '/management/models', permission: 'management:model:query', createPermission: 'management:model:edit' },
  },
  {
    path: '/management/mcp-servers',
    name: 'management-mcp-servers',
    component: () => import('../features/agent-studio/views/McpServerListView.vue'),
    meta: { managementSection: 'mcp-servers', menuPath: '/management/mcp-servers', permission: 'management:mcp:query' },
  },
  {
    path: '/management/mcp-servers/:id',
    name: 'management-mcp-server',
    component: () => import('../features/agent-studio/views/McpServerEditView.vue'),
    meta: { managementSection: 'mcp-servers', menuPath: '/management/mcp-servers', permission: 'management:mcp:query', createPermission: 'management:mcp:edit' },
  },
  {
    path: '/management/tools',
    name: 'management-tools',
    component: () => import('../features/agent-studio/views/ToolListView.vue'),
    meta: { managementSection: 'tools', menuPath: '/management/tools', permission: 'management:tool:query' },
  },
  {
    path: '/management/tools/:id',
    name: 'management-tool',
    component: () => import('../features/agent-studio/views/ToolEditView.vue'),
    meta: { managementSection: 'tools', menuPath: '/management/tools', permission: 'management:tool:query', createPermission: 'management:tool:edit' },
  },
  {
    path: '/management/agents',
    name: 'management-agents',
    component: () => import('../features/agent-studio/views/AgentListView.vue'),
    meta: { managementSection: 'agents', menuPath: '/management/agents', permission: 'management:agent:query' },
  },
  {
    path: '/management/agents/:id',
    name: 'management-agent',
    component: () => import('../features/agent-studio/views/AgentEditView.vue'),
    meta: { managementSection: 'agents', menuPath: '/management/agents', permission: 'management:agent:query', createPermission: 'management:agent:edit' },
  },
  {
    path: '/management/agents/:id/workspace',
    name: 'management-agent-workspace',
    component: () => import('../features/agent-studio/views/AgentEditView.vue'),
    meta: { managementSection: 'agents', menuPath: '/management/agents', permission: 'management:agent:query', createPermission: 'management:agent:edit' },
  },
  {
    path: '/management/releases',
    name: 'management-releases',
    component: () => import('../features/agent-studio/views/AgentReleaseWorkbenchView.vue'),
    meta: { managementSection: 'releases', menuPath: '/management/releases', permission: 'management:agent:query' },
  },
  {
    path: '/management/knowledges',
    name: 'management-knowledges',
    component: () => import('../features/knowledge/views/KnowledgeListView.vue'),
    meta: { managementSection: 'knowledges', menuPath: '/management/knowledges', permission: 'management:knowledge:query' },
  },
  {
    path: '/management/knowledges/new',
    name: 'management-knowledge-new',
    component: () => import('../features/knowledge/views/KnowledgeDetailView.vue'),
    meta: { managementSection: 'knowledges', menuPath: '/management/knowledges', permission: 'management:knowledge:edit' },
  },
  {
    path: '/management/knowledges/:id',
    name: 'management-knowledge-detail',
    component: () => import('../features/knowledge/views/KnowledgeDetailView.vue'),
    meta: { managementSection: 'knowledges', menuPath: '/management/knowledges', permission: 'management:knowledge:query' },
  },
  {
    path: '/management/knowledges/:id/docs/new',
    name: 'management-knowledge-doc-new',
    component: () => import('../features/knowledge/views/KnowledgeDocDetailView.vue'),
    meta: { managementSection: 'knowledges', menuPath: '/management/knowledges', permission: 'management:knowledge:edit' },
  },
  {
    path: '/management/knowledges/:id/docs/:docId',
    name: 'management-knowledge-doc-detail',
    component: () => import('../features/knowledge/views/KnowledgeDocDetailView.vue'),
    meta: { managementSection: 'knowledges', menuPath: '/management/knowledges', permission: 'management:knowledge:query' },
  },
  {
    path: '/management/skills',
    name: 'management-skills',
    component: () => import('../features/skill/views/SkillListView.vue'),
    meta: { managementSection: 'skills', menuPath: '/management/skills', permission: 'management:skill:query' },
  },
  {
    path: '/management/skills/install',
    name: 'management-skill-install',
    component: () => import('../features/skill/views/SkillDetailView.vue'),
    meta: { managementSection: 'skills', menuPath: '/management/skills', permission: 'management:skill:edit' },
  },
  {
    path: '/management/skills/:id',
    name: 'management-skill-detail',
    component: () => import('../features/skill/views/SkillDetailView.vue'),
    meta: { managementSection: 'skills', menuPath: '/management/skills', permission: 'management:skill:query' },
  },
  {
    path: '/management/model-call-monitor',
    name: 'management-model-call-monitor',
    component: () => import('../features/monitor/views/ModelCallMonitorView.vue'),
    meta: { managementSection: 'model-call-monitor', menuPath: '/management/model-call-monitor', permission: 'management:monitor:query' },
  },
  { path: '/:pathMatch(.*)*', redirect: { name: 'chat' } },
]

export const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach(async (to) => {
  if (to.meta.public) {
    document.title = `${to.name === 'register' ? '注册' : '登录'} · Squad`
    return true
  }
  if (!useAuthStore().user && !await useAuthStore().ensureSession()) {
    return { name: 'login' }
  }

  if (to.meta.managementSection) {
    const access = useManagementStore()
    try {
      if (!await access.refresh()) {
        return { name: 'chat' }
      }
    } catch {
      return { name: 'chat' }
    }

    // 菜单未授权时回到首个有权页面；编辑页还需要对应的功能权限，缺少时回到所属列表页。
    const menuPath = to.meta.menuPath ?? to.path
    if (!access.hasMenu(menuPath)) {
      const first = access.pages()[0]
      return first?.routePath || { name: 'chat' }
    }
    const isListPage = to.path === menuPath
    const creating = to.params.id === 'new'
    const required = creating ? to.meta.createPermission : to.meta.permission
    if (!isListPage && required && !access.can(required)) {
      return menuPath
    }
    document.title = '管理平台 · Squad'
  }
  return true
})
