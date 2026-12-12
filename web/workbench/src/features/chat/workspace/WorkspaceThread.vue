<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import AppIcon from '../../../shared/components/AppIcon.vue'
import WorkspaceMessage from './WorkspaceMessage.vue'
import { presentMessages } from '../model/messagePresentation'
import type { ChatAnswer, ChatInteraction, ChatMessage } from '../model/chatTypes'

const props = defineProps<{
  messages: ChatMessage[]
  now: number
  agentName: string
  interactions: ChatInteraction[]
  answerDrafts: Record<string, string>
  pendingAnswer?: ChatAnswer
  answering: boolean
  answerDisabled: boolean
  submitAnswer: (requestId: string, answer: string) => Promise<boolean>
  initialScrollTop?: number
}>()
const emit = defineEmits<{ scrollPosition: [value: number]; scrollState: [value: boolean]; updateAnswerDraft: [requestId: string, value: string] }>()
const visibleMessages = computed(() => presentMessages(props.messages))
const viewport = ref<HTMLElement>()
const content = ref<HTMLElement>()
const following = ref(true)
let observer: ResizeObserver | undefined
let scrolledState = false

function scroll() {
  const el = viewport.value
  if (!el) return
  emit('scrollPosition', el.scrollTop)
  following.value = el.scrollHeight - el.scrollTop - el.clientHeight < 90
  // 顶栏与输入区仅在「离开顶部」时浮起，按状态变化上报，避免滚动事件高频触发上层渲染。
  const scrolled = el.scrollTop > 4
  if (scrolled !== scrolledState) { scrolledState = scrolled; emit('scrollState', scrolled) }
}
function toLatest() {
  following.value = true
  if (viewport.value) viewport.value.scrollTop = viewport.value.scrollHeight
}
function follow() { if (following.value) toLatest() }
watch(() => props.messages.length, async count => {
  if (count === 0) following.value = true
  await nextTick()
  follow()
})
onMounted(async () => {
  await nextTick()
  if (props.initialScrollTop && viewport.value) {
    following.value = false
    viewport.value.scrollTop = props.initialScrollTop
    scroll()
  }
  observer = new ResizeObserver(follow)
  if (content.value) observer.observe(content.value)
})
onBeforeUnmount(() => observer?.disconnect())

const dayLabel = computed(() => {
  const first = visibleMessages.value[0]
  if (!first) return ''
  const date = new Date(first.startedAt)
  if (Number.isNaN(date.getTime())) return ''
  const time = date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
  return date.toDateString() === new Date().toDateString() ? `今天 ${time}` : `${date.getMonth() + 1} 月 ${date.getDate()} 日 ${time}`
})
function draftOf(interaction: ChatInteraction) {
  return props.pendingAnswer?.requestId === interaction.requestId
    ? props.pendingAnswer.answer
    : props.answerDrafts[interaction.requestId] || ''
}
function locked(interaction: ChatInteraction) { return props.pendingAnswer?.requestId === interaction.requestId }
function disabled(interaction: ChatInteraction) {
  return props.answerDisabled || Boolean(props.pendingAnswer && props.pendingAnswer.requestId !== interaction.requestId)
}
function choose(requestId: string, option: string) { emit('updateAnswerDraft', requestId, option) }
function submit(interaction: ChatInteraction) {
  if (!disabled(interaction) && !props.answering && draftOf(interaction).trim()) {
    void props.submitAnswer(interaction.requestId, draftOf(interaction))
  }
}
</script>

<template>
  <section ref="viewport" class="thread" aria-label="当前对话" @scroll="scroll">
    <div ref="content" class="thread-inner">
      <div v-if="dayLabel" class="date-sep"><span>{{ dayLabel }}</span></div>
      <WorkspaceMessage v-for="message in visibleMessages" :key="message.id" :message="message" :now="now" :agent-name="agentName" />
      <div v-for="interaction in interactions" :key="interaction.requestId" class="card ask-card">
        <span class="ask-label"><AppIcon name="info" :size="14" />需要你确认</span>
        <div class="ask-q">{{ interaction.question }}</div>
        <div class="ask-desc">{{ locked(interaction) ? '原答案已保留，可重试提交' : '提交后将继续本轮任务' }}</div>
        <form class="ask-options" @submit.prevent="submit(interaction)">
          <button v-for="(option, index) in interaction.options" :key="index" type="button" class="opt"
            :class="{ primary: draftOf(interaction) === option }" :aria-pressed="draftOf(interaction) === option"
            :disabled="disabled(interaction) || answering || locked(interaction)" @click="choose(interaction.requestId, option)">{{ option }}</button>
          <button type="submit" class="opt primary" :disabled="disabled(interaction) || answering || !draftOf(interaction).trim()">
            {{ answering ? '提交中…' : locked(interaction) ? '重试提交' : '提交回答' }}
          </button>
        </form>
      </div>
    </div>
    <button :class="['scroll-bottom', { hidden: following }]" title="回到底部" aria-label="回到底部" @click="toLatest">
      <AppIcon name="arrow-down" :size="18" />
    </button>
  </section>
</template>

<style scoped>
.thread { position: relative; flex: 1; min-height: 0; overflow-y: auto; background: var(--ds-bg); overflow-anchor: none; overscroll-behavior: contain; scrollbar-width: thin; }
.thread::-webkit-scrollbar { width: 8px; }
.thread::-webkit-scrollbar-thumb { background: var(--ds-scrollbar); border-radius: 8px; border: 2px solid transparent; background-clip: content-box; }
.thread-inner { max-width: 760px; margin: 0 auto; padding: 26px 28px 34px; }
.date-sep { display: flex; align-items: center; justify-content: center; margin: 2px 0 26px; }
.date-sep span { font-size: 11px; color: var(--ds-text-muted); background: var(--ds-surface-subtle); border: 1px solid var(--ds-border); padding: 4px 12px; border-radius: 999px; }
.card { background: var(--ds-surface); border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-card); overflow: hidden; margin: 12px 0 0; transition: box-shadow .2s ease, border-color .2s ease; }
.card:hover { box-shadow: var(--ds-shadow-float); }
.ask-card { border-color: var(--ds-primary-border); background: linear-gradient(180deg, #fbfcff, var(--ds-surface)); padding: 15px; margin-top: 16px; box-shadow: none; }
.ask-label { display: inline-flex; align-items: center; gap: 6px; font-size: 11px; font-weight: 600; color: var(--ds-primary); background: var(--ds-primary-soft); border-radius: 999px; padding: 3px 10px; margin-bottom: 10px; }
.ask-q { font-size: 13.5px; font-weight: 550; margin-bottom: 4px; overflow-wrap: anywhere; white-space: pre-wrap; }
.ask-desc { font-size: 12px; color: var(--ds-text-muted); margin-bottom: 14px; }
.ask-options { display: flex; flex-wrap: wrap; gap: 8px; }
.opt { border: 1px solid var(--ds-border-2); background: var(--ds-surface); color: var(--ds-text-secondary); font-size: 12.5px; padding: 7px 14px; border-radius: var(--ds-radius-sm); }
.opt:hover:not(:disabled) { border-color: var(--ds-primary); color: var(--ds-primary); background: var(--ds-primary-soft); }
.opt.primary { border-color: var(--ds-primary); background: var(--ds-primary); color: #fff; }
.scroll-bottom { position: absolute; right: 26px; bottom: 20px; width: 34px; height: 34px; border-radius: 50%; display: grid; place-items: center; border: 1px solid var(--ds-border-2); background: var(--ds-surface); color: var(--ds-text-secondary); box-shadow: var(--ds-shadow-float); transition: opacity .2s ease, transform .2s ease, box-shadow .2s ease; }
.scroll-bottom:hover { transform: translateY(-2px); box-shadow: var(--ds-shadow-lift); }
.scroll-bottom.hidden { opacity: 0; transform: translateY(6px); pointer-events: none; }
@media (max-width: 600px) { .thread-inner { padding: 22px 18px 28px; } .scroll-bottom { right: 16px; } }
</style>
