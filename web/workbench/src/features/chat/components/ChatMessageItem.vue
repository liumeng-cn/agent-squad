<script setup lang="ts">
import SafeMarkdown from '../../../shared/components/SafeMarkdown.vue'
import ChatExecution from './ChatExecution.vue'
import ChatThinking from './ChatThinking.vue'
import ChatIcon from './ChatIcon.vue'
import type { ChatMessage } from '../model/chatTypes'
import { inputStatusDescriptions } from '../model/chatTypes'
defineProps<{ message: ChatMessage; now: number }>()
</script>

<template>
  <article :class="['message', message.role]">
    <div v-if="message.role === 'user'" class="user-bubble">{{ message.content }}<small v-if="message.inputStatus && message.inputStatus !== 'APPLIED'" class="input-state">{{ inputStatusDescriptions[message.inputStatus] }}</small></div>
    <template v-else>
      <div class="agent-head">
        <span class="agent-avatar"><ChatIcon name="sparkle" :size="14" /></span>
        <span class="agent-name">Squad</span>
      </div>
      <ChatExecution :message="message" :now="now" />
      <ChatThinking :message="message" />
      <div class="answer" aria-live="off" :aria-busy="message.status === 'RUNNING'">
        <SafeMarkdown v-if="message.content" :text="message.content" :streaming="message.status === 'RUNNING'" />
        <span v-else-if="message.status === 'RUNNING'" class="waiting">正在准备回复…</span>
      </div>
      <p v-if="message.error" class="error" role="status">{{ message.error }}</p>
    </template>
  </article>
</template>

<style scoped>
.message { margin-bottom: 32px; }
.user { display: flex; justify-content: flex-end; }
.user-bubble { max-width: 82%; padding: 11px 16px; border: 1px solid var(--accent-soft-2); border-radius: var(--radius-lg) var(--radius-lg) 5px var(--radius-lg); background: var(--accent-soft); color: var(--text); white-space: pre-wrap; overflow-wrap: anywhere; font-size: 14.5px; line-height: 1.7; }
.input-state { display: block; margin-top: 6px; color: var(--text-tertiary); font-size: 11px; }
.agent-head { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; }
.agent-avatar { display: grid; place-items: center; width: 26px; height: 26px; border-radius: var(--radius-sm); background: var(--accent-soft); color: var(--accent); }
.agent-name { color: var(--text-secondary); font-size: 12px; font-weight: 600; }
.answer { font-size: 15px; line-height: 1.8; color: var(--text); overflow-wrap: anywhere; }
.answer :deep(pre) { overflow-x: auto; }
.waiting { color: var(--text-tertiary); font-size: 13px; }
.error { padding: 10px 0; color: var(--danger); font-size: 13px; }
</style>
