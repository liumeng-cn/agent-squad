<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '../../../shared/components/AppIcon.vue'

withDefaults(defineProps<{ agentName: string; status: string; scrolled?: boolean }>(), { scrolled: false })
const emit = defineEmits<{ 'focus-search': []; 'toggle-sidebar': [] }>()
const copied = ref(false)
async function share() {
  try {
    await navigator.clipboard.writeText(window.location.href)
    copied.value = true
    setTimeout(() => { copied.value = false }, 1500)
  } catch { /* 剪贴板不可用时保持原状，不打断会话 */ }
}
</script>

<template>
  <header class="topbar" :class="{ 'is-scrolled': scrolled }">
    <slot name="navigation" />
    <div class="agent-head">
      <div class="agent-avatar"><AppIcon name="sparkle" :size="18" /></div>
      <div>
        <div class="agent-name">{{ agentName }}</div>
        <div class="agent-status"><span class="online-dot"></span>{{ status }}</div>
      </div>
    </div>
    <div class="top-actions">
      <span class="pill-quiet"><AppIcon name="db" :size="14" />企业知识空间</span>
      <button type="button" class="icon-btn" title="搜索会话" aria-label="搜索会话" @click="emit('focus-search')"><AppIcon name="history" :size="18" /></button>
      <button type="button" class="icon-btn" :title="copied ? '已复制' : '复制会话链接'" aria-label="复制会话链接" @click="share"><AppIcon name="share" :size="18" /></button>
      <button type="button" class="icon-btn" title="折叠会话侧栏" aria-label="折叠会话侧栏" @click="emit('toggle-sidebar')"><AppIcon name="more" :size="18" /></button>
    </div>
  </header>
</template>

<style scoped>
.topbar { height: 64px; flex: none; position: relative; z-index: 3; display: flex; align-items: center; gap: 12px; padding: 0 22px; border-bottom: 1px solid var(--ds-border); background: var(--ds-surface); transition: box-shadow .22s ease, border-color .22s ease; }
.topbar.is-scrolled { border-bottom-color: transparent; box-shadow: var(--ds-shadow-float); }
.agent-head { display: flex; align-items: center; gap: 11px; min-width: 0; flex: none; }
.agent-avatar { width: 34px; height: 34px; border-radius: var(--ds-radius-md); display: grid; place-items: center; background: var(--ds-avatar-gradient); color: var(--ds-primary); flex: none; }
.agent-name { font-size: 14px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.agent-status { display: flex; align-items: center; gap: 5px; margin-top: 3px; font-size: 11.5px; color: var(--ds-text-muted); white-space: nowrap; }
.online-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--ds-success); }
.top-actions { display: flex; align-items: center; gap: 4px; flex: none; margin-left: auto; }
.pill-quiet { height: 28px; padding: 0 10px; margin-right: 6px; display: inline-flex; align-items: center; gap: 6px; border: 1px solid var(--ds-border-2); border-radius: 999px; background: var(--ds-surface-subtle); color: var(--ds-text-secondary); font-size: 11.5px; }
.icon-btn { width: 30px; height: 30px; display: grid; place-items: center; border: 0; border-radius: var(--ds-radius-sm); background: transparent; color: var(--ds-text-muted); transition: background-color .18s ease, color .18s ease; }
.icon-btn:hover { background: var(--ds-surface-hover); color: var(--ds-text); }
@media (max-width: 767px) { .pill-quiet { display: none; } .topbar { padding: 0 14px; } }
</style>
