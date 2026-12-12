<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import ChatIcon from './ChatIcon.vue'
const props = defineProps<{ modelValue?: string; busy: boolean; stopping: boolean; disabled: boolean; sendMessage: (text: string) => Promise<boolean> }>()
const emit = defineEmits<{ stop: []; 'update:modelValue': [value: string] }>()
const submitting = ref(false)
const localDraft = ref('')
const draft = computed({ get: () => props.modelValue ?? localDraft.value, set: value => { localDraft.value = value; emit('update:modelValue', value) } })
const input = ref<HTMLTextAreaElement>()
function resize() {
  if (!input.value) return
  input.value.style.height = 'auto'
  input.value.style.height = `${Math.min(input.value.scrollHeight, 180)}px`
}
async function submit() {
  if (!draft.value.trim() || submitting.value || props.disabled || props.stopping) return
  submitting.value = true
  const sent = draft.value
  try {
    if (await props.sendMessage(sent) && draft.value === sent) draft.value = ''
  } finally { submitting.value = false }
  await nextTick()
  resize()
  input.value?.focus()
}
function keydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
    event.preventDefault()
    void submit()
  }
}
</script>

<template>
  <form class="composer" @submit.prevent="submit()">
    <textarea ref="input" v-model="draft" aria-label="输入消息" placeholder="有问题，尽管问"
      rows="1" maxlength="20000" @input="resize" @keydown="keydown($event)" />
    <div class="composer-footer">
      <span>{{ stopping ? '正在停止，已生成内容会保留' : busy ? '运行中发送，将作为补充要求' : 'Enter 发送 · Shift + Enter 换行' }}</span>
      <div class="composer-actions">
        <button v-if="busy" type="button" aria-label="停止执行" :disabled="stopping" @click="emit('stop')"><ChatIcon name="stop" :size="16" /></button>
        <button type="submit" :aria-label="busy ? '补充要求' : '发送消息'" :disabled="disabled || stopping || submitting || !draft.trim()">
          <ChatIcon name="send" :size="18" />
        </button>
      </div>
    </div>
  </form>
</template>

<style scoped>
.composer { display: flex; flex-direction: column; padding: 12px 14px 10px; min-height: 116px; border: 1px solid var(--border); border-radius: var(--radius-lg); background: var(--surface); box-shadow: var(--shadow-sm); transition: border-color .18s, box-shadow .18s; }
.composer:focus-within { border-color: var(--accent-soft-2); box-shadow: 0 0 0 3px var(--accent-soft); }
textarea { display: block; width: 100%; flex: 1; resize: none; border: 0; outline: 0; background: transparent; font: inherit; font-size: 14px; line-height: 1.6; max-height: 180px; color: var(--text); }
textarea::placeholder { color: var(--text-placeholder); }
.composer-footer { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; margin-top: 10px; }
.composer-actions { display: flex; align-items: center; gap: 8px; margin-left: auto; flex-shrink: 0; }
.composer-footer span { font-size: 11.5px; color: var(--text-tertiary); line-height: 1.4; padding-bottom: 7px; }
button { display: inline-flex; align-items: center; justify-content: center; padding: 0; width: 32px; height: 32px; flex-shrink: 0; border: 0; border-radius: 9px; background: var(--accent); color: #fff; cursor: pointer; transition: background .16s; }
button:hover:not(:disabled) { background: var(--accent-hover); }
button:disabled { background: var(--border); color: var(--text-tertiary); cursor: default; }
</style>
