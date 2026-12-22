<script setup lang="ts">
defineProps<{ suggestions: string[] }>()
const emit = defineEmits<{ pick: [value: string] }>()
</script>

<template>
  <section class="empty-wrap" aria-label="新对话">
    <div class="empty-hero"><img src="/brand/squad-icon.svg?v=2" alt="Agent Squad" width="76" height="76" /></div>
    <div class="empty-title">有什么可以帮你处理？</div>
    <div class="empty-desc">基于已授权的知识库与工具，回答业务问题并给出可追溯依据</div>
    <div class="empty-chips">
      <button v-for="item in suggestions" :key="item" type="button" class="chip" @click="emit('pick', item)">{{ item }}</button>
    </div>
  </section>
</template>

<style scoped>
.empty-wrap { flex: 1; min-height: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center; padding: 24px; background: var(--ds-bg); overscroll-behavior: contain; animation: welcome-in .36s ease both; }
@keyframes welcome-in { from { opacity: 0; transform: translateY(10px); } to { opacity: 1; transform: none; } }
.empty-hero { width: 76px; height: 76px; display: grid; place-items: center; margin-bottom: 20px; }
.empty-hero img { width: 100%; height: 100%; display: block; filter: drop-shadow(0 8px 20px rgba(47, 75, 255, .16)); }
.empty-title { font-size: 18px; font-weight: 620; margin-bottom: 7px; }
.empty-desc { font-size: 13.5px; color: var(--ds-text-muted); margin-bottom: 22px; }
.empty-chips { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
.chip { border: 1px solid var(--ds-border-2); background: var(--ds-surface); border-radius: 999px; padding: 7px 13px; font-size: 13px; color: var(--ds-text-secondary); transition: border-color .18s ease, color .18s ease, background-color .18s ease, transform .18s ease, box-shadow .18s ease; }
.chip:hover { border-color: var(--ds-primary); color: var(--ds-primary); background: var(--ds-primary-soft); transform: translateY(-2px); box-shadow: var(--ds-shadow-float); }
@media (prefers-reduced-motion: reduce) { .empty-wrap { animation: none; } .chip { transition: none; } }
</style>
