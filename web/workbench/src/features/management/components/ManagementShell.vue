<script setup lang="ts">
import {
  ElConfigProvider,
} from 'element-plus'
import { computed, ref, watch } from 'vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { useRoute } from 'vue-router'
import { useAuthStore } from '../../auth/stores/auth'
import UserInitialAvatar from '../../user/components/UserInitialAvatar.vue'
import { useManagementStore } from '../stores/management'
import type { Menu } from '../model/management'
import ManagementTips from './ManagementTips.vue'
import 'element-plus/dist/index.css'
import '../management.css'

/**
 * 管理平台统一外壳：左侧固定导航栏（窄屏自动折叠抽屉）+ 顶部极简毛玻璃栏 + 浅灰主画布。
 */
const props = defineProps<{ current?: string }>()

interface NavLink {
  menuId: string
  name: string
  path: string
}
interface NavGroup {
  key: string
  title: string
  links: NavLink[]
}

const route = useRoute()
const access = useManagementStore()
const auth = useAuthStore()
const drawerOpen = ref(false)

const activePath = computed(() => String(route.meta.menuPath ?? route.path))

watch(activePath, () => {
  drawerOpen.value = false
})

function collectPages(nodes: Menu[]): NavLink[] {
  const links: NavLink[] = []
  for (const node of nodes) {
    if (node.type === 'PAGE' && node.routePath) {
      links.push({
        menuId: node.menuId,
        name: node.name,
        path: node.routePath,
      })
    }
    links.push(...collectPages(node.children))
  }
  return links
}

/**
 * 根节点（如“管理平台”）本身代表整个后台外壳，其直接挂靠的用户/角色/权限页归入“账号与权限”分组，
 * 与“Agent 配置”等子目录平级展示。
 */
const groups = computed<NavGroup[]>(() => {
  const result: NavGroup[] = []
  const loose: NavLink[] = []

  for (const node of access.menus) {
    if (node.type === 'PAGE') {
      loose.push(...collectPages([node]))
      continue
    }
    const directPages = collectPages(
      node.children.filter((child) => child.type === 'PAGE'),
    )
    if (directPages.length) {
      const groupTitle = node.code === 'management' ? '账号与权限' : node.name
      result.push({ key: node.menuId, title: groupTitle, links: directPages })
    }
    for (const child of node.children.filter(
      (item) => item.type === 'DIRECTORY',
    )) {
      const links = collectPages(child.children)
      if (links.length) {
        result.push({ key: child.menuId, title: child.name, links })
      }
    }
  }

  if (loose.length) {
    result.unshift({ key: 'loose', title: '账号与权限', links: loose })
  }
  return result
})

const activeGroup = computed(() =>
  groups.value.find((group) =>
    group.links.some((link) => link.path === activePath.value),
  ),
)
const activeLink = computed(() =>
  activeGroup.value?.links.find((link) => link.path === activePath.value),
)

const topTitle = computed(() => props.current || activeLink.value?.name || '管理平台')

function navIconKey(path: string): string {
  if (path.includes('/tenants')) return 'tenants'
  if (path.includes('/users')) return 'users'
  if (path.includes('/roles')) return 'roles'
  if (path.includes('/permissions')) return 'permissions'
  if (path.includes('/models')) return 'models'
  if (path.includes('/mcp-servers')) return 'mcp'
  if (path.includes('/tools')) return 'tools'
  if (path.includes('/agents')) return 'agents'
  if (path.includes('/knowledges')) return 'knowledge'
  if (path.includes('/vector-stores')) return 'vector'
  if (path.includes('/skills')) return 'skill'
  if (path.includes('/model-call-monitor')) return 'monitor'
  return 'default'
}
</script>

<template>
  <ElConfigProvider :locale="zhCn">
    <div class="management-platform mp-app">
      <!-- 窄屏遮罩 -->
      <div v-if="drawerOpen" class="mp-rail-backdrop" @click="drawerOpen = false" />

      <!-- 左侧导航栏 -->
      <aside class="mp-rail" :class="{ 'is-open': drawerOpen }">
        <RouterLink class="mp-rail-brand" :to="groups[0]?.links[0]?.path ?? '/management'">
          <span class="mp-brand-badge">
            <img src="/brand/squad-icon.svg" alt="" width="20" height="20" />
          </span>
          <strong class="mp-brand-title">Agent Squad</strong>
        </RouterLink>

        <nav class="mp-rail-nav" aria-label="管理菜单">
          <div v-for="group in groups" :key="group.key" class="mp-nav-group">
            <div class="mp-nav-group-title">{{ group.title }}</div>
            <RouterLink
              v-for="link in group.links"
              :key="link.menuId"
              :to="link.path"
              class="mp-nav-item"
              :class="{ 'is-active': activePath === link.path }"
            >
              <svg class="mp-nav-icon" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <template v-if="navIconKey(link.path) === 'tenants'">
                  <path d="M3.2 16.6h13.6" />
                  <path d="M5.4 16.6V4.9c0-.8.6-1.4 1.4-1.4h4.6c.8 0 1.4.6 1.4 1.4v11.7" />
                  <path d="M12.8 7.6h1.9c.8 0 1.4.6 1.4 1.4v7.6" />
                  <path d="M8 6.6h2M8 9.6h2M8 12.6h2" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'users'">
                  <circle cx="8" cy="6.5" r="2.75" />
                  <path d="M3.2 15.8c.5-2.6 2.5-4.1 4.8-4.1s4.3 1.5 4.8 4.1" />
                  <path d="M13.5 5.2a2.3 2.3 0 0 1 0 4.4M14.8 11.9c1.5.4 2.6 1.5 3 3.4" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'roles'">
                  <path d="M10 2.8 4.2 5.2v4.6c0 3.7 2.5 6.4 5.8 7.5 3.3-1.1 5.8-3.8 5.8-7.5V5.2L10 2.8Z" />
                  <path d="m7.7 10.1 1.6 1.6 3.2-3.4" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'permissions'">
                  <circle cx="7.2" cy="10" r="3" />
                  <path d="M10.2 10h6.6M14.2 10v2.4M16.4 10v1.8" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'models'">
                  <rect x="5" y="5" width="10" height="10" rx="2.2" />
                  <path d="M8 5V3M12 5V3M8 17v-2M12 17v-2M5 8H3M5 12H3M17 8h-2M17 12h-2" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'mcp'">
                  <path d="M7.5 12.5 5.6 14.4a2.4 2.4 0 0 1-3.4-3.4l2.4-2.4a2.4 2.4 0 0 1 3.4 0" />
                  <path d="m12.5 7.5 1.9-1.9a2.4 2.4 0 0 1 3.4 3.4l-2.4 2.4a2.4 2.4 0 0 1-3.4 0" />
                  <path d="m7.8 12.2 4.4-4.4" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'tools'">
                  <path d="M12.4 4.2a3.7 3.7 0 0 0-4.6 4.7l-4 4a1.5 1.5 0 0 0 2.1 2.1l4-4a3.7 3.7 0 0 0 4.7-4.6l-2 2-1.8-1.8 1.6-2.4Z" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'agents'">
                  <path d="M10 3.2 11.4 7.6 15.8 9 11.4 10.4 10 14.8 8.6 10.4 4.2 9 8.6 7.6 10 3.2Z" />
                  <path d="M15.4 13.4 16 15.2l1.8.6-1.8.6-.6 1.8-.6-1.8-1.8-.6 1.8-.6.6-1.8Z" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'knowledge'">
                  <path d="M10 5.6C8.6 4.4 6.8 4 3.8 4v10.8c3 0 4.8.4 6.2 1.6 1.4-1.2 3.2-1.6 6.2-1.6V4c-3 0-4.8.4-6.2 1.6Z" />
                  <path d="M10 5.6v10.8" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'vector'">
                  <ellipse cx="10" cy="5" rx="6.2" ry="2.4" />
                  <path d="M3.8 5v10c0 1.3 2.8 2.4 6.2 2.4s6.2-1.1 6.2-2.4V5" />
                  <path d="M3.8 10c0 1.3 2.8 2.4 6.2 2.4s6.2-1.1 6.2-2.4" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'skill'">
                  <path d="M10 2.8 4.8 8h3.1v3.2h4.2V8h3.1L10 2.8Z" />
                  <path d="M6.5 14.2h7M8 17h4" />
                </template>
                <template v-else-if="navIconKey(link.path) === 'monitor'">
                  <rect x="3" y="4" width="14" height="12" rx="2" />
                  <path d="M6 12.4 8.8 9.6l2.2 2 3-3.4" />
                </template>
                <template v-else>
                  <rect x="3.5" y="4.5" width="13" height="11" rx="2" />
                  <path d="M3.5 8.5h13" />
                </template>
              </svg>
              <span>{{ link.name }}</span>
            </RouterLink>
          </div>
        </nav>

        <footer class="mp-rail-foot">
          <div class="mp-user-pill">
            <UserInitialAvatar :name="auth.user?.effectiveDisplayName" />
            <div class="mp-user-meta">
              <div class="mp-user-name">{{ auth.user?.effectiveDisplayName || '管理员' }}</div>
              <div class="mp-user-role">管理控制台 · {{ activeGroup?.title || '工作台' }}</div>
            </div>
            <RouterLink class="mp-back-chat-icon" to="/chat" title="返回聊天" aria-label="返回聊天">
              <svg width="16" height="16" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
                <path d="M4.5 10h11M11 5.5 15.5 10 11 14.5" />
              </svg>
            </RouterLink>
          </div>
        </footer>
      </aside>

      <!-- 右侧主区域 -->
      <div class="mp-shell-main">
        <header class="mp-topbar">
          <div class="mp-topbar-left">
            <button
              type="button"
              class="mp-menu-btn"
              aria-label="展开导航菜单"
              @click="drawerOpen = !drawerOpen"
            >
              ☰
            </button>
            <span class="mp-topbar-title">{{ topTitle }}</span>
          </div>
          <div class="mp-topbar-right">
            <RouterLink class="mp-topbar-chat" to="/chat">返回聊天</RouterLink>
          </div>
        </header>

        <main class="mp-view">
          <slot />
        </main>
      </div>
    </div>
    <ManagementTips />
  </ElConfigProvider>
</template>
