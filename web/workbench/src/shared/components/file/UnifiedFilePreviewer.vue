<script lang="ts">
/**
 * 统一附件预览灯箱
 *
 * 预览适配器注册表模式：首期内置 IMAGE 适配器，后续接入 PDF / 文档只需注册新适配器，
 * 上传与附件列表控件无需改动。灯箱支持放大缩小、旋转、左右切换与一键下载。
 */

export type PreviewKind = 'IMAGE'

export interface PreviewInput {
  fileName: string
  mimeType?: string | null
  /** 预览地址：本地 ObjectURL 或后端预览接口地址 */
  src: string
  downloadUrl?: string | null
}

export interface PreviewItem {
  kind: PreviewKind
  src: string
  name: string
  downloadUrl?: string | null
}

export interface PreviewAdapter {
  match: (input: PreviewInput) => PreviewItem | null
}

const adapters: PreviewAdapter[] = []

/** 注册预览适配器；返回注销函数便于测试清理。 */
export function registerPreviewAdapter(adapter: PreviewAdapter): () => void {
  adapters.push(adapter)
  return () => {
    const index = adapters.indexOf(adapter)
    if (index >= 0) {
      adapters.splice(index, 1)
    }
  }
}
</script>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import AppIcon from '../AppIcon.vue'

function resolvePreview(input: PreviewInput): PreviewItem | null {
  for (const adapter of adapters) {
    const matched = adapter.match(input)
    if (matched) {
      return matched
    }
  }
  return null
}

/** 内置图片预览适配器。 */
registerPreviewAdapter({
  match: input => input.mimeType?.startsWith('image/')
    ? { kind: 'IMAGE', src: input.src, name: input.fileName, downloadUrl: input.downloadUrl }
    : null,
})

const visible = ref(false)
const index = ref(0)
const inputs = ref<PreviewInput[]>([])
const scale = ref(1)
const rotation = ref(0)

const current = computed<PreviewItem | null>(() => {
  const input = inputs.value[index.value]
  return input ? resolvePreview(input) : null
})
const canNavigate = computed(() => inputs.value.length > 1)

function resetTransform() {
  scale.value = 1
  rotation.value = 0
}

/** 打开预览，initialIndex 越界时归零。 */
function open(items: PreviewInput[], initialIndex = 0) {
  if (!items.length) {
    return
  }
  inputs.value = items
  index.value = Math.min(Math.max(initialIndex, 0), items.length - 1)
  resetTransform()
  visible.value = true
}

function close() {
  visible.value = false
  inputs.value = []
  index.value = 0
  resetTransform()
}

function previous() {
  if (canNavigate.value) {
    index.value = (index.value - 1 + inputs.value.length) % inputs.value.length
    resetTransform()
  }
}

function next() {
  if (canNavigate.value) {
    index.value = (index.value + 1) % inputs.value.length
    resetTransform()
  }
}

function zoomIn() {
  scale.value = Math.min(4, Math.round((scale.value + 0.25) * 100) / 100)
}

function zoomOut() {
  scale.value = Math.max(0.25, Math.round((scale.value - 0.25) * 100) / 100)
}

function rotate() {
  rotation.value = (rotation.value + 90) % 360
}

function download() {
  const item = current.value
  if (!item?.downloadUrl) {
    return
  }
  const anchor = document.createElement('a')
  anchor.href = item.downloadUrl
  anchor.download = item.name
  anchor.rel = 'noopener'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
}

function keydown(event: KeyboardEvent) {
  if (!visible.value) {
    return
  }
  if (event.key === 'Escape') {
    close()
  } else if (event.key === 'ArrowLeft') {
    previous()
  } else if (event.key === 'ArrowRight') {
    next()
  }
}

document.addEventListener('keydown', keydown)
onBeforeUnmount(() => document.removeEventListener('keydown', keydown))

const imageStyle = computed(() => ({
  transform: `translate(-50%, -50%) rotate(${rotation.value}deg) scale(${scale.value})`,
}))

defineExpose({ open, close })
</script>

<template>
  <Teleport to="body">
    <div v-if="visible" class="ufp-backdrop" @click.self="close">
      <div class="ufp-stage" role="dialog" aria-modal="true" aria-label="附件预览">
        <button type="button" class="ufp-close" aria-label="关闭预览" @click="close">×</button>

        <template v-if="current?.kind === 'IMAGE'">
          <img :src="current.src" :alt="current.name" class="ufp-image" :style="imageStyle" />
        </template>
        <div v-else class="ufp-unsupported">
          <AppIcon name="file" :size="28" />
          <span>该类型暂不支持预览</span>
        </div>

        <div class="ufp-caption">
          <span class="ufp-name" :title="current?.name">{{ current?.name }}</span>
          <span v-if="canNavigate" class="ufp-counter">{{ index + 1 }} / {{ inputs.length }}</span>
        </div>

        <div v-if="current?.kind === 'IMAGE'" class="ufp-tools">
          <button type="button" aria-label="缩小" @click="zoomOut">−</button>
          <button type="button" aria-label="放大" @click="zoomIn">＋</button>
          <button type="button" aria-label="旋转" @click="rotate">↻</button>
          <button v-if="current.downloadUrl" type="button" class="ufp-download" aria-label="下载附件" @click="download">
            <AppIcon name="file" :size="15" /><span>下载</span>
          </button>
        </div>

        <button v-if="canNavigate" type="button" class="ufp-nav ufp-prev" aria-label="上一张" @click="previous">
          <AppIcon name="chev-right" :size="22" />
        </button>
        <button v-if="canNavigate" type="button" class="ufp-nav ufp-next" aria-label="下一张" @click="next">
          <AppIcon name="chev-right" :size="22" />
        </button>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.ufp-backdrop { position: fixed; inset: 0; z-index: 3000; background: rgba(10, 14, 22, .82); display: grid; place-items: center; }
.ufp-stage { position: relative; width: min(920px, 94vw); height: min(640px, 88vh); display: flex; align-items: center; justify-content: center; }
.ufp-image { position: absolute; left: 50%; top: 50%; max-width: 100%; max-height: 100%; object-fit: contain; border-radius: 10px; transform-origin: center; transition: transform .18s ease; box-shadow: 0 18px 60px rgba(0, 0, 0, .5); }
.ufp-unsupported { display: flex; flex-direction: column; align-items: center; gap: 10px; color: #9aa4b2; font-size: 13px; }
.ufp-caption { position: absolute; left: 0; right: 0; bottom: 0; display: flex; align-items: center; justify-content: center; gap: 14px; padding: 10px; }
.ufp-name { max-width: 60%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: #e6eaf0; font-size: 12.5px; }
.ufp-counter { color: #9aa4b2; font-size: 12px; font-family: var(--ds-mono); }
.ufp-tools { position: absolute; right: 0; bottom: 44px; display: flex; align-items: center; gap: 8px; }
.ufp-tools button { min-width: 34px; height: 34px; padding: 0 10px; border: 1px solid rgba(255, 255, 255, .18); border-radius: 999px; background: rgba(255, 255, 255, .08); color: #e6eaf0; font-size: 15px; line-height: 1; display: inline-flex; align-items: center; justify-content: center; gap: 6px; }
.ufp-tools button:hover { background: rgba(255, 255, 255, .16); }
.ufp-tools .ufp-download { font-size: 12px; }
.ufp-close { position: absolute; top: 0; right: 0; width: 40px; height: 40px; border: 0; border-radius: 999px; background: rgba(255, 255, 255, .08); color: #e6eaf0; font-size: 22px; line-height: 1; }
.ufp-close:hover { background: rgba(255, 255, 255, .18); }
.ufp-nav { position: absolute; top: 50%; transform: translateY(-50%); width: 44px; height: 44px; border: 0; border-radius: 50%; display: grid; place-items: center; background: rgba(255, 255, 255, .08); color: #e6eaf0; }
.ufp-nav:hover { background: rgba(255, 255, 255, .18); }
.ufp-prev { left: 0; }
.ufp-prev :deep(svg) { transform: rotate(180deg); }
.ufp-next { right: 0; }
</style>
