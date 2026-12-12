<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useConvsStore } from '../stores/convs'
import type { ChatSession } from '../model/chatTypes'
import { readSession } from '../api/chatApi'
import { ApiError, errorMessage } from '../../../shared/http/http'
import ChatIcon from '../components/ChatIcon.vue'
import ChatSidebar from '../components/ChatSidebar.vue'
import ChatConvPanel from '../components/ChatConvPanel.vue'
const route = useRoute()
const router = useRouter()
const sessions = useConvsStore()
const routeId = computed(() => typeof route.params.convId === 'string' ? route.params.convId : undefined)
const selected = computed(() => sessions.items.find(item => item.convId === routeId.value))
const compact = ref(window.innerWidth < 1024 || localStorage.getItem('squad.sidebar.collapsed') === 'true')
const drawer = ref(false)
const narrow = ref(window.innerWidth < 1024)
const toggle = ref<HTMLButtonElement>()
const error = ref('')
const ready = ref(!routeId.value)
const initialSnapshot = ref<ChatSession>()
let selectionEpoch = 0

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
watch(() => selected.value?.title, title => { document.title = `${title || (routeId.value ? '会话' : '新对话')} · Squad` }, { immediate: true })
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
onMounted(() => { void sessions.load(); window.addEventListener('resize', resize); document.addEventListener('keydown', keyboard) })
onBeforeUnmount(() => { selectionEpoch++; window.removeEventListener('resize', resize); document.removeEventListener('keydown', keyboard) })
</script>
<template>
  <main class="chat-workspace" :class="{ 'drawer-open': drawer, 'sidebar-hidden': compact || narrow }">
    <button v-if="drawer" class="drawer-backdrop" aria-label="关闭会话侧栏" @click="closeDrawer" />
    <div class="sidebar-shell" :class="{ 'drawer-visible': drawer }"><ChatSidebar :selected-id="routeId" :collapsed="drawer ? false : compact" @toggle="toggleSidebar" @create="create" @select="select" @removed="removed" /></div>
    <div class="workspace-main">
      <header class="chat-header">
        <div v-if="compact || narrow" class="header-navigation"><img src="/brand/squad-symbol.svg" alt="Squad" width="32" height="32" /><div class="header-tools"><button ref="toggle" type="button" class="sidebar-toggle" aria-label="展开会话侧栏" :aria-expanded="drawer" @click="toggleSidebar"><ChatIcon name="sidebar" :size="18" /></button><button type="button" class="sidebar-toggle" aria-label="开启新对话" @click="create"><ChatIcon name="new" :size="18" /></button></div></div>
        <span v-if="!compact && !narrow" class="header-avatar"><ChatIcon name="sparkle" :size="17" /></span>
        <span class="header-title">{{ selected?.title || '新对话' }}</span>
        <span v-if="selected?.agentDisplayName" class="demo-label">{{ selected.agentDisplayName }}</span>
      </header>
      <p v-if="error" class="page-error" role="alert">{{ error }}</p>
      <ChatConvPanel
        v-if="ready"
        :key="routeId || 'new'"
        :conv-id="routeId"
        :initial-snapshot="initialSnapshot"
        @created="created"
      />
    </div>
  </main>
</template>
<style scoped>
.chat-workspace{display:flex;width:100%;height:100dvh;min-height:360px;background:var(--surface);color:var(--text)}.workspace-main{display:flex;flex-direction:column;min-width:0;flex:1;min-height:0}.chat-header{height:64px;flex-shrink:0;display:flex;align-items:center;gap:12px;padding:0 28px;font-size:14.5px;color:var(--text);font-weight:550;background:var(--surface);border-bottom:1px solid var(--border-subtle)}.header-avatar{display:grid;place-items:center;width:30px;height:30px;flex-shrink:0;border-radius:9px;background:var(--accent-soft);color:var(--accent)}.header-title{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.demo-label{margin-left:auto;flex-shrink:0;display:inline-flex;align-items:center;font-size:11.5px;color:var(--text-secondary);background:var(--surface-subtle);border:1px solid var(--border);border-radius:999px;padding:4px 10px}.sidebar-toggle{display:grid;place-items:center;width:36px;height:36px;border:0;background:none;color:var(--text-secondary);border-radius:var(--radius-md)}.header-navigation>img{object-fit:contain}.header-navigation{display:flex;align-items:center;gap:14px}.header-tools{display:flex;align-items:center;gap:2px;padding:3px 6px;border:1px solid var(--border);border-radius:999px;box-shadow:var(--shadow-sm)}.sidebar-toggle:hover{background:var(--hover)}.sidebar-hidden .sidebar-shell:not(.drawer-visible){display:none}.page-error{font-size:13px;color:var(--danger);padding:0 28px}.drawer-backdrop{position:fixed;inset:0;z-index:40;background:#20263045;border:0}.sidebar-shell{flex-shrink:0}.sidebar-shell.drawer-visible{position:fixed;left:0;top:0;z-index:41}.drawer-visible :deep(.chat-sidebar){width:min(300px,85vw)}@media(max-width:1023px){.sidebar-toggle{display:grid}.sidebar-shell:not(.drawer-visible) :deep(.chat-sidebar){width:64px}.chat-header{padding:0 16px}}@media(max-width:767px){.sidebar-shell:not(.drawer-visible){display:none}.chat-header{height:60px;padding:0 16px;gap:12px}.header-navigation{gap:10px}.demo-label{display:none}}
</style>
