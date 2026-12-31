<script setup lang="ts">
import { ElTag } from 'element-plus'
import { computed } from 'vue'
import { versionLabel } from '../model/agentConfigLabels'
import { scopeDescription, type PublishTreeNode } from '../model/publishDependencyTree'

/** 发布依赖树的递归节点；按 SFC 文件名自引用实现任意层级展开。 */
defineOptions({ name: 'PublishTreeBranch' })

const props = defineProps<{
  node: PublishTreeNode
  collapsed: Set<string>
}>()
const emit = defineEmits<{ toggle: [key: string] }>()

const kindLabels: Record<PublishTreeNode['kind'], string> = {
  MASTER: '主 Agent',
  SUB_AGENT: 'Sub 委派',
  TOOL: '工具',
  MCP: 'MCP 服务',
  KNOWLEDGE: '知识库',
  SKILL: '技能',
}
const badgeLabels: Record<PublishTreeNode['kind'], string> = {
  MASTER: 'M',
  SUB_AGENT: 'S',
  TOOL: 'T',
  MCP: 'P',
  KNOWLEDGE: 'K',
  SKILL: 'SK',
}

const hasChildren = computed(() => props.node.children.length > 0)
const isCollapsed = computed(() => props.collapsed.has(props.node.key))
const kindClass = computed(() => `is-${props.node.kind.toLowerCase()}`)
const badgeClasses: Record<PublishTreeNode['kind'], string> = {
  MASTER: 'is-master',
  SUB_AGENT: 'is-sub',
  TOOL: 'is-tool',
  MCP: 'is-mcp',
  KNOWLEDGE: 'is-knowledge',
  SKILL: 'is-skill',
}
</script>

<template>
  <div class="publish-tree-branch">
    <div
      class="publish-tree-row"
      :class="[kindClass, { 'is-root': node.kind === 'MASTER' }]"
    >
      <button
        v-if="hasChildren"
        type="button"
        class="publish-tree-toggle"
        :aria-expanded="!isCollapsed"
        :aria-label="`${isCollapsed ? '展开' : '收起'} ${node.name} 的下游组件`"
        @click="emit('toggle', node.key)"
      >
        <span class="publish-tree-chevron" :class="{ 'is-collapsed': isCollapsed }" />
      </button>
      <span v-else class="publish-tree-toggle is-placeholder" />
      <span class="release-node-badge" :class="badgeClasses[node.kind]" :title="kindLabels[node.kind]">
        {{ badgeLabels[node.kind] }}
      </span>
      <div class="publish-node-main">
        <div class="publish-node-line">
          <span class="publish-node-name">{{ node.name }}</span>
          <span class="publish-node-kind">{{ kindLabels[node.kind] }}</span>
          <span
            v-if="node.displayAlias && node.displayAlias !== node.name"
            class="publish-node-alias"
          >别称 {{ node.displayAlias }}</span>
          <ElTag v-if="node.versionNo != null" class="management-tag is-success" type="success" size="small">
            {{ versionLabel(node.versionNo) }}
          </ElTag>
          <span v-else class="publish-node-pending">最新就绪</span>
        </div>
        <div class="publish-node-meta">
          {{ scopeDescription(node) }}
          <span v-if="hasChildren"> · {{ node.children.length }} 个下游组件</span>
        </div>
      </div>
    </div>

    <div v-if="hasChildren && !isCollapsed" class="publish-tree-children">
      <PublishTreeBranch
        v-for="child in node.children"
        :key="child.key"
        :node="child"
        :collapsed="collapsed"
        @toggle="emit('toggle', $event)"
      />
    </div>
  </div>
</template>
