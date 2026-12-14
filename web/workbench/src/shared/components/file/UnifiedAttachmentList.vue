<script lang="ts">
import type { AttachmentStatus } from './useFileUploadPolicy'

export interface AttachmentView {
  key?: string
  fileId?: string
  fileName: string
  mimeType?: string | null
  sizeBytes?: number | null
  previewUrl?: string | null
  downloadUrl?: string | null
  status?: AttachmentStatus
  progress?: number
  objectUrl?: string
  reason?: string
}
</script>

<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '../AppIcon.vue'
import UnifiedFilePreviewer, { type PreviewInput } from './UnifiedFilePreviewer.vue'
import { formatSize } from '../../model/filePolicy'
import { downloadUrl } from '../../api/fileApi'

/**
 * 统一附件列表
 *
 * 输入区（editable）与消息流（readonly）共用：输入区区分上传中 / 就绪 / 失败三态并支持
 * 移除与重试；消息区按图片网格或文件卡片展示，支持预览与下载，加载失败展示已过期占位。
 */

const props = withDefaults(defineProps<{
  mode: 'editable' | 'readonly'
  attachments: AttachmentView[]
  /** readonly 模式下是否允许点击图片预览，对应企业界面能力 imagePreview */
  previewEnabled?: boolean
}>(), { previewEnabled: true })

const emit = defineEmits<{ remove: [key: string]; retry: [key: string] }>()

const previewer = ref<InstanceType<typeof UnifiedFilePreviewer>>()
/** 已确认加载失败的只读附件下标，展示灰态过期占位。 */
const expired = ref(new Set<number>())

const images = computed(() =>
  props.attachments.filter(item => item.mimeType?.startsWith('image/') || Boolean(item.objectUrl)),
)
const others = computed(() =>
  props.attachments.filter(item => !(item.mimeType?.startsWith('image/') || Boolean(item.objectUrl))),
)

function isImage(item: AttachmentView): boolean {
  return Boolean(item.mimeType?.startsWith('image/') || item.objectUrl)
}

function previewInput(item: AttachmentView): PreviewInput {
  const src = props.mode === 'editable' ? item.objectUrl ?? '' : item.previewUrl ?? ''
  return {
    fileName: item.fileName,
    mimeType: item.mimeType,
    src,
    downloadUrl: item.downloadUrl ?? (item.fileId ? downloadUrl(item.fileId) : null),
  }
}

function openPreview(items: AttachmentView[], index: number) {
  if (!props.previewEnabled) {
    return
  }
  const previewable = items.filter(item => isImage(item) && Boolean(props.mode === 'editable' ? item.objectUrl : item.previewUrl))
  if (!previewable.length) {
    return
  }
  const target = items[index] && previewable.includes(items[index]) ? items[index] : previewable[0]
  const targetIndex = Math.max(0, previewable.indexOf(target))
  previewer.value?.open(previewable.map(previewInput), targetIndex)
}

function markExpired(index: number) {
  const next = new Set(expired.value)
  next.add(index)
  expired.value = next
}

function thumbSrc(item: AttachmentView): string {
  if (item.objectUrl) {
    return item.objectUrl
  }
  return item.previewUrl ?? ''
}

function removeItem(item: AttachmentView) {
  if (item.key) {
    emit('remove', item.key)
  }
}

function retryItem(item: AttachmentView) {
  if (item.key) {
    emit('retry', item.key)
  }
}
</script>

<template>
  <div :class="['ual', `ual-${mode}`]">
    <!-- 输入区：68x68 圆角缩略图卡片 -->
    <template v-if="mode === 'editable'">
      <div class="ual-grid">
        <div
          v-for="item in attachments"
          :key="item.key"
          :class="['ual-tile', `is-${item.status}`]"
          :title="item.status === 'error' ? item.reason : item.fileName"
        >
          <img v-if="isImage(item) && thumbSrc(item)" :src="thumbSrc(item)" :alt="item.fileName" class="ual-thumb" />
          <span v-else class="ual-file-thumb"><AppIcon name="file" :size="20" /></span>

          <template v-if="item.status === 'uploading'">
            <span class="ual-mask"><span class="ual-percent">{{ item.progress }}%</span></span>
            <span class="ual-bar" :style="{ width: `${item.progress}%` }" />
          </template>
          <template v-else-if="item.status === 'ready'">
            <button type="button" class="ual-action" aria-label="查看大图" @click="openPreview([item], 0)" />
            <button type="button" class="ual-remove" aria-label="移除附件" @click="removeItem(item)">×</button>
          </template>
          <template v-else-if="item.status === 'error'">
            <span class="ual-error-actions">
              <button type="button" class="ual-retry" @click="retryItem(item)">重试</button>
              <button type="button" class="ual-error-remove" aria-label="移除附件" @click="removeItem(item)">×</button>
            </span>
          </template>
        </div>
      </div>
      <p v-if="attachments.some(item => item.status === 'error')" class="ual-reason" role="alert">
        {{ attachments.filter(item => item.status === 'error').map(item => `${item.fileName}：${item.reason}`).join('；') }}
      </p>
    </template>

    <!-- 消息区：单图放大、多图网格，非图片走文件卡片 -->
    <template v-else>
      <div v-if="images.length" :class="images.length === 1 ? 'ual-single' : 'ual-grid ual-readonly-grid'">
        <figure
          v-for="(item, index) in images"
          :key="item.fileId ?? index"
          :class="['ual-figure', { 'is-expired': expired.has(index) }]"
        >
          <template v-if="!expired.has(index)">
            <img
              :src="item.previewUrl ?? ''"
              :alt="item.fileName"
              :title="item.fileName"
              @click="openPreview(images, index)"
              @error="markExpired(index)"
            />
            <figcaption class="ual-hover">
              <a v-if="item.downloadUrl" :href="item.downloadUrl" :download="item.fileName" class="ual-download" aria-label="下载附件">
                <AppIcon name="file" :size="14" />
              </a>
            </figcaption>
          </template>
          <span v-else class="ual-expired"><AppIcon name="file" :size="18" /><i>附件已过期</i></span>
        </figure>
      </div>
      <div v-for="item in others" :key="item.fileId ?? item.fileName" class="ual-file-row">
        <span class="ual-file-ic"><AppIcon name="file" :size="16" /></span>
        <span class="ual-file-name" :title="item.fileName">{{ item.fileName }}</span>
        <span v-if="item.sizeBytes != null" class="ual-file-size">{{ formatSize(item.sizeBytes) }}</span>
        <a v-if="item.downloadUrl" :href="item.downloadUrl" :download="item.fileName" class="ual-file-download" aria-label="下载附件">
          <AppIcon name="arrow-down" :size="14" />
        </a>
      </div>
    </template>

    <UnifiedFilePreviewer ref="previewer" />
  </div>
</template>

<style scoped>
.ual { min-width: 0; }
.ual-grid { display: flex; flex-wrap: wrap; gap: 8px; }
.ual-tile { position: relative; width: 68px; height: 68px; border-radius: 8px; overflow: hidden; border: 1px solid var(--ds-border-2); background: var(--ds-surface-subtle); flex: none; }
.ual-thumb { width: 100%; height: 100%; object-fit: cover; display: block; }
.ual-file-thumb { width: 100%; height: 100%; display: grid; place-items: center; color: var(--ds-text-muted); }
.ual-mask { position: absolute; inset: 0; display: grid; place-items: center; background: rgba(16, 24, 40, .42); color: #fff; }
.ual-percent { font-size: 12px; font-weight: 600; }
.ual-bar { position: absolute; left: 0; bottom: 0; height: 3px; background: var(--ds-primary); }
.ual-tile.is-error { border-color: var(--ds-danger); }
.ual-tile.is-error .ual-thumb, .ual-tile.is-error .ual-file-thumb { opacity: .55; }
.ual-remove { position: absolute; top: 4px; right: 4px; width: 20px; height: 20px; border: 0; border-radius: 50%; background: rgba(16, 24, 40, .68); color: #fff; font-size: 13px; line-height: 1; display: grid; place-items: center; opacity: 0; transition: opacity .16s ease; }
.ual-tile:hover .ual-remove { opacity: 1; }
.ual-action { position: absolute; inset: 0; border: 0; background: transparent; }
.ual-error-actions { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; gap: 6px; }
.ual-retry { border: 0; border-radius: 999px; padding: 4px 10px; font-size: 11.5px; background: var(--ds-primary); color: #fff; }
.ual-error-remove { width: 20px; height: 20px; border: 0; border-radius: 50%; background: rgba(16, 24, 40, .68); color: #fff; font-size: 13px; line-height: 1; display: grid; place-items: center; }
.ual-reason { margin: 6px 0 0; font-size: 11.5px; color: var(--ds-danger); overflow-wrap: anywhere; }
.ual-single .ual-figure { position: relative; margin: 0; max-width: 320px; border-radius: 12px; overflow: hidden; border: 1px solid var(--ds-border-2); }
.ual-single img { display: block; width: 100%; max-height: 320px; object-fit: contain; background: var(--ds-surface-subtle); cursor: zoom-in; }
.ual-readonly-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(96px, 1fr)); }
.ual-readonly-grid .ual-figure { position: relative; margin: 0; aspect-ratio: 1; border-radius: 10px; overflow: hidden; border: 1px solid var(--ds-border-2); }
.ual-readonly-grid img { width: 100%; height: 100%; object-fit: cover; display: block; cursor: zoom-in; }
.ual-hover { position: absolute; right: 6px; bottom: 6px; opacity: 0; transition: opacity .16s ease; }
.ual-figure:hover .ual-hover { opacity: 1; }
.ual-download, .ual-file-download { display: grid; place-items: center; width: 28px; height: 28px; border-radius: 50%; background: rgba(16, 24, 40, .68); color: #fff; }
.ual-expired { aspect-ratio: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 5px; color: var(--ds-text-muted); background: var(--ds-surface-subtle); }
.ual-expired i { font-style: normal; font-size: 11px; }
.ual-file-row { display: flex; align-items: center; gap: 8px; padding: 8px 12px; border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-md); background: var(--ds-surface); max-width: 320px; margin-bottom: 6px; }
.ual-file-ic { color: var(--ds-text-muted); display: grid; place-items: center; flex: none; }
.ual-file-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 12.5px; }
.ual-file-size { color: var(--ds-text-muted); font-size: 11px; flex: none; }
.ual-file-download { flex: none; background: var(--ds-surface-subtle); color: var(--ds-text-secondary); border: 1px solid var(--ds-border-2); }
</style>
