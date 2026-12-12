<script setup lang="ts">
import type { ChatSession } from '../model/chatTypes'
import { computed, watch } from 'vue'
import { useChat } from '../composables/useChat'
import { useAuthStore } from '../../auth/stores/auth'
import ChatComposer from './ChatComposer.vue'
import ChatMessageList from './ChatMessageList.vue'
import ChatInteractionCard from './ChatInteractionCard.vue'
const props = defineProps<{
  convId?: string
  initialSnapshot?: ChatSession
}>()
const emit = defineEmits<{
  created: [convId: string]
}>()
const auth = useAuthStore()
const chat = useChat(auth.user!.userId, props.convId, {
  onCreated: id => emit('created', id),
})
const { messages, busy, inputs, error, connected, stopping, unresolvedInput, canResume, waiting, send, stop, resume, draft, scrollTop } = chat
const { interactions, answer, answering, answerDrafts, saveAnswerDraft, pendingAnswer } = chat
watch(() => props.initialSnapshot, snapshot => { if (snapshot) chat.apply(snapshot) }, { immediate: true })
const empty = computed(() => !messages.value.length)
const suggestions = ['你能帮我做什么？', '帮我梳理一个业务流程', '查询知识库中的制度条款']
</script>
<template>
  <section class="conversation-panel" :class="{ 'empty-conversation': empty }" aria-label="当前对话">
    <ChatMessageList v-if="!empty" :messages="messages" :initial-scroll-top="scrollTop" @scroll-position="scrollTop = $event" />
    <div v-if="empty" class="welcome">
      <div class="welcome-hero"><img src="/brand/squad-hero.svg" width="64" height="64" alt="" /></div>
      <h1>你好，{{ auth.user?.effectiveDisplayName }}</h1>
      <p>从一个问题开始，一起把事情做好</p>
      <div class="suggestions">
        <button v-for="item in suggestions" :key="item" type="button" @click="chat.saveDraft(item)">{{ item }}</button>
      </div>
    </div>
    <footer class="composer-area">
      <ChatInteractionCard v-for="interaction in interactions" :key="interaction.requestId"
        :interaction="interaction" :model-value="pendingAnswer?.requestId === interaction.requestId ? pendingAnswer.answer : answerDrafts[interaction.requestId] || ''"
        :submitting="answering" :disabled="busy || !waiting || Boolean(pendingAnswer && pendingAnswer.requestId !== interaction.requestId)"
        :locked="pendingAnswer?.requestId === interaction.requestId" :submit-answer="answer"
        @update:model-value="saveAnswerDraft(interaction.requestId, $event)" />
      <p v-if="convId && !connected" class="connection" role="status">正在连接会话，恢复执行状态…</p>
      <p v-for="input in inputs" :key="input.id" class="input-status">补充：{{ input.content }} · {{ input.label }}</p>
      <p v-if="canResume" class="connection">本轮已停止，可直接发送新消息 <button class="resume-turn" type="button" @click="resume">继续本轮</button></p>
      <p v-if="waiting && !interactions.length" class="connection">正在等待交互状态更新；若持续未出现问题，请刷新会话核对。</p>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <ChatComposer :model-value="draft" :busy="busy" :stopping="stopping" :disabled="unresolvedInput || waiting || Boolean(pendingAnswer)" :send-message="send" @update:model-value="chat.saveDraft" @stop="stop" />
    </footer>
  </section>
</template>
<style scoped>
.conversation-panel { position: relative; display: flex; flex-direction: column; flex: 1; min-height: 0; min-width: 0; }
.composer-area { width: 100%; max-width: 820px; padding: 12px 28px calc(20px + env(safe-area-inset-bottom)); margin: 0 auto; flex-shrink: 0; background: var(--surface); }
.connection, .input-status { font-size: 12px; color: var(--text-secondary); margin: 7px 0; }
.error { font-size: 13px; color: var(--danger); }
.resume-turn { margin-left: 8px; padding: 4px 10px; border: 1px solid var(--border); border-radius: 999px; background: var(--surface); color: var(--text-secondary); font: inherit; font-size: 12px; }
.resume-turn:hover { border-color: var(--accent); color: var(--accent); }
.welcome { text-align: center; max-width: 820px; width: 100%; margin: 0 auto; padding: 0 24px 32px; }
.welcome-hero { display: grid; place-items: center; width: 88px; height: 88px; margin: 0 auto 20px; border-radius: var(--radius-xl); background: var(--accent-soft); }
.welcome-hero img { object-fit: contain; }
.welcome h1 { font-size: 26px; font-weight: 600; line-height: 1.4; margin: 0 0 8px; overflow-wrap: anywhere; }
.welcome p { font-size: 13.5px; color: var(--text-tertiary); margin: 0 0 22px; }
.suggestions { display: flex; flex-wrap: wrap; justify-content: center; gap: 8px; }
.suggestions button { padding: 7px 14px; border: 1px solid var(--border); border-radius: 999px; background: var(--surface); color: var(--text-secondary); font: inherit; font-size: 12.5px; transition: border-color .16s, color .16s, background .16s; }
.suggestions button:hover { border-color: var(--accent); color: var(--accent); background: var(--accent-soft); }
.empty-conversation { padding-top: clamp(48px, 18vh, 200px); justify-content: flex-start; overflow: auto; }
.empty-conversation .composer-area { margin: 0 auto; }
.composer-area :deep(.composer-footer span) { color: var(--text-tertiary); }
@media(max-width:767px){.composer-area{padding:10px 16px calc(16px + env(safe-area-inset-bottom))}.welcome h1{font-size:23px}.empty-conversation{padding-top:clamp(38px,14vh,120px)}}
</style>
