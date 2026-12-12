<script setup lang="ts">
import type { ChatInteraction } from '../model/chatTypes'

const props = defineProps<{
  interaction: ChatInteraction
  modelValue: string
  submitting: boolean
  disabled: boolean
  locked: boolean
  submitAnswer: (requestId: string, answer: string) => Promise<boolean>
}>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
function submit() {
  if (!props.disabled && !props.submitting && props.modelValue.trim()) {
    void props.submitAnswer(props.interaction.requestId, props.modelValue)
  }
}
</script>

<template>
  <form class="interaction-card" aria-label="待答问题" @submit.prevent="submit">
    <span class="interaction-label">需要你的回答</span>
    <p class="question">{{ interaction.question }}</p>
    <div v-if="interaction.options.length" class="options" role="group" aria-label="建议答案">
      <button v-for="(option, index) in interaction.options" :key="index" type="button"
        :aria-pressed="modelValue === option" :disabled="disabled || submitting || locked"
        @click="emit('update:modelValue', option)">{{ option }}</button>
    </div>
    <label :for="`answer-${interaction.requestId}`">你的回答</label>
    <textarea :id="`answer-${interaction.requestId}`" :value="modelValue" rows="2" maxlength="4000"
      placeholder="选择上方答案，或输入你的想法" :disabled="disabled || submitting || locked"
      @input="emit('update:modelValue', ($event.target as HTMLTextAreaElement).value)" />
    <div class="interaction-footer">
      <span>{{ locked ? '原答案已保留，可重试提交' : '提交后将继续本轮任务' }}</span>
      <button type="submit" :disabled="disabled || submitting || !modelValue.trim()">
        {{ submitting ? '提交中…' : locked ? '重试提交' : '提交回答' }}
      </button>
    </div>
  </form>
</template>

<style scoped>
.interaction-card { padding: 16px 18px; margin: 0 0 12px; border: 1px solid var(--accent-soft-2); border-radius: var(--radius-lg); background: var(--surface); box-shadow: var(--shadow-sm); }
.interaction-label { display: inline-flex; align-items: center; font-size: 11px; font-weight: 600; color: var(--accent); background: var(--accent-soft); border-radius: 999px; padding: 3px 10px; }
.question { white-space: pre-wrap; overflow-wrap: anywhere; margin: 12px 0 14px; font-size: 14px; font-weight: 550; line-height: 1.7; color: var(--text); }
.options { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 14px; }
.options button { padding: 7px 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface); color: var(--text-secondary); font: inherit; font-size: 12.5px; overflow-wrap: anywhere; }
.options button:hover:not(:disabled) { border-color: var(--accent); color: var(--accent); background: var(--accent-soft); }
.options button[aria-pressed="true"] { background: var(--accent-soft); border-color: var(--accent); color: var(--accent); }
.interaction-card label { display: block; font-size: 12px; margin-bottom: 6px; color: var(--text-tertiary); }
textarea { display: block; box-sizing: border-box; width: 100%; padding: 10px 12px; resize: vertical; border: 1px solid var(--border); border-radius: var(--radius-md); background: var(--surface); color: var(--text); font: inherit; line-height: 1.6; }
textarea:focus-visible { outline: 2px solid var(--accent); outline-offset: 1px; }
.interaction-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-top: 12px; }
.interaction-footer span { font-size: 12px; color: var(--text-tertiary); }
.interaction-footer button { flex-shrink: 0; padding: 8px 14px; border: 0; border-radius: var(--radius-sm); background: var(--accent); color: #fff; font: inherit; font-size: 12.5px; }
.interaction-footer button:hover:not(:disabled) { background: var(--accent-hover); }
button { cursor: pointer; }
button:disabled, textarea:disabled { opacity: .6; cursor: default; }
</style>
