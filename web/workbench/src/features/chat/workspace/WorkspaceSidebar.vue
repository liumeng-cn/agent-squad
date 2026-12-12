<script setup lang="ts">
import { computed, nextTick, onMounted, onBeforeUnmount, ref } from 'vue'
import { useConvsStore } from '../stores/convs'
import { groupSessions } from '../model/sessionGroups'
import type { ConvSummary } from '../model/conv'
import { ApiError, errorMessage } from '../../../shared/http/http'
import { readConv } from '../api/convApi'
import AppIcon from '../../../shared/components/AppIcon.vue'
import UserProfile from '../../user/components/UserProfile.vue'

const props = defineProps<{ selectedId?: string }>()
const emit = defineEmits<{
  select: [id: string]
  create: []
  toggle: []
  removed: [id: string]
}>()
const sessions = useConvsStore()
const keyword = ref('')
const searchField = ref<HTMLInputElement>()
// 搜索仅做本地过滤，不触发接口请求，避免输入即重载会话列表。
const groups = computed(() => groupSessions(sessions.items.filter(item =>
  !keyword.value.trim() || item.title.toLowerCase().includes(keyword.value.trim().toLowerCase()))))
const menu = ref<string>()
const removing = ref<ConvSummary>()
const acting = ref(false)
const actionError = ref('')
const editing = ref<ConvSummary>()
const title = ref('')
const error = ref('')
const conflict = ref(false)
const saving = ref(false)
const field = ref<HTMLInputElement>()

function dismissMenu(event: MouseEvent) {
  if (!(event.target instanceof Element) || !event.target.closest('.row-more-wrap')) menu.value = undefined
}
function dismissMenuOnEscape(event: KeyboardEvent) { if (event.key === 'Escape') menu.value = undefined }
onMounted(() => {
  document.addEventListener('click', dismissMenu, true)
  document.addEventListener('keydown', dismissMenuOnEscape)
})
onBeforeUnmount(() => {
  document.removeEventListener('click', dismissMenu, true)
  document.removeEventListener('keydown', dismissMenuOnEscape)
})
function focusSearch() { searchField.value?.focus() }
defineExpose({ focusSearch })

function formatTime(value: string) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const today = new Date()
  if (date.toDateString() === today.toDateString()) {
    return date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
  }
  return `${date.getMonth() + 1} 月 ${date.getDate()} 日`
}
async function rename(row: ConvSummary) {
  menu.value = undefined
  editing.value = { ...row }
  title.value = row.title
  error.value = ''
  conflict.value = false
  await nextTick()
  field.value?.focus()
  field.value?.select()
}
async function save() {
  if (!editing.value || saving.value) return
  saving.value = true
  error.value = ''
  conflict.value = false
  try { await sessions.rename(editing.value.convId, title.value.trim(), editing.value.version); editing.value = undefined }
  catch (reason) { error.value = errorMessage(reason); conflict.value = reason instanceof ApiError && reason.code === 409 }
  finally { saving.value = false }
}
async function refreshTitle() {
  if (!editing.value) return
  saving.value = true
  error.value = ''
  try { editing.value.version = (await readConv(editing.value.convId)).version; conflict.value = false }
  catch (reason) { error.value = errorMessage(reason) }
  finally { saving.value = false }
}
async function archive(row: ConvSummary) {
  if (acting.value) return
  menu.value = undefined
  acting.value = true
  actionError.value = ''
  try { await sessions.archive(row.convId); emit('removed', row.convId) }
  catch (reason) { actionError.value = errorMessage(reason) }
  finally { acting.value = false }
}
function confirmDelete(row: ConvSummary) { menu.value = undefined; actionError.value = ''; removing.value = row }
async function remove() {
  if (!removing.value || acting.value) return
  acting.value = true
  actionError.value = ''
  try {
    const id = removing.value.convId
    await sessions.remove(id)
    removing.value = undefined
    emit('removed', id)
  } catch (reason) { actionError.value = errorMessage(reason) }
  finally { acting.value = false }
}
</script>

<template>
  <aside class="sidebar" aria-label="会话导航">
    <div class="brand">
      <div class="brand-mark"><AppIcon name="brand" :size="18" /></div>
      <div class="brand-text"><div class="brand-name">Squad</div><div class="brand-sub">业务助手工作台</div></div>
      <button type="button" class="icon-btn collapse" aria-label="折叠会话侧栏" @click="emit('toggle')"><AppIcon name="chev-right" :size="16" /></button>
    </div>
    <div class="side-actions">
      <button type="button" class="btn-new" @click="emit('create')"><AppIcon name="plus" :size="14" />新建会话</button>
    </div>
    <div class="search-box">
      <AppIcon name="search" :size="14" />
      <input ref="searchField" v-model="keyword" placeholder="搜索会话" aria-label="搜索会话">
    </div>
    <div class="conv-list">
      <template v-for="group in groups" :key="group.label">
        <div class="conv-group">{{ group.label }}</div>
        <div v-for="item in group.sessions" :key="item.convId" class="conv-item"
          :class="{ active: item.convId === props.selectedId }" @click="emit('select', item.convId)">
          <span class="conv-dot"></span>
          <div class="conv-body">
            <div class="conv-title" :title="item.title">{{ item.title }}</div>
            <div class="conv-meta">{{ item.agentDisplayName || '业务助手' }} · {{ formatTime(item.createdAt) }}</div>
          </div>
          <div class="row-more-wrap" @keydown.esc="menu = undefined">
            <button type="button" class="icon-btn row-more" :aria-label="`管理 ${item.title}`"
              :aria-expanded="menu === item.convId" :disabled="acting"
              @click.stop="menu = menu === item.convId ? undefined : item.convId"><AppIcon name="more" :size="14" /></button>
            <div v-if="menu === item.convId" class="action-menu" aria-label="对话操作" @click.stop>
              <button type="button" @click="rename(item)">重命名</button>
              <button type="button" @click="archive(item)">归档</button>
              <button type="button" class="danger" @click="confirmDelete(item)">删除</button>
            </div>
          </div>
        </div>
      </template>
      <p v-if="!sessions.items.length && !sessions.loading && !sessions.error" class="list-hint">还没有历史对话</p>
      <p v-if="groups.length === 0 && keyword.trim()" class="list-hint">没有匹配的会话</p>
      <p v-if="actionError && !removing" class="list-error" role="alert">{{ actionError }}</p>
      <p v-if="sessions.error" class="list-error" role="alert">{{ sessions.error }}<button type="button" @click="sessions.load()">重试</button></p>
      <button v-if="sessions.hasMore" class="load-more" type="button" :disabled="sessions.loading" @click="sessions.load(true)">加载更多</button>
      <p v-if="sessions.loading" class="list-hint" role="status">正在加载…</p>
    </div>
    <div class="side-foot"><UserProfile /></div>
  </aside>

  <Teleport to="body">
    <div v-if="removing" class="dialog-backdrop" @click.self="!acting && (removing = undefined)">
      <form role="dialog" aria-modal="true" aria-labelledby="delete-title" class="dialog-panel" @submit.prevent="remove" @keydown.esc="!acting && (removing = undefined)">
        <h2 id="delete-title">删除对话</h2>
        <div class="delete-description">确定删除「{{ removing.title }}」吗？删除后将从对话列表移除。</div>
        <p v-if="actionError" role="alert">{{ actionError }}</p>
        <div class="dialog-actions"><button type="button" :disabled="acting" @click="removing = undefined">取消</button><button class="danger-confirm" :disabled="acting">{{ acting ? '删除中…' : '删除' }}</button></div>
      </form>
    </div>
  </Teleport>
  <Teleport to="body">
    <div v-if="editing" class="dialog-backdrop" @click.self="!saving && (editing = undefined)">
      <form role="dialog" aria-modal="true" aria-labelledby="rename-title" class="dialog-panel" @submit.prevent="save" @keydown.esc="!saving && (editing = undefined)">
        <h2 id="rename-title">重命名会话</h2>
        <label>会话名称<input ref="field" v-model="title" maxlength="120" required /></label>
        <p v-if="error" role="alert">{{ error }}</p>
        <button v-if="conflict" type="button" :disabled="saving" class="refresh" @click="refreshTitle">刷新标题版本，保留输入</button>
        <div class="dialog-actions"><button type="button" :disabled="saving" @click="editing = undefined">取消</button><button class="primary" :disabled="saving || !title.trim()">{{ saving ? '保存中…' : '保存' }}</button></div>
      </form>
    </div>
  </Teleport>
</template>

<style scoped>
.sidebar {
  width: 252px;
  flex: none;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--ds-surface-subtle);
  border-right: 1px solid var(--ds-border);
}
.brand { height: 64px; flex: none; display: flex; align-items: center; gap: 10px; padding: 0 18px; }
.brand-mark { width: 30px; height: 30px; border-radius: var(--ds-radius-md); background: var(--ds-brand-gradient); display: grid; place-items: center; box-shadow: 0 3px 8px rgba(47, 75, 255, .26); color: #fff; }
.brand-text { flex: 1; min-width: 0; }
.brand-name { font-size: 15px; font-weight: 650; letter-spacing: .2px; }
.brand-sub { font-size: 11px; color: var(--ds-text-muted); margin-top: 1px; }
.icon-btn { width: 30px; height: 30px; display: grid; place-items: center; border: 0; border-radius: var(--ds-radius-sm); background: transparent; color: var(--ds-text-muted); }
.icon-btn:hover { background: var(--ds-surface-hover); color: var(--ds-text); }
.collapse { flex: none; }
.side-actions { flex: none; padding: 4px 14px 12px; }
.btn-new { width: 100%; height: 36px; display: flex; align-items: center; justify-content: center; gap: 7px; border: 0; border-radius: var(--ds-radius-md); background: var(--ds-primary); color: #fff; font-size: 13px; font-weight: 550; box-shadow: 0 2px 6px rgba(47, 75, 255, .20); }
.btn-new:hover { background: var(--ds-primary-hover); }
.search-box { flex: none; margin: 0 14px 10px; height: 32px; display: flex; align-items: center; gap: 8px; padding: 0 10px; border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-sm); background: var(--ds-surface); color: var(--ds-text-muted); }
.search-box input { border: 0; outline: 0; background: transparent; font-size: 12px; color: var(--ds-text); width: 100%; }
.search-box input::placeholder { color: var(--ds-text-muted); }
.conv-list { flex: 1; min-height: 0; overflow-y: auto; overscroll-behavior: contain; padding: 0 8px 12px; scrollbar-width: thin; }
.conv-list::-webkit-scrollbar { width: 8px; }
.conv-list::-webkit-scrollbar-thumb { background: var(--ds-scrollbar); border-radius: 8px; border: 2px solid transparent; background-clip: content-box; }
.conv-group { padding: 14px 10px 6px; font-size: 11px; font-weight: 550; color: var(--ds-text-muted); letter-spacing: .4px; }
.conv-item { position: relative; display: flex; align-items: flex-start; gap: 9px; padding: 9px 10px; border-radius: var(--ds-radius-md); cursor: pointer; }
.conv-item:hover { background: var(--ds-surface-hover); }
.conv-item.active { background: var(--ds-primary-soft); }
.conv-item.active .conv-title { color: var(--ds-primary); font-weight: 600; }
.conv-item.active::before { content: ""; position: absolute; left: 0; top: 10px; bottom: 10px; width: 3px; border-radius: 2px; background: var(--ds-primary); }
.conv-dot { width: 6px; height: 6px; border-radius: 50%; margin-top: 6px; flex: none; background: var(--ds-border-3); }
.conv-item.active .conv-dot { background: var(--ds-primary); }
.conv-body { min-width: 0; flex: 1; }
.conv-title { font-size: 12.5px; color: var(--ds-text-secondary); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.conv-meta { font-size: 11px; color: var(--ds-text-muted); margin-top: 3px; }
.row-more-wrap { position: relative; flex: none; }
.row-more { width: 22px; height: 22px; opacity: 0; }
.conv-item:hover .row-more, .row-more:focus-visible, .conv-item.active .row-more { opacity: 1; }
.action-menu { position: absolute; right: 0; top: 26px; z-index: 5; min-width: 110px; padding: 5px; background: var(--ds-surface); border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-md); box-shadow: var(--ds-shadow-pop); }
.action-menu button { display: block; width: 100%; padding: 7px 10px; border: 0; border-radius: var(--ds-radius-sm); text-align: left; background: transparent; color: var(--ds-text); font: inherit; font-size: 12px; }
.action-menu button:hover { background: var(--ds-surface-hover); }
.action-menu .danger { color: var(--ds-danger); }
.list-hint, .list-error { font-size: 12px; color: var(--ds-text-muted); margin: 16px 10px; }
.list-error { color: var(--ds-danger); }
.list-error button, .load-more { border: 0; background: transparent; color: var(--ds-primary); font-size: 12px; padding: 8px; }
.load-more { width: 100%; text-align: center; }
.side-foot { flex: none; border-top: 1px solid var(--ds-border); padding: 8px 10px; background: var(--ds-surface-subtle); }
.side-foot :deep(.profile-button) { min-height: 44px; border-radius: var(--ds-radius-md); padding: 6px 8px; gap: 9px; }
.side-foot :deep(.user-label strong) { font-size: 12.5px; font-weight: 550; }
.side-foot :deep(.user-label small) { font-size: 11px; color: var(--ds-text-muted); }
.side-foot :deep(.more) { display: none; }
.dialog-backdrop { position: fixed; inset: 0; z-index: 100; background: rgba(16, 24, 40, .32); display: grid; place-items: center; padding: 16px; }
.dialog-panel { width: 400px; max-width: 100%; background: var(--ds-surface); border-radius: var(--ds-radius-lg); padding: 24px; box-shadow: var(--ds-shadow-pop); }
.dialog-panel h2 { font-size: 17px; font-weight: 620; margin: 0 0 18px; }
.dialog-panel label { font-size: 13px; }
.dialog-panel input { display: block; width: 100%; margin-top: 8px; padding: 10px 12px; border-radius: var(--ds-radius-md); border: 1px solid var(--ds-border-3); font: inherit; color: var(--ds-text); }
.dialog-panel p { font-size: 13px; color: var(--ds-danger); }
.dialog-panel .refresh { border: 0; background: transparent; color: var(--ds-primary); font-size: 12px; padding: 8px 0; }
.dialog-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 22px; }
.dialog-actions button { border: 1px solid var(--ds-border-3); border-radius: var(--ds-radius-sm); padding: 8px 16px; background: var(--ds-surface); font-size: 13px; }
.dialog-actions .primary { color: #fff; background: var(--ds-primary); border-color: var(--ds-primary); }
.dialog-actions .danger-confirm { color: #fff; background: var(--ds-danger); border-color: var(--ds-danger); }
.delete-description { font-size: 13.5px; line-height: 1.7; color: var(--ds-text-secondary); overflow-wrap: anywhere; }
@media (hover: none) { .row-more { opacity: 1; } }
</style>
