<script setup lang="ts">
// 全站统一线性图标：固定 1.75 线宽、24 网格、currentColor，避免各模块手写 SVG 造成线宽与尺寸漂移。
const paths: Record<string, string[]> = {
  send: ['M21 3 10.6 13.4', 'M21 3l-6.9 18-3.5-7.6L3 9.9 21 3z'],
  plus: ['M12 5v14', 'M5 12h14'],
  search: ['M18 11a7.5 7.5 0 1 1-7.5-7.5A7.5 7.5 0 0 1 18 11Z', 'm20.5 20.5-4-4'],
  more: ['M5 12h.01', 'M12 12h.01', 'M19 12h.01'],
  'chev-down': ['m6 9 6 6 6-6'],
  'chev-right': ['m9 6 6 6-6 6'],
  'arrow-down': ['M12 5v14', 'm6 13 6 6 6-6'],
  bulb: ['M9 18h6M10 21h4', 'M12 3a6 6 0 0 0-3.4 10.9c.6.4.9 1 .9 1.6v.5h5v-.5c0-.6.3-1.2.9-1.6A6 6 0 0 0 12 3Z'],
  paperclip: ['M20 11.5 12.4 19a5 5 0 0 1-7.1-7.1l8.5-8.5a3.5 3.5 0 0 1 5 5l-8.5 8.5a2 2 0 0 1-2.8-2.8l7.8-7.8'],
  copy: ['M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2', 'M8 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2Z'],
  check: ['m5 12.5 5 5 9-10'],
  clock: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z', 'M12 7v5l3.5 2'],
  sparkle: ['m12 3 1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3Z', 'm18.5 16.5.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7.7-1.8Z'],
  sliders: ['M4 7h9M17 7h3M4 17h3M11 17h9', 'M15 4v6M8 14v6'],
  history: ['M3.5 12a8.5 8.5 0 1 0 2.8-6.3M3.5 4.5V9H8', 'M12 7.5V12l3.4 2'],
  share: ['M12 15V3M8 7l4-4 4 4', 'M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6'],
  file: ['M6 3h8l4 4v13a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Z', 'M14 3v5h5'],
  db: ['M12 6c4.4 0 8-1.3 8-3s-3.6-3-8-3-8 1.3-8 3 3.6 3 8 3Z', 'M4 3v6c0 1.7 3.6 3 8 3s8-1.3 8-3V3', 'M4 9v6c0 1.7 3.6 3 8 3s8-1.3 8-3V9'],
  info: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z', 'M12 11v5M12 8h.01'],
  stop: ['M9 7h6a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2Z'],
  brand: ['M5 7.5 12 4l7 3.5-7 3.5-7-3.5Z', 'm5 12 7 3.5 7-3.5', 'M5 16.5 12 20l7-3.5'],
  panel: ['M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Z', 'M9 5v14'],
}
export type AppIconName = keyof typeof paths
withDefaults(defineProps<{ name: AppIconName; size?: number }>(), { size: 16 })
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
