<script setup lang="ts">
import { computed, ref } from 'vue'
import type { ChatMessage } from '../model/chatTypes'
import ChatIcon from './ChatIcon.vue'
const props = defineProps<{ message: ChatMessage }>()
const preference = ref<boolean>()
const expanded = computed(() => preference.value ?? props.message.status === 'RUNNING')
</script>

<template>
  <section v-if="message.thinkingBlocks?.length" class="thinking" aria-label="模型思考内容">
    <button class="heading" :aria-expanded="expanded" @click="preference = !expanded">
      <ChatIcon name="bulb" :size="15" />
      <span>模型思考</span>
      <span :class="['chevron', { expanded }]" aria-hidden="true"><ChatIcon name="chevron-down" :size="14" /></span>
    </button>
    <div v-if="expanded" class="thinking-content">
      <p v-for="block in message.thinkingBlocks" :key="block.modelCallId">{{ block.content }}</p>
    </div>
  </section>
</template>

<style scoped>
.thinking { margin: 0 0 16px; border: 1px solid var(--border-subtle); border-radius: var(--radius-md); background: var(--surface-subtle); overflow: hidden; color: var(--text-secondary); font-size: 12.5px; }
.heading { display: flex; align-items: center; gap: 8px; width: 100%; min-height: 36px; padding: 8px 12px; border: 0; background: none; color: inherit; font: inherit; line-height: 20px; text-align: left; cursor: pointer; }
.heading:hover { background: var(--surface-hover); }
.heading > svg { color: var(--text-tertiary); }
.chevron { display: inline-flex; align-items: center; justify-content: center; width: 16px; height: 16px; flex: 0 0 16px; margin-left: auto; color: var(--text-tertiary); transition: transform .16s ease; }
.chevron.expanded { transform: rotate(180deg); }
.thinking-content { margin: 0 12px 12px 12px; padding-left: 14px; border-left: 2px solid var(--accent-soft-2); line-height: 1.8; overflow-wrap: anywhere; white-space: pre-wrap; }
p { margin: 0; }
p + p { padding-top: 12px; }
@media (prefers-reduced-motion: reduce) { .chevron { transition: none; } }
</style>
