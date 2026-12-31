<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useChat } from '../composables/useChat'
import { useAuthStore } from '../../auth/stores/auth'
import type { ChatSession, WorkspaceBootstrap } from '../model/chatTypes'
import WorkspaceThread from './WorkspaceThread.vue'
import WorkspaceWelcome from './WorkspaceWelcome.vue'
import WorkspaceComposer from './WorkspaceComposer.vue'

const props = defineProps<{ convId?: string; initialSnapshot?: ChatSession; agentName: string; bootstrap?: WorkspaceBootstrap | null }>()
const emit = defineEmits<{ created: [convId: string] }>()
const auth = useAuthStore()
const chat = useChat(auth.user!.userId, props.convId, { onCreated: id => emit('created', id) })
const { messages, busy, error, connected, stopping, sending, unresolvedInput, canResume, waiting, send, stop, resume, draft, scrollTop } = chat
const { occupied, occupiedHint, preferSteer, dismissOccupied, steerOccupied, retryUnresolved } = chat
const { interactions, answer, answering, answerDrafts, saveAnswerDraft, pendingAnswer } = chat
watch(() => props.initialSnapshot, snapshot => { if (snapshot) chat.apply(snapshot) }, { immediate: true })

const empty = computed(() => !messages.value.length)
const suggestions = ['你能帮我做什么？', '帮我梳理一个业务流程', '查询知识库中的制度条款']
// 文件上传能力：bootstrap 未加载或失败时按未开启降级，保证单一路径下纯文本聊天不受影响。
const fileUploadEnabled = computed(() => props.bootstrap?.fileUpload?.enabled === true)
const imagePreviewEnabled = computed(() => props.bootstrap?.uiFeatures?.imagePreview !== false)
// 运行中的消息需要持续刷新计时，供执行过程与步骤耗时显示。
const now = ref(Date.now())
let timer: ReturnType<typeof setInterval> | undefined
watch(() => messages.value.some(message => message.status === 'RUNNING'), running => {
  if (timer) clearInterval(timer)
  timer = undefined
  now.value = Date.now()
  if (running) timer = setInterval(() => { now.value = Date.now() }, 100)
}, { immediate: true })
onBeforeUnmount(() => { if (timer) clearInterval(timer) })
</script>

<template>
  <div class="workspace-panel">
    <WorkspaceThread v-if="!empty" :messages="messages" :now="now" :agent-name="agentName"
      :interactions="interactions" :answer-drafts="answerDrafts" :pending-answer="pendingAnswer"
      :answering="answering" :answer-disabled="busy || !waiting" :submit-answer="answer"
      :initial-scroll-top="scrollTop" :image-preview="imagePreviewEnabled"
      @scroll-position="scrollTop = $event"
      @update-answer-draft="saveAnswerDraft" />
    <WorkspaceWelcome v-else :suggestions="suggestions" @pick="chat.saveDraft" />
    <div class="status-area">
      <p v-if="convId && !connected" class="status-line" role="status">正在连接会话，恢复执行状态…</p>
      <p v-if="sending" class="status-line" role="status">正在提交消息，内容已先展示在会话中…</p>
      <p v-if="canResume" class="status-line">本轮已停止，可直接发送新消息 <button type="button" class="resume" @click="resume">继续本轮</button></p>
      <p v-if="occupied" class="status-line occupied" role="status">
        {{ occupiedHint }}
        <button type="button" class="resume" @click="steerOccupied">使用补充要求</button>
        <button type="button" class="resume" @click="dismissOccupied">稍后重试</button>
      </p>
      <p v-if="preferSteer" class="status-line">已切换为补充要求，输入内容后将补充到当前轮次。</p>
      <p v-if="waiting && !interactions.length" class="status-line">正在等待交互状态更新；若持续未出现问题，请刷新会话核对。</p>
      <p v-if="error" class="status-error" role="alert">
        {{ error }}
        <button v-if="unresolvedInput" type="button" class="resume" :disabled="sending" @click="retryUnresolved">重试</button>
      </p>
    </div>
    <WorkspaceComposer :model-value="draft" :busy="busy" :stopping="stopping" :occupied="occupied"
      :disabled="waiting || Boolean(pendingAnswer)" :send-message="send"
      :file-upload-enabled="fileUploadEnabled" :file-upload="bootstrap?.fileUpload ?? null"
      :ui-features="bootstrap?.uiFeatures ?? null"
      @update:model-value="chat.saveDraft" @stop="stop" />
  </div>
</template>

<style scoped>
.workspace-panel { flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; background: var(--ds-bg); }
.status-area { flex: none; max-width: 960px; width: 100%; margin: 0 auto; padding: 0 28px; background: var(--ds-bg); }
.status-line { font-size: 13px; color: var(--ds-text-secondary); margin: 6px 0; }
.status-line.occupied { color: var(--ds-warning, var(--ds-primary)); }
.status-error { font-size: 14px; color: var(--ds-danger); margin: 6px 0; }
.resume { margin-left: 8px; padding: 4px 10px; border: 1px solid var(--ds-border-2); border-radius: 999px; background: var(--ds-surface); color: var(--ds-text-secondary); font: inherit; font-size: 13px; }
.resume:hover { border-color: var(--ds-primary); color: var(--ds-primary); }
</style>
