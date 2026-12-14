<script setup lang="ts" generic="T extends object">
import { vLoading, ElTable, ElTableColumn } from 'element-plus'

/**
 * 配置目录列表外壳：统一表格卡片、加载态、空态、序号列与整行点击；业务列由各页面通过默认插槽提供。
 */
defineProps<{
  rows: T[]
  loading: boolean
  emptyText: string
}>()
const emit = defineEmits<{ 'row-click': [row: T] }>()
</script>

<template>
  <section class="management-card management-table-card studio-table-card" :aria-busy="loading">
    <div class="management-table-wrap">
      <ElTable
        v-loading="loading"
        :data="rows"
        :stripe="false"
        class="management-business-table"
        style="width: 100%"
        :empty-text="emptyText"
        @row-click="(row: T) => emit('row-click', row)"
      >
        <ElTableColumn type="index" label="序号" width="72" align="center" />
        <slot />
      </ElTable>
    </div>
  </section>
</template>
