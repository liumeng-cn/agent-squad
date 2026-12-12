<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { presentMessages } from '../model/messagePresentation'
import ChatMessageItem from './ChatMessageItem.vue'
import ChatIcon from './ChatIcon.vue'
import type { ChatMessage } from '../model/chatTypes'
const props = defineProps<{ messages: ChatMessage[]; initialScrollTop?: number }>()
const visibleMessages = computed(() => presentMessages(props.messages))
const emit = defineEmits<{ scrollPosition: [value: number] }>()
const viewport = ref<HTMLElement>()
const content = ref<HTMLElement>()
const following = ref(true)
const now = ref(Date.now())
let observer: ResizeObserver | undefined
let timer: ReturnType<typeof setInterval> | undefined
function scroll() {
  const el = viewport.value
  if (el) emit('scrollPosition', el.scrollTop)
  if (el) following.value = el.scrollHeight - el.scrollTop - el.clientHeight < 90
}
function toLatest() {
  following.value = true
  const el = viewport.value
  if (el) el.scrollTop = el.scrollHeight
}
function follow() {
  if (following.value) toLatest()
}
watch(() => props.messages.length, async count => {
  if (count === 0) following.value = true
  await nextTick()
  follow()
})
watch(() => props.messages.some(message => message.status === 'RUNNING'), running => {
  if (timer) clearInterval(timer)
  timer = undefined
  now.value = Date.now()
  if (running) timer = setInterval(() => { now.value = Date.now() }, 100)
}, { immediate: true })
onMounted(async () => {
  await nextTick()
  if (props.initialScrollTop && viewport.value) {
    following.value = false
    viewport.value.scrollTop = props.initialScrollTop
  }
  observer = new ResizeObserver(follow)
  if (content.value) observer.observe(content.value)
})
onBeforeUnmount(() => { if (timer) clearInterval(timer); observer?.disconnect() })
</script>

<template>
  <div ref="viewport" class="viewport" @scroll="scroll">
    <div ref="content" class="content">
      <ChatMessageItem v-for="message in visibleMessages" :key="message.id" :message="message" :now="now" />
    </div>
  </div>
  <button v-if="!following" class="latest" aria-label="回到最新消息" @click="toLatest">
    <ChatIcon name="arrow-down" :size="18" />
  </button>
</template>

<style scoped>
.viewport { flex: 1; min-height: 0; overflow-y: auto; overflow-anchor: none; scrollbar-width: thin; }
.content { max-width: 820px; margin: 0 auto; padding: 28px 28px 10px; }
.latest { display: inline-flex; align-items: center; justify-content: center; padding: 0; color: var(--text-secondary); position: absolute; bottom: 164px; left: calc(50% - 18px); border: 1px solid var(--border); background: var(--surface); border-radius: 50%; width: 36px; height: 36px; box-shadow: var(--shadow-sm); cursor: pointer; }
.latest:hover { color: var(--accent); border-color: var(--accent-soft-2); }
@media (max-width: 600px) { .content { padding: 24px 18px 10px; } }
</style>
