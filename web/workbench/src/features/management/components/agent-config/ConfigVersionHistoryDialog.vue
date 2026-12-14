<script setup lang="ts">
import { ElAlert, ElButton, ElDialog, ElDrawer, vLoading } from 'element-plus'
import { computed, ref, watch } from 'vue'
import { errorMessage } from '../../../../shared/http/http'
import {
  getAgent,
  getAgentVersion,
  getMcpServer,
  getMcpServerVersion,
  getTool,
  getToolVersion,
} from '../../api/agentConfigApi'
import type {
  AgentVersion,
  McpServerVersion,
  ToolVersion,
  VersionSummary,
} from '../../model/agentConfig'
import { versionLabel } from '../../model/agentConfigLabels'
import ConfigReadonlyCards from './ConfigReadonlyCards.vue'
import VersionHistoryTable from './VersionHistoryTable.vue'

/**
 * 配置历史版本弹窗：按组件类型加载版本列表，并提供单个历史版本的只读详情抽屉。
 */
type ConfigKind = 'AGENT' | 'MCP' | 'TOOL'

const props = defineProps<{
  kind: ConfigKind
  entityId: string
  entityName: string
}>()
const emit = defineEmits<{ close: [] }>()

const versions = ref<VersionSummary[]>([])
const latestVersionId = ref<string | null>(null)
const loading = ref(false)
const inspecting = ref(false)
const error = ref('')
const inspectedAgent = ref<AgentVersion | null>(null)
const inspectedMcp = ref<McpServerVersion | null>(null)
const inspectedTool = ref<ToolVersion | null>(null)

const inspectedVersionNo = computed(
  () => inspectedAgent.value?.versionNo ?? inspectedMcp.value?.versionNo ?? inspectedTool.value?.versionNo ?? null,
)

watch(
  () => [props.kind, props.entityId],
  () => {
    clearInspected()
    void load()
  },
  { immediate: true },
)

function clearInspected() {
  inspectedAgent.value = null
  inspectedMcp.value = null
  inspectedTool.value = null
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    if (props.kind === 'AGENT') {
      const detail = await getAgent(props.entityId)
      versions.value = detail.versions
      latestVersionId.value = detail.agent.latestVersionId
    } else if (props.kind === 'MCP') {
      const detail = await getMcpServer(props.entityId)
      versions.value = detail.versions
      latestVersionId.value = detail.server.latestVersionId
    } else {
      const detail = await getTool(props.entityId)
      versions.value = detail.versions
      latestVersionId.value = detail.tool.latestVersionId
    }
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function inspect(versionId: string) {
  inspecting.value = true
  error.value = ''
  clearInspected()
  try {
    if (props.kind === 'AGENT') {
      inspectedAgent.value = await getAgentVersion(props.entityId, versionId)
    } else if (props.kind === 'MCP') {
      inspectedMcp.value = await getMcpServerVersion(props.entityId, versionId)
    } else {
      inspectedTool.value = await getToolVersion(props.entityId, versionId)
    }
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    inspecting.value = false
  }
}
</script>

<template>
  <ElDialog
    :model-value="true"
    :title="`历史版本列表 · ${props.entityName}`"
    width="min(760px, 92vw)"
    align-center
    append-to-body
    destroy-on-close
    @close="emit('close')"
  >
    <div v-loading="loading">
      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <VersionHistoryTable
        :versions="versions"
        :latest-version-id="latestVersionId"
        :busy="loading || inspecting"
        @inspect="inspect"
      />
    </div>

    <template #footer>
      <ElButton native-type="button" @click="emit('close')">关闭</ElButton>
    </template>

    <ElDrawer
      :model-value="inspectedVersionNo != null"
      :title="inspectedVersionNo != null ? `配置版本详情 · ${versionLabel(inspectedVersionNo)}` : ''"
      size="min(780px, 92vw)"
      append-to-body
      destroy-on-close
      @close="clearInspected"
    >
      <ConfigReadonlyCards
        v-if="inspectedAgent"
        :agent="{ version: inspectedAgent }"
      />
      <ConfigReadonlyCards
        v-else-if="inspectedMcp"
        :mcp="{ version: inspectedMcp }"
      />
      <ConfigReadonlyCards
        v-else-if="inspectedTool"
        :tool="{ version: inspectedTool }"
      />
    </ElDrawer>
  </ElDialog>
</template>
