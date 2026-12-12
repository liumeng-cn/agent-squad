<script setup lang="ts">
// 聊天页统一线性图标：固定 1.75 线宽、24 网格、currentColor，避免各组件手写 SVG 造成线宽与尺寸漂移。
const paths: Record<string, string[]> = {
  sidebar: ['M4 4h16a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z', 'M9 4v16'],
  new: ['M20.5 11.5v.5a8.5 8.5 0 0 1-12.8 7.3L3 21l1.7-4.7A8.5 8.5 0 0 1 12 3.5h.5', 'M18 2.5v7m-3.5-3.5h7'],
  send: ['M21 3 10.6 13.4', 'M21 3l-6.9 18-3.5-7.6L3 9.9 21 3z'],
  stop: ['M9 7h6a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2Z'],
  more: ['M5 12h.01', 'M12 12h.01', 'M19 12h.01'],
  'chevron-down': ['m6 9 6 6 6-6'],
  bulb: ['M9 18h6M10 21h4', 'M12 3a6 6 0 0 0-3.4 10.9c.6.4.9 1 .9 1.6v.5h5v-.5c0-.6.3-1.2.9-1.6A6 6 0 0 0 12 3Z'],
  'arrow-down': ['M12 5v14', 'm6 13 6 6 6-6'],
  sparkle: ['m12 3 1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3Z', 'm18.5 16.5.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7.7-1.8Z'],
}
withDefaults(defineProps<{
  name: 'sidebar' | 'new' | 'send' | 'stop' | 'more' | 'chevron-down' | 'bulb' | 'arrow-down' | 'sparkle'
  size?: number
}>(), { size: 16 })
</script>
<template>
  <svg :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor"
    stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path v-for="(d, index) in paths[name]" :key="index" :d="d" />
  </svg>
</template>
<style scoped>
svg { display: block; flex-shrink: 0; }
</style>
