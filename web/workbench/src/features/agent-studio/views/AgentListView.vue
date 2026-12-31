<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { ElButton, ElInput, ElOption, ElSelect, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  deleteAgent,
  disableAgent,
  enableAgent,
  listAgents,
} from '../api/agentConfigApi'
import type { Agent, AgentType } from '../model/agentConfig'
import {
  agentTypeLabels,
  formatTime,
  publishStateLabels,
  readinessLabels,
} from '../model/agentConfigLabels'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import AgentReleaseHistoryDialog from '../components/AgentReleaseHistoryDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * Agent 目录（纯表格列表）：关联绑定与发布统一收口到「版本发布」工作台。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:agent:query'))
const canEdit = computed(() => access.can('management:agent:edit'))
const canPublish = computed(() => access.can('management:agent:publish'))

const agents = ref<Agent[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const typeFilter = ref<'' | AgentType>('')
const releaseHistoryAgentId = ref('')
const releaseHistoryName = ref('')

function openReleaseHistory(agent: Agent) {
  releaseHistoryAgentId.value = agent.agentId
  releaseHistoryName.value = agent.agentName
}

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return agents.value.filter(item => {
    const matchType = !typeFilter.value || item.agentType === typeFilter.value
    const matchText =
      !q ||
      [item.agentName, item.displayAlias, item.agentCode, item.description].some(v =>
        (v || '').toLowerCase().includes(q),
      )
    return matchType && matchText
  })
})

function statusLabel(agent: Agent) {
  if (agent.status !== 'ENABLED') return '已停用'
  if (agent.agentType === 'MASTER' && agent.publishState) {
    return `${readinessLabels[agent.latestReadiness]} · ${publishStateLabels[agent.publishState]}`
  }
  return readinessLabels[agent.latestReadiness]
}

function canRowEdit(agent: Agent) {
  return canEdit.value && !isReadOnlyGlobal(agent.tenantId)
}

function canRowPublish(agent: Agent) {
  return canPublish.value && !isReadOnlyGlobal(agent.tenantId)
}

async function load() {
  loading.value = true
  try {
    agents.value = await listAgents({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function toggleStatus(agent: Agent) {
  const disabling = agent.status === 'ENABLED'
  const impact =
    agent.agentType === 'SUB_AGENT'
      ? '停用后主 Agent 无法再委派它；被启用主 Agent 或生效发布引用时无法停用。'
      : '停用后该主 Agent 无法发布新快照。'
  const message = disabling ? `停用“${agent.agentName}”？${impact}` : `启用“${agent.agentName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) return
  busy.value = true
  try {
    if (disabling) {
      await disableAgent(agent.agentId, agent.revision)
    } else {
      await enableAgent(agent.agentId, agent.revision)
    }
    managementTips.success(`“${agent.agentName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function removeAgent(agent: Agent) {
  const message = `删除“${agent.agentName}”？删除后将从列表隐藏，历史配置与已定格快照不受影响；仍被引用时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteAgent(agent.agentId, agent.revision)
    managementTips.success(`“${agent.agentName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function deleteBlockReason(agent: Agent) {
  if (agent.activeForTenant) return '当前生效的主 Agent 不能删除，请先切换或下线'
  if (agent.agentType === 'SUB_AGENT' && agent.usageCount > 0) return '已被主 Agent 委派，不能删除'
  return ''
}

function openDetail(agent: Agent) {
  void router.push({
    path: `/management/agents/${agent.agentId}`,
    query: canRowEdit(agent) ? { mode: 'edit' } : undefined,
  })
}

function openReleaseWorkbench(agent: Agent) {
  void router.push({ path: '/management/releases', query: { agentId: agent.agentId } })
}

onMounted(() => {
  const savedNotice = route.query.notice
  if (typeof savedNotice === 'string' && savedNotice) {
    managementTips.success(savedNotice)
    void router.replace({ path: route.path })
  }
  void loadTenants()
  if (canQuery.value) void load()
})
</script>

<template>
  <ManagementShell>
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty">
        <p class="management-empty-title">暂无查询权限</p>
        <p class="management-empty-desc">当前角色尚未授予 Agent 查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="Agent 类型筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': typeFilter === '' }" @click="typeFilter = ''">
            全部 {{ agents.length }}
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': typeFilter === 'MASTER' }" @click="typeFilter = 'MASTER'">
            主 Agent
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': typeFilter === 'SUB_AGENT' }" @click="typeFilter = 'SUB_AGENT'">
            Sub
          </button>
        </div>

        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索 Agent 名称、别称或编码" />
          <ElButton
            v-if="canEdit"
            type="primary"
            native-type="button"
            class="management-primary"
            @click="router.push('/management/agents/new')"
          >
            + 创建 Agent
          </ElButton>
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的 Agent">
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="Agent 名称" min-width="200">
          <template #default="{ row }: { row: Agent }">
            <div class="management-cell-main">
              <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.agentName }}</span>
              <ElTag v-if="row.activeForTenant" size="small" type="success" effect="dark">
                {{ isGlobalTenant(row.tenantId) ? '默认兜底' : '当前生效' }}
              </ElTag>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="agentCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: Agent }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="类型" min-width="95">
          <template #default="{ row }: { row: Agent }">{{ agentTypeLabels[row.agentType] }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="发布版本" min-width="125">
          <template #default="{ row }: { row: Agent }">
            <span
              v-if="row.agentType === 'MASTER' && row.currentReleaseNo != null"
              class="catalog-version-link"
              @click.stop="openReleaseHistory(row)"
            >Release #{{ row.currentReleaseNo }}</span>
            <span v-else>—</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="状态" min-width="140">
          <template #default="{ row }: { row: Agent }">
            <span class="management-tags">
              <span>{{ statusLabel(row) }}</span>
              <ElTag v-if="row.agentType === 'MASTER' && row.publishState === 'MODIFIED'" class="management-tag" type="warning" size="small">待更新</ElTag>
            </span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="75" />
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: Agent }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="操作" min-width="250" fixed="right">
          <template #default="{ row }: { row: Agent }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton
                v-if="canRowPublish(row) && row.agentType === 'MASTER'"
                link
                type="primary"
                native-type="button"
                @click="openReleaseWorkbench(row)"
              >
                编排发布
              </ElButton>
              <ElButton link type="primary" native-type="button" @click="openDetail(row)">
                {{ canRowEdit(row) ? '编辑' : '查看' }}
              </ElButton>
              <ElButton v-if="canRowPublish(row)" link type="primary" native-type="button" :disabled="busy" @click="toggleStatus(row)">
                {{ row.status === 'ENABLED' ? '停用' : '启用' }}
              </ElButton>
              <ElButton
                v-if="canRowPublish(row)"
                link
                type="danger"
                native-type="button"
                :disabled="busy || Boolean(deleteBlockReason(row))"
                :title="deleteBlockReason(row)"
                @click="removeAgent(row)"
              >
                删除
              </ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>

      <AgentReleaseHistoryDialog
        v-if="releaseHistoryAgentId"
        :agent-id="releaseHistoryAgentId"
        :agent-name="releaseHistoryName"
        @close="releaseHistoryAgentId = ''"
      />
    </template>
  </ManagementShell>
</template>
