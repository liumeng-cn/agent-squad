<script setup lang="ts" generic="T extends object">
import { vLoading, ElTable, ElTableColumn } from 'element-plus'

/**
 * 配置目录列表外壳：统一表格卡片、加载态、空态与序号列；业务列由各页面通过默认插槽提供，不做整行点击。
 */
defineProps<{
  rows: T[]
  loading: boolean
  emptyText: string
  rowKey?: string
  defaultExpandAll?: boolean
}>()
</script>

<template>
  <section class="management-card management-table-card studio-table-card" :aria-busy="loading">
    <div class="management-table-wrap">
      <ElTable
        v-loading="loading"
        :data="rows"
        :row-key="rowKey"
        :default-expand-all="defaultExpandAll"
        :stripe="false"
        class="management-business-table"
        style="width: 100%"
        :empty-text="emptyText"
      >
        <ElTableColumn type="index" label="序号" width="72" align="center" />
        <slot />
      </ElTable>
    </div>
  </section>
</template>
