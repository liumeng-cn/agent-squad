<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import AppIcon from '../../../shared/components/AppIcon.vue'
import SafeMarkdown from '../../../shared/components/SafeMarkdown.vue'
import UnifiedAttachmentList from '../../../shared/components/file/UnifiedAttachmentList.vue'
import type { ChatMessage, ChatStatus } from '../model/chatTypes'
import { inputStatusDescriptions } from '../model/chatTypes'

const props = defineProps<{ message: ChatMessage; now: number; agentName: string; imagePreview?: boolean }>()
const labels: Record<ChatStatus, string> = {
  RUNNING: '执行中', COMPLETED: '已完成', FAILED: '失败', WAITING: '等待交互', INTERRUPTED: '已中断',
}
// 完成后停留一小段时间再自动收起，避免与回答呈现抢在同一帧造成突兀塌陷。
const AUTO_COLLAPSE_DELAY = 1200
const reducedMotion = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches
const collapseDelay = reducedMotion ? 0 : AUTO_COLLAPSE_DELAY

// undefined 表示用户尚未操作；运行中的过程自动展开，完成后稍作停留再平滑收起。
const thinkPreference = ref<boolean>()
const execPreference = ref<boolean>()
const thinkingHovered = ref(false)
const execHovered = ref(false)
const autoSettled = ref(props.message.status !== 'RUNNING')
let collapseTimer: ReturnType<typeof setTimeout> | undefined

const thinkingExpanded = computed(() => thinkPreference.value ?? (props.message.status === 'RUNNING' || !autoSettled.value))
const execExpanded = computed(() => execPreference.value ?? (props.message.status === 'RUNNING' || !autoSettled.value))

function clearCollapseTimer() {
    if (collapseTimer !== undefined) {
        clearTimeout(collapseTimer)
        collapseTimer = undefined
    }
}
// 悬停或用户手动点选过的过程不再被自动收起打断。
function scheduleCollapse() {
    clearCollapseTimer()
    if (props.message.status === 'RUNNING' || autoSettled.value) return
    if (thinkingHovered.value || execHovered.value) return
    collapseTimer = setTimeout(() => {
        collapseTimer = undefined
        if (props.message.status === 'RUNNING' || thinkingHovered.value || execHovered.value) return
        autoSettled.value = true
    }, collapseDelay)
}
watch(() => props.message.status, (status, previous) => {
    if (status === 'RUNNING') {
        clearCollapseTimer()
        autoSettled.value = false
    } else if (previous === 'RUNNING') {
        scheduleCollapse()
    }
})
watch([thinkingHovered, execHovered], () => {
    if (!thinkingHovered.value && !execHovered.value) scheduleCollapse()
})
onBeforeUnmount(clearCollapseTimer)

// 手动点选只接管本卡片偏好，不打断另一张卡片的自动收起时序。
function toggleThink() {
    thinkPreference.value = !thinkingExpanded.value
}
function toggleExec() {
    execPreference.value = !execExpanded.value
}
const duration = computed(() => {
  const end = props.message.status === 'RUNNING' ? props.now : props.message.finishedAt
  return end == null ? '—' : Math.max(0, (end - props.message.startedAt) / 1000).toFixed(1)
})
const execHint = computed(() => props.message.status === 'RUNNING' ? labels.RUNNING : `${props.message.activities.length} 步已完成`)
const citations = computed(() => props.message.activities.filter(item => item.kind === 'CONTEXT'))
function clock(value: number) {
  return new Date(value).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
}
function stepTime(startedAt: number, finishedAt?: number) {
  const end = finishedAt ?? (props.message.status === 'RUNNING' ? props.now : undefined)
  return end == null ? '—' : `${Math.max(0, (end - startedAt) / 1000).toFixed(1)}s`
}
</script>

<template>
  <div :class="['msg', message.role === 'user' ? 'msg-user' : '']">
    <div v-if="message.role === 'user'" class="msg-body">
      <div class="bubble-user">
        <p v-if="message.content" class="bubble-text">{{ message.content }}</p>
        <UnifiedAttachmentList v-if="message.attachments?.length" mode="readonly"
          :attachments="message.attachments" :preview-enabled="imagePreview !== false" />
        <small v-if="message.sending" class="input-state">正在发送，等待确认…</small>
        <small v-else-if="message.inputStatus && message.inputStatus !== 'APPLIED'" class="input-state">{{ inputStatusDescriptions[message.inputStatus] }}</small>
      </div>
    </div>
    <template v-else>
      <div class="msg-avatar"><img src="/brand/squad-icon.svg?v=2" alt="Squad" width="28" height="28" /></div>
      <div class="msg-body">
        <div class="agent-caption"><b>{{ agentName }}</b><span>{{ clock(message.startedAt) }}</span></div>

        <div v-if="message.thinkingBlocks?.length" :class="['card', { open: thinkingExpanded }]"
             @mouseenter="thinkingHovered = true" @mouseleave="thinkingHovered = false">
          <button class="card-head" :aria-expanded="thinkingExpanded" @click="toggleThink()">
            <span class="lead"><AppIcon name="bulb" :size="14" /></span>
            <span class="card-title">思考过程</span>
            <span class="card-hint">用时 {{ duration }} 秒</span>
            <AppIcon name="chev-down" :size="14" class="chev" />
          </button>
          <div class="card-content"><div class="card-content-inner"><div class="card-content-body">
            <div class="think-text"><p v-for="block in message.thinkingBlocks" :key="block.modelCallId">{{ block.content }}</p></div>
          </div></div></div>
        </div>

        <div v-if="message.activities.length" :class="['card', { open: execExpanded }]"
             @mouseenter="execHovered = true" @mouseleave="execHovered = false">
          <button class="card-head" :aria-expanded="execExpanded" @click="toggleExec()">
            <span class="lead"><AppIcon name="clock" :size="14" /></span>
            <span class="card-title">执行过程</span>
            <span class="card-hint">{{ execHint }}</span>
            <AppIcon name="chev-down" :size="14" class="chev" />
          </button>
          <div class="card-content"><div class="card-content-inner"><div class="card-content-body">
            <ul class="steps">
              <li v-for="activity in message.activities" :key="activity.id">
                <span class="step-ic"><AppIcon name="check" :size="10" /></span>
                <span class="step-title">{{ activity.title }}</span>
                <span class="step-tag">{{ activity.kind }}</span>
                <span class="step-time">{{ stepTime(activity.startedAt, activity.finishedAt) }}</span>
              </li>
            </ul>
          </div></div></div>
        </div>

        <div class="prose" aria-live="off" :aria-busy="message.status === 'RUNNING'">
          <SafeMarkdown v-if="message.content" :text="message.content" :streaming="message.status === 'RUNNING'" />
          <span v-else-if="message.status === 'RUNNING'" class="waiting">正在准备回复…</span>
        </div>
        <div v-if="citations.length" class="cite-row">
          <span v-for="item in citations" :key="item.id" class="cite"><AppIcon name="file" :size="14" />{{ item.title }}</span>
        </div>
        <p v-if="message.error" class="error" role="status">{{ message.error }}</p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.msg { display: flex; gap: 12px; margin-bottom: 26px; animation: msg-rise .3s ease both; }
@keyframes msg-rise { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: none; } }
.msg-user { justify-content: flex-end; }
.msg-body { min-width: 0; max-width: 100%; }
.bubble-user { background: var(--ds-primary-soft); border: 1px solid var(--ds-primary-border); color: var(--ds-text); border-radius: var(--ds-radius-lg) var(--ds-radius-lg) 5px var(--ds-radius-lg); padding: 11px 15px; font-size: 14.5px; line-height: 1.7; max-width: 520px; box-shadow: var(--ds-shadow-float); transition: box-shadow .2s ease; }
.bubble-user:hover { box-shadow: var(--ds-shadow-lift); }
.bubble-text { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
.input-state { display: block; margin-top: 6px; color: var(--ds-text-muted); font-size: 12px; }
.msg-avatar { width: 28px; height: 28px; flex: none; margin-top: 2px; display: grid; place-items: center; }
.msg-avatar img { width: 100%; height: 100%; display: block; filter: drop-shadow(0 2px 5px rgba(15, 23, 42, .08)); }
.agent-caption { font-size: 12.5px; color: var(--ds-text-muted); margin-bottom: 7px; display: flex; align-items: center; gap: 8px; }
.agent-caption b { color: var(--ds-text-secondary); font-weight: 600; font-size: 13px; }
.card { background: var(--ds-surface); border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-card); overflow: hidden; margin: 12px 0 0; transition: box-shadow .2s ease; }
.card:hover { box-shadow: var(--ds-shadow-float); }
.card-head { display: flex; align-items: center; gap: 9px; width: 100%; padding: 10px 13px; border: 0; background: transparent; color: var(--ds-text-secondary); font-size: 13.5px; text-align: left; }
.card-head:hover { background: var(--ds-surface-subtle); }
.card-head .lead { color: var(--ds-text-muted); display: grid; place-items: center; }
.card-title { flex: 1; font-weight: 550; color: var(--ds-text); }
.card-hint { font-size: 12.5px; color: var(--ds-text-muted); font-weight: 400; }
.chev { transition: transform .42s cubic-bezier(.22, 1, .36, 1); color: var(--ds-text-muted); }
.card.open .chev { transform: rotate(180deg); }
/* 用 grid 行高插值做高度折叠，避免 display 切换让下方回答瞬间上移 */
.card-content { display: grid; grid-template-rows: 0fr; transition: grid-template-rows .42s cubic-bezier(.22, 1, .36, 1); }
.card.open .card-content { grid-template-rows: 1fr; }
.card-content-inner { min-height: 0; overflow: hidden; }
.card-content-body { padding: 2px 14px 14px 34px; opacity: 0; transform: translateY(-6px); transition: opacity .26s ease, transform .42s cubic-bezier(.22, 1, .36, 1); }
.card.open .card-content-body { opacity: 1; transform: none; }
.think-text { font-size: 13.5px; line-height: 1.75; color: var(--ds-text-secondary); border-left: 2px solid var(--ds-primary-border); padding: 2px 0 2px 12px; white-space: pre-wrap; overflow-wrap: anywhere; }
.think-text p { margin: 0; }
.think-text p + p { padding-top: 10px; }
.steps { list-style: none; margin: 0; padding: 0; }
.steps li { position: relative; display: flex; align-items: flex-start; gap: 9px; padding: 8px 0; font-size: 13.5px; color: var(--ds-text-secondary); }
.steps li:not(:last-child)::before { content: ""; position: absolute; left: 7px; top: 22px; bottom: -8px; width: 1px; background: var(--ds-border-2); }
.step-ic { width: 15px; height: 15px; border-radius: 50%; flex: none; margin-top: 2px; display: grid; place-items: center; background: var(--ds-success-soft); color: var(--ds-success); }
.step-title { overflow-wrap: anywhere; }
.step-time { margin-left: auto; color: var(--ds-text-muted); font-size: 12px; font-family: var(--ds-mono); }
.step-tag { font-size: 11.5px; padding: 1px 6px; border-radius: 4px; background: var(--ds-surface-subtle); color: var(--ds-text-muted); border: 1px solid var(--ds-border); }
.prose { font-size: 14.5px; line-height: 1.78; color: var(--ds-text-body); margin-top: 14px; }
.prose :deep(.answer-markdown) { font-size: 14.5px; line-height: 1.78; color: var(--ds-text-body); }
.prose :deep(.answer-markdown h2) { font-size: 17px; }
.prose :deep(.answer-markdown h3) { font-size: 16px; }
.prose :deep(.answer-markdown h4), .prose :deep(.answer-markdown h5) { font-size: 14.5px; font-weight: 650; }
.prose :deep(.answer-markdown pre), .prose :deep(.answer-markdown table) { font-size: 14.5px; }
.waiting { color: var(--ds-text-muted); font-size: 13.5px; }
.cite-row { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 12px; }
.cite { display: inline-flex; align-items: center; gap: 5px; font-size: 12.5px; color: var(--ds-primary); background: var(--ds-surface); border: 1px solid var(--ds-primary-border); border-radius: var(--ds-radius-sm); padding: 4px 9px; }
.error { padding: 10px 0; color: var(--ds-danger); font-size: 14px; }
@media (prefers-reduced-motion: reduce) { .msg { animation: none; } .chev, .bubble-user, .card, .card-content, .card-content-body { transition: none; } }
</style>
