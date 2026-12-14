<script setup lang="ts">
import type { CatalogViewMode } from '../../composables/useCatalogViewMode'

/**
 * 配置目录视图切换：在列表与卡片两种展示模式间切换。
 */
const props = defineProps<{ modelValue: CatalogViewMode }>()
const emit = defineEmits<{ 'update:modelValue': [mode: CatalogViewMode] }>()
</script>

<template>
  <div class="catalog-view-switch" role="group" aria-label="视图模式">
    <button
      type="button"
      class="catalog-view-btn"
      :class="{ 'is-active': props.modelValue === 'list' }"
      :aria-pressed="props.modelValue === 'list'"
      title="列表视图"
      @click="emit('update:modelValue', 'list')"
    >
      <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" aria-hidden="true">
        <path d="M2.5 4h11M2.5 8h11M2.5 12h11" />
      </svg>
      <span>列表</span>
    </button>
    <button
      type="button"
      class="catalog-view-btn"
      :class="{ 'is-active': props.modelValue === 'card' }"
      :aria-pressed="props.modelValue === 'card'"
      title="卡片视图"
      @click="emit('update:modelValue', 'card')"
    >
      <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round" aria-hidden="true">
        <rect x="2.2" y="2.8" width="5" height="4.4" rx="1" />
        <rect x="8.8" y="2.8" width="5" height="4.4" rx="1" />
        <rect x="2.2" y="8.8" width="5" height="4.4" rx="1" />
        <rect x="8.8" y="8.8" width="5" height="4.4" rx="1" />
      </svg>
      <span>卡片</span>
    </button>
  </div>
</template>
