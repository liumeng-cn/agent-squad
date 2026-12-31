<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref } from 'vue'
import AppIcon from '../../../shared/components/AppIcon.vue'
import UnifiedFileUploader from '../../../shared/components/file/UnifiedFileUploader.vue'
import UnifiedAttachmentList from '../../../shared/components/file/UnifiedAttachmentList.vue'
import { useFileUploadPolicy } from '../../../shared/components/file/useFileUploadPolicy'
import type { UiFeature } from '../../../shared/model/filePolicy'
import type { WorkspaceFileUpload } from '../model/chatTypes'

const props = defineProps<{
  modelValue?: string
  busy: boolean
  stopping: boolean
  occupied: boolean
  disabled: boolean
  sendMessage: (text: string, fileIds?: string[]) => Promise<boolean>
  /** 文件上传能力是否开启，关闭时隐藏上传入口并忽略粘贴 / 拖拽 */
  fileUploadEnabled: boolean
  /** 工作台初始化下发的文件上传契约 */
  fileUpload?: WorkspaceFileUpload | null
  /** 企业界面能力配置 */
  uiFeatures?: UiFeature | null
}>()
const emit = defineEmits<{ stop: []; 'update:modelValue': [value: string] }>()
const MAX_LENGTH = 20000
const submitting = ref(false)
const localDraft = ref('')
const input = ref<HTMLTextAreaElement>()
const draft = computed({
  get: () => props.modelValue ?? localDraft.value,
  set: value => { localDraft.value = value; emit('update:modelValue', value) },
})

const policy = computed(() => props.fileUpload?.policy ?? null)
const uploads = useFileUploadPolicy(policy)
const attachments = computed(() => uploads.attachments.value)
const readyFiles = computed(() => uploads.readyFiles.value)
const lockSend = computed(() => uploads.lockSend.value)
const reachLimit = computed(() => uploads.reachLimit.value)

onBeforeUnmount(() => uploads.dispose())

const hint = computed(() => {
  if (props.occupied) {
    return '会话正被占用，请稍后重试或使用补充要求'
  }
  if (props.stopping) {
    return '正在停止，已生成内容会保留'
  }
  if (submitting.value) {
    return '正在发送，消息已加入会话…'
  }
  if (lockSend.value) {
    return '有附件正在上传或上传失败，请先处理再发送'
  }
  if (props.busy) {
    return '运行中发送，将作为补充要求'
  }
  return 'Enter 发送 · Shift + Enter 换行'
})

function resize() {
  if (!input.value) return
  input.value.style.height = 'auto'
  input.value.style.height = `${Math.min(input.value.scrollHeight, 140)}px`
}

async function submit() {
  const fileIds = readyFiles.value
  const hasText = Boolean(draft.value.trim())
  if ((!hasText && !fileIds.length) || submitting.value || props.disabled || props.stopping
    || props.occupied || lockSend.value) return
  submitting.value = true
  const sent = draft.value
  const sentFiles = [...fileIds]
  try {
    if (await props.sendMessage(sent.trim(), sentFiles)) {
      if (draft.value === sent) {
        draft.value = ''
      }
      // 文件已随消息绑定到会话，只回收本地预览，不调删除接口。
      uploads.clear({ keepUploaded: true })
    }
  } finally {
    submitting.value = false
  }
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
  <footer class="composer-wrap">
    <UnifiedFileUploader
      v-slot="{ pick, reachLimit: slotReachLimit, hint: pickHint }"
      class="composer-uploader"
      :enabled="fileUploadEnabled && uiFeatures?.imageUploadEntry !== false"
      :disabled="disabled || submitting"
      :reach-limit="reachLimit"
      :accept="fileUpload?.accept"
      :policy="fileUpload?.policy"
      @pick="uploads.addFiles"
    >
      <form class="composer" @submit.prevent="submit()">
        <!-- 上：附件条 -->
        <div v-if="attachments.length" class="composer-attachments">
          <UnifiedAttachmentList
            mode="editable"
            :attachments="attachments"
            @remove="uploads.remove"
            @retry="uploads.retry"
          />
        </div>

        <!-- 中：文本域 -->
        <textarea ref="input" v-model="draft" aria-label="输入消息" placeholder="输入你的问题，Enter 发送，Shift + Enter 换行"
          rows="1" :maxlength="MAX_LENGTH" @input="resize" @keydown="keydown($event)"></textarea>

        <!-- 下：工具栏 -->
        <div class="composer-bar">
          <div
            v-if="fileUploadEnabled && uiFeatures?.imageUploadEntry !== false"
            class="attach-wrap"
          >
            <button
              type="button"
              :class="['icon-btn', 'attach-btn', { 'is-dim': slotReachLimit || disabled }]"
              :disabled="slotReachLimit || disabled"
              aria-label="添加附件"
              @click="pick()"
            ><AppIcon name="paperclip" :size="18" /></button>
            <span class="attach-tooltip" role="tooltip">
              {{ slotReachLimit ? '已达单条消息附件上限' : pickHint }}
            </span>
          </div>
          <span class="model-tag"><AppIcon name="sparkle" :size="14" />{{ busy ? '执行中' : '智能模式' }}</span>
          <span class="hint">{{ hint }}</span>
          <span class="spacer"></span>
          <span class="char-count">{{ draft.length }} / {{ MAX_LENGTH }}</span>
          <button v-if="busy" type="button" class="btn-send stop" aria-label="停止执行" :disabled="stopping" @click="emit('stop')">
            <AppIcon name="stop" :size="18" />
          </button>
          <button type="submit" :class="['btn-send', { 'is-sending': submitting }]" :aria-label="busy ? '补充要求' : '发送消息'"
            :disabled="disabled || stopping || submitting || occupied || lockSend || (!draft.trim() && !readyFiles.length)">
            <AppIcon name="send" :size="18" />
          </button>
        </div>
      </form>
    </UnifiedFileUploader>
    <div class="composer-note">回答由 AI 生成，请结合业务实际核对；依据来源随回答一并标注</div>
  </footer>
</template>

<style scoped>
.composer-wrap { position: relative; flex: none; padding: 10px 22px 14px; background: var(--ds-bg); }
/* 顶部渐隐让对话内容从输入区下方滑过，输入框作为浮层压在内容之上。 */
.composer-wrap::before { content: ""; position: absolute; left: 0; right: 0; top: -20px; height: 20px; background: linear-gradient(180deg, transparent, var(--ds-bg)); pointer-events: none; }
.composer-uploader { max-width: 960px; margin: 0 auto; }
.composer { position: relative; border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-lg); background: var(--ds-surface); box-shadow: var(--ds-shadow-float); transition: box-shadow .22s ease, border-color .22s ease, transform .22s ease; }
.composer:hover { box-shadow: var(--ds-shadow-lift); }
.composer:focus-within { border-color: var(--ds-primary-border); box-shadow: var(--ds-focus), var(--ds-shadow-lift); }
.composer-attachments { padding: 11px 15px 0; }
.composer textarea { display: block; width: 100%; border: 0; outline: 0; resize: none; background: transparent; color: var(--ds-text); font-size: 14.5px; line-height: 1.6; padding: 13px 15px 4px; min-height: 46px; max-height: 140px; }
.composer textarea::placeholder { color: var(--ds-text-muted); }
.composer-bar { display: flex; align-items: center; gap: 6px; padding: 6px 9px 9px; }
.composer-bar .spacer { flex: 1; }
.icon-btn { width: 30px; height: 30px; display: grid; place-items: center; border-radius: var(--ds-radius-sm); color: var(--ds-text-muted); border: 0; background: transparent; padding: 0; }
.attach-wrap { position: relative; display: inline-flex; }
.attach-btn { cursor: pointer; transition: background-color .16s ease, color .16s ease; }
.attach-btn:hover:not(:disabled) { background: var(--ds-surface-hover, #eef1f6); color: var(--ds-text); }
.attach-btn.is-dim { opacity: .42; cursor: not-allowed; }
.attach-tooltip { position: absolute; left: 0; bottom: calc(100% + 8px); z-index: 40; padding: 6px 10px; border-radius: 6px; background: #1f2937; color: #f9fafb; font-size: 13px; line-height: 1.4; white-space: nowrap; box-shadow: 0 4px 12px rgba(15, 23, 42, .22); pointer-events: none; opacity: 0; transform: translateY(4px); transition: opacity .15s ease, transform .15s ease; }
.attach-wrap:hover .attach-tooltip, .attach-wrap:focus-within .attach-tooltip { opacity: 1; transform: translateY(0); }
.model-tag { display: inline-flex; align-items: center; gap: 5px; font-size: 12.5px; color: var(--ds-text-muted); border: 1px solid var(--ds-border); background: var(--ds-surface-subtle); border-radius: 999px; padding: 4px 10px; }
.hint { font-size: 12px; color: var(--ds-text-muted); }
.char-count { font-size: 12px; color: var(--ds-text-muted); margin-right: 4px; font-family: var(--ds-mono); }
.btn-send { position: relative; width: 32px; height: 32px; border-radius: var(--ds-radius-md); border: 0; background: var(--ds-primary); color: #fff; display: grid; place-items: center; box-shadow: 0 2px 6px rgba(47, 75, 255, .24); transition: background-color .18s ease, transform .18s ease, box-shadow .18s ease; }
.btn-send.is-sending svg { opacity: 0; }
.btn-send.is-sending::after { content: ""; position: absolute; width: 15px; height: 15px; border: 2px solid rgba(255, 255, 255, .4); border-top-color: #fff; border-radius: 50%; animation: send-spin .7s linear infinite; }
@keyframes send-spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .btn-send.is-sending::after { animation-duration: 2s; } }
.btn-send:hover:not(:disabled) { background: var(--ds-primary-hover); transform: translateY(-1px); box-shadow: 0 5px 12px rgba(47, 75, 255, .30); }
.btn-send:disabled { background: var(--ds-primary-disabled); box-shadow: none; }
.btn-send.stop { background: var(--ds-danger); }
.composer-note { max-width: 760px; margin: 8px auto 0; text-align: center; font-size: 12px; color: var(--ds-text-muted); }
@media (max-width: 767px) { .composer-wrap { padding: 10px 14px 12px; } .hint { display: none; } }
</style>
