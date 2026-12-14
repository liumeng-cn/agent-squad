<script setup lang="ts">
import { ElButton } from 'element-plus'
import { computed, ref, watch } from 'vue'
import type { AgentPublishDependency } from '../../model/agentConfig'
import {
  buildPublishDependencyTree,
  collapsibleKeys,
  publishTreeStats,
} from '../../model/publishDependencyTree'
import PublishTreeBranch from './PublishTreeBranch.vue'

/** 发布确认弹窗内的定格依赖树：把平铺依赖清单还原成可视化层级结构。 */
const props = defineProps<{ dependencies: AgentPublishDependency[] }>()

const tree = computed(() => buildPublishDependencyTree(props.dependencies))
const stats = computed(() => publishTreeStats(tree.value))
const collapsible = computed(() => collapsibleKeys(tree.value))
const collapsed = ref<Set<string>>(new Set())
const allCollapsed = computed(
  () => collapsible.value.length > 0 && collapsible.value.every((key) => collapsed.value.has(key)),
)

watch(tree, () => {
  collapsed.value = new Set()
})

function toggle(key: string) {
  const next = new Set(collapsed.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  collapsed.value = next
}

function toggleAll() {
  collapsed.value = allCollapsed.value ? new Set() : new Set(collapsible.value)
}
</script>

<template>
  <section class="publish-tree-panel">
    <header class="publish-tree-head">
      <div class="publish-tree-heading">
        <strong class="publish-tree-title">定格依赖树</strong>
        <span class="management-muted">
          共 {{ stats.total }} 个组件 · Master {{ stats.counts.MASTER }} · Sub {{ stats.counts.SUB_AGENT }} · 工具 {{ stats.counts.TOOL }} · MCP {{ stats.counts.MCP }}
        </span>
      </div>
      <ElButton
        v-if="collapsible.length"
        link
        type="primary"
        native-type="button"
        class="management-link"
        @click="toggleAll"
      >{{ allCollapsed ? '全部展开' : '全部收起' }}</ElButton>
    </header>

    <div class="publish-tree-body">
      <PublishTreeBranch
        v-for="root in tree"
        :key="root.key"
        :node="root"
        :collapsed="collapsed"
        @toggle="toggle"
      />
      <p v-if="!tree.length" class="publish-tree-empty">无依赖项</p>
    </div>
  </section>
</template>
