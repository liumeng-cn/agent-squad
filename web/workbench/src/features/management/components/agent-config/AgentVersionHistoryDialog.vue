<script setup lang="ts">
import { ElAlert, ElDialog, ElDrawer, vLoading } from 'element-plus'
import { ref, watch } from 'vue'
import { errorMessage } from '../../../../shared/http/http'
import { getAgent, getAgentVersion } from '../../api/agentConfigApi'
import type { AgentVersion, VersionSummary } from '../../model/agentConfig'
import { versionLabel } from '../../model/agentConfigLabels'
import ConfigReadonlyCards from './ConfigReadonlyCards.vue'
import VersionHistoryTable from './VersionHistoryTable.vue'

/**
 * 历史版本列表弹窗：按需加载 Agent 配置版本历史，只展示历史版本列表并支持只读查看单个版本。
 */
const props = defineProps<{
  agentId: string
  agentName: string
}>()
const emit = defineEmits<{ close: [] }>()

const versions = ref<VersionSummary[]>([])
const latestVersionId = ref<string | null>(null)
const loading = ref(false)
const error = ref('')
const inspected = ref<AgentVersion | null>(null)

watch(
  () => props.agentId,
  () => {
    inspected.value = null
    void load()
  },
  { immediate: true },
)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const detail = await getAgent(props.agentId)
    versions.value = detail.versions
    latestVersionId.value = detail.agent.latestVersionId
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function inspect(versionId: string) {
  loading.value = true
  error.value = ''
  try {
    inspected.value = await getAgentVersion(props.agentId, versionId)
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <ElDialog
    :model-value="true"
    :title="`历史版本列表 · ${props.agentName}`"
    width="min(760px, 92vw)"
    append-to-body
    destroy-on-close
    @close="emit('close')"
  >
    <div v-loading="loading">
      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <VersionHistoryTable
        :versions="versions"
        :latest-version-id="latestVersionId"
        :busy="loading"
        @inspect="inspect"
      />
    </div>

    <ElDrawer
      :model-value="Boolean(inspected)"
      :title="inspected ? `配置版本详情 · ${versionLabel(inspected.versionNo)}` : ''"
      size="min(780px, 92vw)"
      append-to-body
      destroy-on-close
      @close="inspected = null"
    >
      <ConfigReadonlyCards v-if="inspected" :agent="{ version: inspected }" />
    </ElDrawer>
  </ElDialog>
</template>
