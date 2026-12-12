<script setup lang="ts">
import AppIcon from '../../../shared/components/AppIcon.vue'

defineProps<{ suggestions: string[] }>()
const emit = defineEmits<{ pick: [value: string] }>()
</script>

<template>
  <section class="empty-wrap" aria-label="新对话">
    <div class="empty-hero"><AppIcon name="sparkle" :size="38" /></div>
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
.empty-hero { width: 76px; height: 76px; border-radius: 22px; display: grid; place-items: center; background: var(--ds-brand-gradient); color: #fff; box-shadow: 0 10px 26px rgba(47, 75, 255, .24); margin-bottom: 20px; }
.empty-title { font-size: 17px; font-weight: 620; margin-bottom: 7px; }
.empty-desc { font-size: 12.5px; color: var(--ds-text-muted); margin-bottom: 22px; }
.empty-chips { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
.chip { border: 1px solid var(--ds-border-2); background: var(--ds-surface); border-radius: 999px; padding: 7px 13px; font-size: 12px; color: var(--ds-text-secondary); transition: border-color .18s ease, color .18s ease, background-color .18s ease, transform .18s ease, box-shadow .18s ease; }
.chip:hover { border-color: var(--ds-primary); color: var(--ds-primary); background: var(--ds-primary-soft); transform: translateY(-2px); box-shadow: var(--ds-shadow-float); }
@media (prefers-reduced-motion: reduce) { .empty-wrap { animation: none; } .chip { transition: none; } }
</style>
