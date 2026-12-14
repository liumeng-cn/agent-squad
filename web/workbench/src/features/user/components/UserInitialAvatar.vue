<script setup lang="ts">
import { computed } from 'vue'

/** 管理平台与聊天工作台共用的默认头像：取展示名首字，与管理平台用户栏一致。 */
const props = withDefaults(defineProps<{ name?: string; size?: number }>(), { size: 34 })
const initial = computed(() => (props.name?.trim() || '管').slice(0, 1).toUpperCase())
const boxStyle = computed(() => ({
  width: `${props.size}px`,
  height: `${props.size}px`,
  fontSize: `${Math.round(props.size * 0.38)}px`,
}))
</script>

<template>
  <span class="user-initial-avatar" :style="boxStyle" aria-hidden="true">{{ initial }}</span>
</template>

<style scoped>
.user-initial-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  border-radius: 999px;
  background: #eef1ff;
  color: #2740da;
  font-weight: 700;
  line-height: 1;
}
</style>
