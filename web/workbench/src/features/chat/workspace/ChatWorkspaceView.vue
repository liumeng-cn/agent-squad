<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useConvsStore } from '../stores/convs'
import type { ChatSession, WorkspaceBootstrap } from '../model/chatTypes'
import { fetchWorkspaceBootstrap, readSession } from '../api/chatApi'
import { ApiError, errorMessage } from '../../../shared/http/http'
import AppIcon from '../../../shared/components/AppIcon.vue'
import WorkspaceSidebar from './WorkspaceSidebar.vue'
import WorkspacePanel from './WorkspacePanel.vue'

const route = useRoute()
const router = useRouter()
const sessions = useConvsStore()
const routeId = computed(() => typeof route.params.convId === 'string' ? route.params.convId : undefined)
const selected = computed(() => sessions.items.find(item => item.convId === routeId.value))
const agentName = computed(() => selected.value?.agentDisplayName || '业务助手')
const compact = ref(window.innerWidth < 1024 || localStorage.getItem('squad.sidebar.collapsed') === 'true')
const drawer = ref(false)
const narrow = ref(window.innerWidth < 1024)
const toggle = ref<HTMLButtonElement>()
const error = ref('')
const ready = ref(!routeId.value)
const initialSnapshot = ref<ChatSession>()
/** 工作台初始化契约；加载失败按文件上传未开启降级。 */
const bootstrap = ref<WorkspaceBootstrap | null>(null)
let selectionEpoch = 0

async function loadBootstrap() {
  try {
    bootstrap.value = await fetchWorkspaceBootstrap()
  } catch {
    bootstrap.value = null
  }
}

function resize() { narrow.value = window.innerWidth < 1024; if (!narrow.value) drawer.value = false }
async function closeDrawer() { drawer.value = false; await nextTick(); toggle.value?.focus() }
function toggleSidebar() {
  if (narrow.value) drawer.value = !drawer.value
  else { compact.value = !compact.value; localStorage.setItem('squad.sidebar.collapsed', String(compact.value)) }
}
function select(id: string) { void router.push({ name: 'chat-session', params: { convId: id } }); void closeDrawer() }
function create() { void router.push({ name: 'chat' }); void closeDrawer() }
function created(id: string) { void router.replace({ name: 'chat-session', params: { convId: id } }) }
function removed(id: string) { if (routeId.value === id) create() }
function keyboard(event: KeyboardEvent) { if (event.key === 'Escape' && drawer.value) void closeDrawer() }
watch(() => selected.value?.title, title => {
  document.title = `${title || (routeId.value ? '会话' : '新对话')} · Squad`
}, { immediate: true })
watch(routeId, async id => {
  const epoch = ++selectionEpoch
  const generation = sessions.generation
  error.value = ''
  initialSnapshot.value = undefined
  if (!id) { ready.value = true; return }
  ready.value = false
  try {
    const snapshot = await readSession(id)
    if (epoch !== selectionEpoch || generation !== sessions.generation) return
    if (snapshot.summary) sessions.upsert(snapshot.summary)
    initialSnapshot.value = snapshot
    ready.value = true
  } catch (reason) {
    if (epoch !== selectionEpoch || generation !== sessions.generation) return
    error.value = errorMessage(reason)
    if (reason instanceof ApiError && reason.code === 404) await router.replace({ name: 'chat' })
  }
}, { immediate: true })
onMounted(() => { document.body.classList.add('chat-workspace-open'); void sessions.load(); void loadBootstrap(); window.addEventListener('resize', resize); document.addEventListener('keydown', keyboard) })
onBeforeUnmount(() => { document.body.classList.remove('chat-workspace-open'); selectionEpoch++; window.removeEventListener('resize', resize); document.removeEventListener('keydown', keyboard) })
</script>

<template>
  <main class="app" :class="{ 'drawer-open': drawer, 'sidebar-hidden': compact || narrow }">
    <button v-if="drawer" class="drawer-backdrop" aria-label="关闭会话侧栏" @click="closeDrawer" />
    <div class="sidebar-shell" :class="{ 'drawer-visible': drawer }">
      <WorkspaceSidebar :selected-id="routeId" @toggle="toggleSidebar" @create="create" @select="select" @removed="removed" />
    </div>
    <div class="workspace">
      <div v-if="compact || narrow" class="floating-nav">
        <div class="brand-mark small"><img src="/brand/squad-icon.svg?v=2" alt="Squad" width="30" height="30" /></div>
        <div class="header-tools">
          <button ref="toggle" type="button" class="icon-btn" aria-label="展开会话侧栏" :aria-expanded="drawer" @click="toggleSidebar"><AppIcon name="panel" :size="16" /></button>
          <button type="button" class="icon-btn" aria-label="开启新对话" @click="create"><AppIcon name="plus" :size="16" /></button>
        </div>
      </div>
      <p v-if="error" class="page-error" role="alert">{{ error }}</p>
      <WorkspacePanel v-if="ready" :key="routeId || 'new'" :conv-id="routeId" :initial-snapshot="initialSnapshot" :agent-name="agentName" :bootstrap="bootstrap" @created="created" />
    </div>
  </main>
</template>

<style scoped>
/* 工作台可读性覆盖：默认浅色令牌在小字、图标与结构线上对比不足，仅在本作用域提亮，不影响管理台 */
.app {
  --ds-text-muted: #6b7585;
  --ds-border: #e0e5ec;
  --ds-border-2: #d8dee6;
  --ds-surface-subtle: #f5f7fa;
  height: 100dvh; min-height: 360px; display: flex; overflow: hidden; overscroll-behavior: none;
  background: var(--ds-surface); color: var(--ds-text);
}
.sidebar-shell { flex-shrink: 0; min-height: 0; display: flex; }
.workspace { position: relative; flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; background: var(--ds-surface); }
.sidebar-hidden .sidebar-shell:not(.drawer-visible) { display: none; }
.drawer-backdrop { position: fixed; inset: 0; z-index: 40; background: rgba(16, 24, 40, .32); border: 0; }
.sidebar-shell.drawer-visible { position: fixed; left: 0; top: 0; bottom: 0; z-index: 41; }
.page-error { font-size: 14px; color: var(--ds-danger); padding: 8px 22px; margin: 0; }
/* 顶栏移除后，仅在侧栏折叠/窄屏时保留左上角悬浮导航，不占用对话区高度 */
.floating-nav { position: absolute; top: 12px; left: 14px; z-index: 6; display: flex; align-items: center; gap: 10px; }
.brand-mark.small { width: 30px; height: 30px; display: grid; place-items: center; flex: none; }
.brand-mark.small img { width: 100%; height: 100%; display: block; filter: drop-shadow(0 2px 5px rgba(15, 23, 42, .08)); }
.header-tools { display: flex; align-items: center; gap: 2px; padding: 3px; border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-md); background: var(--ds-surface-subtle); }
.header-tools .icon-btn { width: 28px; height: 28px; display: grid; place-items: center; border: 0; border-radius: var(--ds-radius-sm); background: transparent; color: var(--ds-text-muted); }
.header-tools .icon-btn:hover { background: var(--ds-surface-hover); color: var(--ds-text); }
@media (max-width: 767px) { .floating-nav { gap: 8px; } }
</style>
