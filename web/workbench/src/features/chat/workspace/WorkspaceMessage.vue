<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '../../../shared/components/AppIcon.vue'
import SafeMarkdown from '../../../shared/components/SafeMarkdown.vue'
import type { ChatMessage, ChatStatus } from '../model/chatTypes'
import { inputStatusDescriptions } from '../model/chatTypes'

const props = defineProps<{ message: ChatMessage; now: number; agentName: string }>()
const labels: Record<ChatStatus, string> = {
  RUNNING: '执行中', COMPLETED: '已完成', FAILED: '失败', WAITING: '等待交互', INTERRUPTED: '已中断',
}
// undefined 表示用户尚未操作；运行中的过程自动展开，完成后收起。
const thinkPreference = ref<boolean>()
const execPreference = ref<boolean>()
const thinkingExpanded = computed(() => thinkPreference.value ?? props.message.status === 'RUNNING')
const execExpanded = computed(() => execPreference.value ?? props.message.status === 'RUNNING')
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
      <div class="bubble-user">{{ message.content }}<small v-if="message.inputStatus && message.inputStatus !== 'APPLIED'" class="input-state">{{ inputStatusDescriptions[message.inputStatus] }}</small></div>
    </div>
    <template v-else>
      <div class="msg-avatar"><AppIcon name="sparkle" :size="14" /></div>
      <div class="msg-body">
        <div class="agent-caption"><b>{{ agentName }}</b><span>{{ clock(message.startedAt) }}</span></div>

        <div v-if="message.thinkingBlocks?.length" :class="['card', { open: thinkingExpanded }]">
          <button class="card-head" :aria-expanded="thinkingExpanded" @click="thinkPreference = !thinkingExpanded">
            <span class="lead"><AppIcon name="bulb" :size="14" /></span>
            <span class="card-title">思考过程</span>
            <span class="card-hint">用时 {{ duration }} 秒</span>
            <AppIcon name="chev-down" :size="14" class="chev" />
          </button>
          <div class="card-content"><div class="think-text"><p v-for="block in message.thinkingBlocks" :key="block.modelCallId">{{ block.content }}</p></div></div>
        </div>

        <div v-if="message.activities.length" :class="['card', { open: execExpanded }]">
          <button class="card-head" :aria-expanded="execExpanded" @click="execPreference = !execExpanded">
            <span class="lead"><AppIcon name="clock" :size="14" /></span>
            <span class="card-title">执行过程</span>
            <span class="card-hint">{{ execHint }}</span>
            <AppIcon name="chev-down" :size="14" class="chev" />
          </button>
          <div class="card-content">
            <ul class="steps">
              <li v-for="activity in message.activities" :key="activity.id">
                <span class="step-ic"><AppIcon name="check" :size="10" /></span>
                <span class="step-title">{{ activity.title }}</span>
                <span class="step-tag">{{ activity.kind }}</span>
                <span class="step-time">{{ stepTime(activity.startedAt, activity.finishedAt) }}</span>
              </li>
            </ul>
          </div>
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
.bubble-user { background: var(--ds-primary-soft); border: 1px solid var(--ds-primary-border); color: var(--ds-text); border-radius: var(--ds-radius-lg) var(--ds-radius-lg) 5px var(--ds-radius-lg); padding: 11px 15px; font-size: 13.5px; line-height: 1.7; max-width: 520px; box-shadow: var(--ds-shadow-float); white-space: pre-wrap; overflow-wrap: anywhere; transition: box-shadow .2s ease; }
.bubble-user:hover { box-shadow: var(--ds-shadow-lift); }
.input-state { display: block; margin-top: 6px; color: var(--ds-text-muted); font-size: 11px; }
.msg-avatar { width: 28px; height: 28px; border-radius: var(--ds-radius-md); flex: none; margin-top: 2px; display: grid; place-items: center; background: var(--ds-avatar-gradient); color: var(--ds-primary); }
.agent-caption { font-size: 11.5px; color: var(--ds-text-muted); margin-bottom: 7px; display: flex; align-items: center; gap: 8px; }
.agent-caption b { color: var(--ds-text-secondary); font-weight: 600; font-size: 12px; }
.card { background: var(--ds-surface); border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-card); overflow: hidden; margin: 12px 0 0; transition: box-shadow .2s ease; }
.card:hover { box-shadow: var(--ds-shadow-float); }
.card-head { display: flex; align-items: center; gap: 9px; width: 100%; padding: 10px 13px; border: 0; background: transparent; color: var(--ds-text-secondary); font-size: 12.5px; text-align: left; }
.card-head:hover { background: var(--ds-surface-subtle); }
.card-head .lead { color: var(--ds-text-muted); display: grid; place-items: center; }
.card-title { flex: 1; font-weight: 550; color: var(--ds-text); }
.card-hint { font-size: 11.5px; color: var(--ds-text-muted); font-weight: 400; }
.chev { transition: transform .2s; color: var(--ds-text-muted); }
.card.open .chev { transform: rotate(180deg); }
.card-content { display: none; padding: 2px 14px 14px 34px; }
.card.open .card-content { display: block; }
.think-text { font-size: 12.5px; line-height: 1.75; color: var(--ds-text-secondary); border-left: 2px solid var(--ds-primary-border); padding: 2px 0 2px 12px; white-space: pre-wrap; overflow-wrap: anywhere; }
.think-text p { margin: 0; }
.think-text p + p { padding-top: 10px; }
.steps { list-style: none; margin: 0; padding: 0; }
.steps li { position: relative; display: flex; align-items: flex-start; gap: 9px; padding: 8px 0; font-size: 12.5px; color: var(--ds-text-secondary); }
.steps li:not(:last-child)::before { content: ""; position: absolute; left: 7px; top: 22px; bottom: -8px; width: 1px; background: var(--ds-border-2); }
.step-ic { width: 15px; height: 15px; border-radius: 50%; flex: none; margin-top: 2px; display: grid; place-items: center; background: var(--ds-success-soft); color: var(--ds-success); }
.step-title { overflow-wrap: anywhere; }
.step-time { margin-left: auto; color: var(--ds-text-muted); font-size: 11px; font-family: var(--ds-mono); }
.step-tag { font-size: 10.5px; padding: 1px 6px; border-radius: 4px; background: var(--ds-surface-subtle); color: var(--ds-text-muted); border: 1px solid var(--ds-border); }
.prose { font-size: 13.5px; line-height: 1.78; color: var(--ds-text-body); margin-top: 14px; }
.prose :deep(.answer-markdown) { font-size: 13.5px; line-height: 1.78; color: var(--ds-text-body); }
.prose :deep(.answer-markdown h2) { font-size: 16px; }
.prose :deep(.answer-markdown h3) { font-size: 15px; }
.prose :deep(.answer-markdown h4), .prose :deep(.answer-markdown h5) { font-size: 13.5px; font-weight: 650; }
.waiting { color: var(--ds-text-muted); font-size: 12.5px; }
.cite-row { display: flex; flex-wrap: wrap; gap: 7px; margin-top: 12px; }
.cite { display: inline-flex; align-items: center; gap: 5px; font-size: 11.5px; color: var(--ds-primary); background: var(--ds-surface); border: 1px solid var(--ds-primary-border); border-radius: var(--ds-radius-sm); padding: 4px 9px; }
.error { padding: 10px 0; color: var(--ds-danger); font-size: 13px; }
@media (prefers-reduced-motion: reduce) { .msg { animation: none; } .chev, .bubble-user, .card { transition: none; } }
</style>
