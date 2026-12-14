<script setup lang="ts">
import { useManagementTips } from '../composables/useManagementTips'

/**
 * 管理平台统一提示宿主：挂在 ManagementShell 中一次，Teleport 到 body 后浮于弹窗/抽屉之上。
 * 内容由 managementTips.success / error / warning / info 驱动。
 */
const { items, dismiss } = useManagementTips()
</script>

<template>
  <Teleport to="body">
    <div class="mg-tips" role="status" aria-live="polite" aria-label="操作提示">
      <TransitionGroup name="mg-tip">
        <div v-for="item in items" :key="item.id" class="mg-tip" :class="`is-${item.type}`">
          <span class="mg-tip-icon" aria-hidden="true">
            <svg v-if="item.type === 'success'" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="m4.5 10.2 3.4 3.4 7.6-7.2" />
            </svg>
            <svg v-else-if="item.type === 'error'" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <path d="M10 5.6v5.2M10 14.2h.01" />
            </svg>
            <svg v-else-if="item.type === 'warning'" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M10 3.4 17.4 16H2.6L10 3.4Z" /><path d="M10 8v3.4M10 13.8h.01" />
            </svg>
            <svg v-else viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <path d="M10 9.2v5M10 5.8h.01" />
            </svg>
          </span>
          <span class="mg-tip-text">{{ item.message }}</span>
          <button type="button" class="mg-tip-close" aria-label="关闭提示" @click="dismiss(item.id)">
            <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
              <path d="m6 6 8 8M14 6l-8 8" />
            </svg>
          </button>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>
