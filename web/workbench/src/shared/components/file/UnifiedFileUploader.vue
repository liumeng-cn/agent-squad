<script setup lang="ts">
import { computed, ref } from 'vue'
import { allowedExtensions, extensionOf, type FilePolicy } from '../../model/filePolicy'

/**
 * 统一文件上传承接控件
 *
 * 提供选文件（回形针按钮）、剪贴板粘贴与拖拽三条入口；按钮 Tooltip 动态展示企业
 * 允许格式 / 大小 / 数量上限，达上限自动置灰。本身不持有附件状态，选中文件交由上层校验与上传。
 */
const props = withDefaults(defineProps<{
  /** 文件上传能力是否开启，关闭时粘贴 / 拖拽入口全部静默失效 */
  enabled: boolean
  /** 整体禁用（发送锁等） */
  disabled?: boolean
  /** 是否已达单条消息附件数量上限 */
  reachLimit?: boolean
  /** bootstrap 下发的 MIME 白名单，优先于策略扩展名 */
  accept?: string[] | null
  policy?: FilePolicy | null
}>(), { disabled: false, reachLimit: false, accept: null, policy: null })

const emit = defineEmits<{ pick: [files: File[]] }>()

const input = ref<HTMLInputElement>()
const dragging = ref(false)
let dragDepth = 0

const acceptAttr = computed(() => {
  if (props.accept?.length) {
    return props.accept.join(',')
  }
  const extensions = allowedExtensions(props.policy)
  return extensions.length ? extensions.map(extension => `.${extension}`).join(',') : undefined
})

const hint = computed(() => {
  if (props.reachLimit) {
    return '已达单条消息附件上限'
  }
  const global = props.policy?.global
  const parts: string[] = []
  const extensions = allowedExtensions(props.policy)
  if (extensions.length) {
    parts.push(`支持格式：${extensions.join(' / ')}`)
  }
  if (global?.maxFileSizeBytes) {
    parts.push(`单文件 ≤ ${Math.round(global.maxFileSizeBytes / 1024 / 1024)}MB`)
  }
  if (global?.maxFilesPerMessage) {
    parts.push(`最多 ${global.maxFilesPerMessage} 个`)
  }
  if (global?.maxTotalSizeBytes) {
    parts.push(`总大小 ≤ ${Math.round(global.maxTotalSizeBytes / 1024 / 1024)}MB`)
  }
  return parts.join('；') || '添加附件'
})

function openPicker() {
  if (!props.enabled || props.disabled || props.reachLimit) {
    return
  }
  input.value?.click()
}

function onChange() {
  const files = Array.from(input.value?.files ?? [])
  if (input.value) {
    input.value.value = ''
  }
  if (files.length) {
    emit('pick', files)
  }
}

/** 按 MIME 推断粘贴图片扩展名，无法推断时回退 png。 */
function mimeExtension(mimeType: string): string {
  const matched = /^image\/([\w+-]+)$/.exec(mimeType)
  if (!matched) {
    return 'png'
  }
  const normalized = matched[1].replace('+', '').toLowerCase()
  return normalized === 'jpeg' ? 'jpg' : normalized
}

/** 粘贴图片补全可读文件名，如「粘贴图片-20261214-153000.png」。 */
function namedPasteImage(file: File, index: number): File {
  const extension = extensionOf(file.name) || mimeExtension(file.type)
  if (file.name && !/^image/i.test(file.name)) {
    return file
  }
  const now = new Date()
  const pad = (value: number) => String(value).padStart(2, '0')
  const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}` +
    `-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
  return new File([file], `粘贴图片-${stamp}${index > 0 ? `-${index + 1}` : ''}.${extension}`, { type: file.type })
}

function onPaste(event: ClipboardEvent) {
  if (!props.enabled) {
    return
  }
  const data = event.clipboardData
  const files = Array.from(data?.files ?? [])
  if (!files.length) {
    return
  }
  const text = data?.getData('text') ?? ''
  // 混合剪贴板：文本正常入框，图片同时转附件；纯文件粘贴阻止默认行为避免乱码入框。
  if (!text.trim()) {
    event.preventDefault()
  }
  emit('pick', files.map((file, index) => (file.type.startsWith('image/') ? namedPasteImage(file, index) : file)))
}

function onDragEnter(event: DragEvent) {
  if (!props.enabled || !event.dataTransfer?.types.includes('Files')) {
    return
  }
  dragDepth += 1
  dragging.value = true
}

function onDragLeave() {
  dragDepth = Math.max(0, dragDepth - 1)
  if (!dragDepth) {
    dragging.value = false
  }
}

function onDrop(event: DragEvent) {
  dragDepth = 0
  dragging.value = false
  if (!props.enabled) {
    return
  }
  const files = Array.from(event.dataTransfer?.files ?? [])
  if (files.length) {
    emit('pick', files)
  }
}
</script>

<template>
  <div
    class="ufu"
    @paste="onPaste"
    @dragenter.prevent="onDragEnter"
    @dragover.prevent
    @dragleave="onDragLeave"
    @drop.prevent="onDrop"
  >
    <input ref="input" type="file" hidden multiple :accept="acceptAttr" @change="onChange" />
    <slot :pick="openPicker" :reach-limit="reachLimit" :hint="hint" />
    <div v-if="dragging && enabled" class="ufu-overlay">
      <span class="ufu-overlay-text">松开鼠标添加附件</span>
    </div>
  </div>
</template>

<style scoped>
.ufu { position: relative; }
.ufu-overlay { position: absolute; inset: 0; z-index: 20; display: grid; place-items: center; border: 2px dashed var(--ds-primary); border-radius: var(--ds-radius-lg); background: color-mix(in srgb, var(--ds-primary-soft) 78%, transparent); pointer-events: none; }
.ufu-overlay-text { font-size: 13px; font-weight: 600; color: var(--ds-primary); background: var(--ds-surface); border-radius: 999px; padding: 8px 18px; box-shadow: var(--ds-shadow-float); }
</style>
