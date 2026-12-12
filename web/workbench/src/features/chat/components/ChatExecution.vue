<script setup lang="ts">
import { computed, ref } from 'vue'
import type { ChatMessage, ChatStatus } from '../model/chatTypes'
import ChatIcon from './ChatIcon.vue'
const props = defineProps<{ message: ChatMessage; now: number }>()
// undefined 表示用户尚未操作；自动展开运行中的过程，完成后收起。
const preference = ref<boolean>()
const hasActivities = computed(() => props.message.activities.length > 0)
const expanded = computed(() => preference.value ?? props.message.status === 'RUNNING')
const labels: Record<ChatStatus, string> = {
  RUNNING: '执行中', COMPLETED: '已完成', FAILED: '失败', WAITING: '等待交互', INTERRUPTED: '已中断',
}
const duration = computed(() => {
  const end = props.message.status === 'RUNNING' ? props.now : props.message.finishedAt
  return end == null ? '—' : Math.max(0, (end - props.message.startedAt) / 1000).toFixed(1)
})
const current = computed(() => [...props.message.activities].reverse().find(item => item.status === 'RUNNING'))
</script>

<template>
  <section class="execution" aria-label="执行过程">
    <button class="summary" :disabled="!hasActivities" :aria-expanded="hasActivities ? expanded : undefined" @click="preference = !expanded">
      <span :class="['indicator', { running: message.status === 'RUNNING' }]" />
      <span class="status">{{ message.status === 'RUNNING' ? (current?.title || '正在处理') : labels[message.status] }}</span>
      <span class="duration">{{ duration }} 秒</span>
      <span v-if="hasActivities" :class="['chevron', { expanded }]" aria-hidden="true"><ChatIcon name="chevron-down" :size="14" /></span>
    </button>
    <div v-if="expanded && hasActivities" class="activities">
      <div v-for="activity in message.activities" :key="activity.id" class="activity">
        <span :class="['activity-dot', activity.status.toLowerCase()]" />
        <span class="title">{{ activity.title }}</span>
        <span class="state">{{ labels[activity.status] }}</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.execution { margin: 8px 0 16px; border: 1px solid var(--border-subtle); border-radius: var(--radius-md); background: var(--surface-subtle); overflow: hidden; color: var(--text-secondary); font-size: 12.5px; }
.summary { display: flex; align-items: center; gap: 8px; width: 100%; min-height: 36px; line-height: 20px; padding: 8px 12px; background: none; border: 0; color: inherit; font: inherit; text-align: left; cursor: pointer; }
.summary:hover:not(:disabled) { background: var(--surface-hover); }
.summary:disabled { cursor: default; }
.status { font-weight: 550; color: var(--text); }
.indicator, .activity-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--text-tertiary); flex-shrink: 0; }
.running { background: var(--accent); animation: pulse 1.3s ease-in-out infinite; }
.duration { color: var(--text-tertiary); margin-left: auto; font-variant-numeric: tabular-nums; }
.chevron { display: inline-flex; align-items: center; justify-content: center; width: 16px; height: 16px; flex: 0 0 16px; margin-left: 2px; color: var(--text-tertiary); transition: transform .16s ease; }
.chevron.expanded { transform: rotate(180deg); }
.activities { margin: 0 12px 10px 18px; padding-left: 16px; border-left: 1px solid var(--border); }
.activity { display: flex; align-items: center; line-height: 20px; gap: 10px; min-height: 30px; }
.title { overflow-wrap: anywhere; }
.state { margin-left: auto; color: var(--text-tertiary); white-space: nowrap; font-size: 11.5px; }
.completed { background: var(--success); }
.failed { background: var(--danger); }
@keyframes pulse { 50% { opacity: .3; } }
@media (prefers-reduced-motion: reduce) { .running { animation: none; } .chevron { transition: none; } }
</style>
