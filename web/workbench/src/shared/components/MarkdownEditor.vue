<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import SafeMarkdown from './SafeMarkdown.vue'

/**
 * 通用 Markdown 编辑器
 *
 * 提供常用排版工具栏、编辑/分栏/预览三模式切换、Tab 缩进与快捷格式键，
 * 预览侧复用受限 SafeMarkdown 组件，保持零 v-html 安全渲染。
 */
type EditorMode = 'edit' | 'split' | 'preview'

const props = withDefaults(defineProps<{
  modelValue: string
  placeholder?: string
  minHeight?: number
  defaultMode?: EditorMode
  disabled?: boolean
}>(), {
  placeholder: '支持 Markdown 语法…',
  minHeight: 480,
  defaultMode: 'split',
  disabled: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const mode = ref<EditorMode>(props.defaultMode)
const textareaRef = ref<HTMLTextAreaElement | null>(null)

const lineCount = computed(() => (props.modelValue ? props.modelValue.split('\n').length : 0))
const charCount = computed(() => props.modelValue.length)
const bodyStyle = computed(() => ({ minHeight: `${props.minHeight}px`, height: `${props.minHeight}px` }))

function onInput(event: Event) {
  emit('update:modelValue', (event.target as HTMLTextAreaElement).value)
}

async function applyTransform(
  prefix: string,
  suffix = '',
  fallbackText = '',
  selectInserted = true,
) {
  if (props.disabled) return
  if (mode.value === 'preview') {
    mode.value = 'split'
    await nextTick()
  }
  const el = textareaRef.value
  const value = props.modelValue
  if (!el) {
    emit('update:modelValue', value + prefix + fallbackText + suffix)
    return
  }
  const start = el.selectionStart ?? value.length
  const end = el.selectionEnd ?? value.length
  const selected = value.slice(start, end)
  const core = selected || fallbackText
  const next = value.slice(0, start) + prefix + core + suffix + value.slice(end)
  emit('update:modelValue', next)
  await nextTick()
  el.focus()
  const cursorStart = start + prefix.length
  const cursorEnd = selectInserted ? cursorStart + core.length : cursorStart + core.length + suffix.length
  el.setSelectionRange(cursorStart, cursorEnd)
}

async function insertLinePrefix(linePrefix: string, fallbackText = '') {
  if (props.disabled) return
  if (mode.value === 'preview') {
    mode.value = 'split'
    await nextTick()
  }
  const el = textareaRef.value
  const value = props.modelValue
  if (!el) {
    emit('update:modelValue', value + (value.endsWith('\n') || !value ? '' : '\n') + linePrefix + fallbackText)
    return
  }
  const start = el.selectionStart ?? value.length
  const end = el.selectionEnd ?? value.length
  const lineStart = value.lastIndexOf('\n', Math.max(0, start - 1)) + 1
  const selected = value.slice(lineStart, end)
  if (!selected) {
    const inserted = linePrefix + fallbackText
    const next = value.slice(0, lineStart) + inserted + value.slice(end)
    emit('update:modelValue', next)
    await nextTick()
    el.focus()
    el.setSelectionRange(lineStart + linePrefix.length, lineStart + inserted.length)
    return
  }
  const prefixed = selected
    .split('\n')
    .map(line => (line.startsWith(linePrefix) ? line : linePrefix + line))
    .join('\n')
  const next = value.slice(0, lineStart) + prefixed + value.slice(end)
  emit('update:modelValue', next)
  await nextTick()
  el.focus()
  el.setSelectionRange(lineStart, lineStart + prefixed.length)
}

function insertBlock(snippet: string) {
  const needsNewline = props.modelValue.length > 0 && !props.modelValue.endsWith('\n')
  void applyTransform(needsNewline ? '\n\n' : '', '', snippet, false)
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Tab') {
    event.preventDefault()
    void applyTransform('  ', '', '', false)
    return
  }
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'b') {
    event.preventDefault()
    void applyTransform('**', '**', '加粗文本')
    return
  }
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'i') {
    event.preventDefault()
    void applyTransform('*', '*', '斜体文本')
    return
  }
}
</script>

<template>
  <div class="md-editor" :class="{ 'is-disabled': disabled }">
    <div class="md-editor-toolbar">
      <div class="md-editor-actions">
        <button type="button" class="md-tool-btn" title="一级标题" :disabled="disabled" @click="insertLinePrefix('# ', '标题')">H1</button>
        <button type="button" class="md-tool-btn" title="二级标题" :disabled="disabled" @click="insertLinePrefix('## ', '二级标题')">H2</button>
        <button type="button" class="md-tool-btn" title="三级标题" :disabled="disabled" @click="insertLinePrefix('### ', '三级标题')">H3</button>
        <span class="md-tool-sep" />
        <button type="button" class="md-tool-btn" title="加粗 (Ctrl/Cmd+B)" :disabled="disabled" @click="applyTransform('**', '**', '加粗文本')"><strong>B</strong></button>
        <button type="button" class="md-tool-btn" title="斜体 (Ctrl/Cmd+I)" :disabled="disabled" @click="applyTransform('*', '*', '斜体文本')"><em>I</em></button>
        <button type="button" class="md-tool-btn" title="删除线" :disabled="disabled" @click="applyTransform('~~', '~~', '删除文本')"><del>S</del></button>
        <span class="md-tool-sep" />
        <button type="button" class="md-tool-btn" title="行内代码" :disabled="disabled" @click="applyTransform('`', '`', 'code')">&lt;/&gt;</button>
        <button type="button" class="md-tool-btn" title="代码块" :disabled="disabled" @click="insertBlock('```\n代码内容\n```')">代码块</button>
        <button type="button" class="md-tool-btn" title="引用" :disabled="disabled" @click="insertLinePrefix('> ', '引用内容')">引用</button>
        <span class="md-tool-sep" />
        <button type="button" class="md-tool-btn" title="无序列表" :disabled="disabled" @click="insertLinePrefix('- ', '列表项')">• 列表</button>
        <button type="button" class="md-tool-btn" title="有序列表" :disabled="disabled" @click="insertLinePrefix('1. ', '列表项')">1. 列表</button>
        <button type="button" class="md-tool-btn" title="插入表格" :disabled="disabled" @click="insertBlock('| 列1 | 列2 | 列3 |\n| --- | --- | --- |\n| 内容 | 内容 | 内容 |')">表格</button>
        <button type="button" class="md-tool-btn" title="插入链接" :disabled="disabled" @click="applyTransform('[', '](https://)', '链接文字')">链接</button>
        <button type="button" class="md-tool-btn" title="分割线" :disabled="disabled" @click="insertBlock('---')">分割线</button>
      </div>
      <div class="md-editor-switches">
        <div class="md-mode-group" role="group" aria-label="编辑模式">
          <button type="button" class="md-mode-btn" :class="{ 'is-active': mode === 'edit' }" @click="mode = 'edit'">编辑</button>
          <button type="button" class="md-mode-btn" :class="{ 'is-active': mode === 'split' }" @click="mode = 'split'">分栏</button>
          <button type="button" class="md-mode-btn" :class="{ 'is-active': mode === 'preview' }" @click="mode = 'preview'">预览</button>
        </div>
      </div>
    </div>

    <div class="md-editor-body" :class="`mode-${mode}`" :style="bodyStyle">
      <textarea
        v-show="mode !== 'preview'"
        ref="textareaRef"
        class="md-editor-input"
        :value="modelValue"
        :placeholder="placeholder"
        :disabled="disabled"
        spellcheck="false"
        @input="onInput"
        @keydown="onKeydown"
      />
      <div v-show="mode !== 'edit'" class="md-editor-preview markdown-content">
        <SafeMarkdown v-if="modelValue.trim()" :text="modelValue" />
        <p v-else class="md-editor-empty">暂无预览内容</p>
      </div>
    </div>

    <div class="md-editor-footer">
      <span>{{ lineCount }} 行 · {{ charCount }} 字符</span>
      <span>支持 Tab 缩进、Ctrl/Cmd+B 加粗、Ctrl/Cmd+I 斜体</span>
    </div>
  </div>
</template>

<style scoped>
.md-editor {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--mp-border, #e5e7eb);
  border-radius: 10px;
  background: var(--ds-surface, #fff);
  overflow: hidden;
  width: 100%;
}

.md-editor-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border-bottom: 1px solid var(--mp-border, #e5e7eb);
  background: var(--ds-surface-muted, #f8fafc);
}

.md-editor-actions,
.md-editor-switches {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.md-tool-btn {
  height: 26px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: var(--ds-text-body, #334155);
  font-size: 12px;
  line-height: 1;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.md-tool-btn:hover:not(:disabled) {
  background: #e2e8f0;
  border-color: #cbd5e1;
}

.md-tool-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.md-tool-sep {
  width: 1px;
  height: 16px;
  margin: 0 2px;
  background: var(--mp-border, #e2e8f0);
}

.md-mode-group {
  display: inline-flex;
  padding: 2px;
  border-radius: 7px;
  background: #e2e8f0;
}

.md-mode-btn {
  height: 22px;
  padding: 0 10px;
  border: none;
  border-radius: 5px;
  background: transparent;
  color: #475569;
  font-size: 12px;
  cursor: pointer;
}

.md-mode-btn.is-active {
  background: #fff;
  color: var(--ds-text-strong, #0f172a);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}

.md-editor-body {
  display: grid;
  flex: 1;
  min-height: 320px;
  overflow: hidden;
}

.md-editor-body.mode-edit,
.md-editor-body.mode-preview {
  grid-template-columns: 1fr;
}

.md-editor-body.mode-split {
  grid-template-columns: 1fr 1fr;
}

.md-editor-input {
  width: 100%;
  height: 100%;
  min-height: 0;
  padding: 14px 16px;
  border: none;
  outline: none;
  resize: none;
  background: #fff;
  color: var(--ds-text-strong, #0f172a);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 13px;
  line-height: 1.7;
  box-sizing: border-box;
}

.md-editor-body.mode-split .md-editor-input {
  border-right: 1px solid var(--mp-border, #e5e7eb);
}

.md-editor-preview {
  height: 100%;
  min-height: 0;
  padding: 14px 18px;
  overflow: auto;
  background: #fafbfc;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--ds-text-body, #334155);
  box-sizing: border-box;
}

.md-editor-empty {
  color: #94a3b8;
  font-size: 13px;
  margin: 0;
}

.md-editor-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 12px;
  border-top: 1px solid var(--mp-border, #e5e7eb);
  background: var(--ds-surface-muted, #f8fafc);
  color: #64748b;
  font-size: 11.5px;
}

@media (max-width: 860px) {
  .md-editor-body.mode-split {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr 1fr;
  }

  .md-editor-body.mode-split .md-editor-input {
    border-right: none;
    border-bottom: 1px solid var(--mp-border, #e5e7eb);
  }
}
</style>
