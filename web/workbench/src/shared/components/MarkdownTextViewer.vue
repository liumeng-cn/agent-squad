<script setup lang="ts">
import { ref, watch } from 'vue'
import SafeMarkdown from './SafeMarkdown.vue'

/**
 * 通用 Markdown / 纯文本双模式展示框
 *
 * 支持一键切换 Markdown 渲染视图与纯文本原文视图，并附带复制按钮与舒适滚动区域。
 */
type ViewerMode = 'markdown' | 'text'

const props = withDefaults(defineProps<{
  content: string
  defaultMode?: ViewerMode
  maxHeight?: string
  compact?: boolean
}>(), {
  defaultMode: 'markdown',
  maxHeight: '520px',
  compact: false,
})

const mode = ref<ViewerMode>(props.defaultMode)
const copied = ref(false)

watch(() => props.defaultMode, (nextMode) => {
  mode.value = nextMode
})

async function copyContent() {
  if (!props.content) return
  try {
    await navigator.clipboard.writeText(props.content)
    copied.value = true
    window.setTimeout(() => { copied.value = false }, 1500)
  } catch {
    copied.value = false
  }
}
</script>

<template>
  <div class="md-viewer" :class="{ 'is-compact': compact }">
    <div class="md-viewer-bar">
      <div class="md-viewer-modes" role="group" aria-label="展示模式">
        <button
          type="button"
          class="md-viewer-mode"
          :class="{ 'is-active': mode === 'markdown' }"
          @click="mode = 'markdown'"
        >
          Markdown
        </button>
        <button
          type="button"
          class="md-viewer-mode"
          :class="{ 'is-active': mode === 'text' }"
          @click="mode = 'text'"
        >
          纯文本
        </button>
      </div>
      <button type="button" class="md-viewer-copy" @click="copyContent">
        {{ copied ? '已复制' : '复制' }}
      </button>
    </div>

    <div class="md-viewer-body" :style="{ maxHeight }">
      <div v-if="mode === 'markdown'" class="markdown-content md-viewer-markdown">
        <SafeMarkdown :text="content" />
      </div>
      <pre v-else class="md-viewer-text">{{ content }}</pre>
    </div>
  </div>
</template>

<style scoped>
.md-viewer {
  border: 1px solid var(--mp-border, #e5e7eb);
  border-radius: 8px;
  background: var(--ds-surface, #fff);
  overflow: hidden;
  width: 100%;
}

.md-viewer-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 10px;
  border-bottom: 1px solid var(--mp-border, #e5e7eb);
  background: var(--ds-surface-muted, #f8fafc);
}

.md-viewer.is-compact .md-viewer-bar {
  padding: 3px 8px;
}

.md-viewer-modes {
  display: inline-flex;
  padding: 2px;
  border-radius: 6px;
  background: #e2e8f0;
}

.md-viewer-mode {
  height: 20px;
  padding: 0 8px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: #475569;
  font-size: 11.5px;
  line-height: 1;
  cursor: pointer;
}

.md-viewer-mode.is-active {
  background: #fff;
  color: var(--ds-text-strong, #0f172a);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}

.md-viewer-copy {
  height: 22px;
  padding: 0 8px;
  border: 1px solid var(--mp-border, #cbd5e1);
  border-radius: 5px;
  background: #fff;
  color: #475569;
  font-size: 11.5px;
  cursor: pointer;
}

.md-viewer-copy:hover {
  background: #f1f5f9;
}

.md-viewer-body {
  overflow: auto;
  padding: 12px 16px;
  box-sizing: border-box;
}

.md-viewer.is-compact .md-viewer-body {
  padding: 8px 12px;
}

.md-viewer-markdown {
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--ds-text-body, #334155);
}

.md-viewer.is-compact .md-viewer-markdown {
  font-size: 12.5px;
  line-height: 1.6;
}

.md-viewer-text {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--ds-text-body, #334155);
}
</style>
