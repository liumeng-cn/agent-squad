<script setup lang="ts">
import { ElAlert, ElButton, ElDialog, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { ref, watch } from 'vue'
import { errorMessage } from '../../../../shared/http/http'
import { getAgent } from '../../api/agentConfigApi'
import type { AgentReleaseSummary } from '../../model/agentConfig'
import { formatTime, versionLabel } from '../../model/agentConfigLabels'
import ReleaseInspectorDrawer from './ReleaseInspectorDrawer.vue'

/**
 * 历史发布弹窗：列出 Master 的全部发布快照，选中后打开只读快照抽屉。
 */
const props = defineProps<{
  agentId: string
  agentName: string
}>()
const emit = defineEmits<{ close: [] }>()

const releases = ref<AgentReleaseSummary[]>([])
const loading = ref(false)
const error = ref('')
const inspectingReleaseId = ref<string | null>(null)

watch(
  () => props.agentId,
  () => {
    inspectingReleaseId.value = null
    void load()
  },
  { immediate: true },
)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const detail = await getAgent(props.agentId)
    releases.value = [...detail.releases].sort((a, b) => b.releaseNo - a.releaseNo)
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
    :title="`历史发布列表 · ${props.agentName}`"
    width="min(760px, 92vw)"
    align-center
    append-to-body
    destroy-on-close
    @close="emit('close')"
  >
    <div v-loading="loading">
      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <div class="management-table-wrap">
        <ElTable :data="releases" stripe style="width: 100%" empty-text="暂无历史发布">
          <!-- @vue-generic {AgentReleaseSummary} -->
          <ElTableColumn label="发布快照" min-width="150">
            <template #default="{ row }: { row: AgentReleaseSummary }">
              <span class="management-tags">
                <span class="management-cell-title">Release #{{ row.releaseNo }}</span>
                <ElTag v-if="row.current" class="management-tag" size="small" type="success">当前生效</ElTag>
              </span>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {AgentReleaseSummary} -->
          <ElTableColumn label="定格配置" min-width="120">
            <template #default="{ row }: { row: AgentReleaseSummary }">{{ versionLabel(row.masterVersionNo) }}</template>
          </ElTableColumn>
          <!-- @vue-generic {AgentReleaseSummary} -->
          <ElTableColumn label="发布时间" min-width="180">
            <template #default="{ row }: { row: AgentReleaseSummary }">
              <span class="management-cell-nowrap">{{ formatTime(row.publishedAt) }}</span>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {AgentReleaseSummary} -->
          <ElTableColumn label="操作" width="120" fixed="right">
            <template #default="{ row }: { row: AgentReleaseSummary }">
              <div class="management-actions">
                <ElButton link type="primary" native-type="button" @click="inspectingReleaseId = row.releaseId">
                  查看快照
                </ElButton>
              </div>
            </template>
          </ElTableColumn>
        </ElTable>
      </div>
    </div>

    <template #footer>
      <ElButton native-type="button" @click="emit('close')">关闭</ElButton>
    </template>
  </ElDialog>

  <ReleaseInspectorDrawer
    v-if="inspectingReleaseId"
    :agent-id="props.agentId"
    :release-id="inspectingReleaseId"
    @close="inspectingReleaseId = null"
  />
</template>
