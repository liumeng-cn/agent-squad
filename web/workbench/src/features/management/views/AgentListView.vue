<script setup lang="ts">
import {
  vLoading,
  ElAlert,
  ElButton,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElEmpty,
  ElInput,
  ElOption,
  ElSelect,
  ElTableColumn,
  ElTag,
} from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  activateAgent,
  deleteAgent,
  disableAgent,
  enableAgent,
  listAgents,
  previewPublishAgent,
  publishAgent,
} from '../api/agentConfigApi'
import type { Agent, AgentPublishPreview, AgentType } from '../model/agentConfig'
import {
  agentTypeLabels,
  formatTime,
  publishStateLabels,
  readinessLabels,
  versionLabel,
} from '../model/agentConfigLabels'
import { confirmManagement } from '../components/confirmManagement'
import { useTenantFilter } from '../composables/useTenantFilter'
import { useCatalogViewMode } from '../composables/useCatalogViewMode'
import ConfigCatalogTable from '../components/agent-config/ConfigCatalogTable.vue'
import ConfigVersionHistoryDialog from '../components/agent-config/ConfigVersionHistoryDialog.vue'
import PublishConfirmDialog from '../components/agent-config/PublishConfirmDialog.vue'
import ReleaseInspectorDrawer from '../components/agent-config/ReleaseInspectorDrawer.vue'
import ViewModeSwitch from '../components/agent-config/ViewModeSwitch.vue'
import ManagementShell from '../components/ManagementShell.vue'

/**
 * Agent 目录：胶囊按 Master/Sub 切换，列表与卡片双模式；发布版本与历史版本分列展示。
 */
const router = useRouter()
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:agent:query'))
const canEdit = computed(() => access.can('management:agent:edit'))
const canPublish = computed(() => access.can('management:agent:publish'))

const agents = ref<Agent[]>([])
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const keyword = ref('')
const typeFilter = ref<'' | AgentType>('')
const publishPreview = ref<AgentPublishPreview | null>(null)
const publishTargetId = ref<string | null>(null)
const publishOpId = ref('')
const inspectingAgentId = ref('')
const inspectingReleaseId = ref<string | null>(null)
const versionHistoryAgentId = ref('')
const versionHistoryName = ref('')

function openReleaseSnapshot(agent: Agent) {
  if (!agent.currentReleaseId) return
  inspectingAgentId.value = agent.agentId
  inspectingReleaseId.value = agent.currentReleaseId
}

function openVersionHistory(agent: Agent) {
  versionHistoryAgentId.value = agent.agentId
  versionHistoryName.value = agent.agentName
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

function dotClass(agent: Agent) {
  if (agent.status !== 'ENABLED') return 'is-disabled'
  return agent.latestReadiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(agent: Agent) {
  if (agent.status !== 'ENABLED') return '已停用'
  if (agent.agentType === 'MASTER' && agent.publishState) {
    return `${readinessLabels[agent.latestReadiness]} · ${publishStateLabels[agent.publishState]}`
  }
  return readinessLabels[agent.latestReadiness]
}

function componentStats(agent: Agent): string {
  if (agent.agentType === 'MASTER' && agent.toolCount === 0 && agent.subagentCount === 0) {
    return '独立对话'
  }
  const parts = [`${agent.toolCount} 工具`]
  parts.push(agent.agentType === 'MASTER' ? `${agent.subagentCount} Sub` : `被委派 ${agent.usageCount}`)
  return parts.join(' · ')
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    agents.value = await listAgents({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function openPublish(agent: Agent) {
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    publishPreview.value = await previewPublishAgent(agent.agentId)
    publishTargetId.value = agent.agentId
    publishOpId.value =
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `pub_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function confirmPublish() {
  if (!publishPreview.value || !publishTargetId.value) return
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    const updated = await publishAgent(publishTargetId.value, {
      revision: publishPreview.value.revision,
      dependencyDigest: publishPreview.value.dependencyDigest,
      publishOperationId: publishOpId.value,
    })
    publishPreview.value = null
    publishTargetId.value = null
    notice.value = `“${updated.agentName}”已发布定格为 Release #${updated.currentReleaseNo}。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function activateAsTenant(agent: Agent) {
  const message = `企业当前生效的是另一个 Master。切换后，全部用户对话将无感知改用「${agent.agentName}」的当前发布快照 Release #${agent.currentReleaseNo}，确认继续？`
  if (!(await confirmManagement(message, { confirmText: '切换生效' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    const updated = await activateAgent(agent.agentId, agent.revision)
    notice.value = `“${updated.agentName}”已切换为本公司生效 Master，全部用户对话即刻改用其发布快照。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function toggleStatus(agent: Agent) {
  const disabling = agent.status === 'ENABLED'
  const impact =
    agent.agentType === 'SUB_AGENT'
      ? '停用后 Master 无法再委派它；被启用 Master 或生效发布引用时无法停用。'
      : '停用后该 Master 无法发布新快照。'
  const message = disabling ? `停用“${agent.agentName}”？${impact}` : `启用“${agent.agentName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    if (disabling) {
      await disableAgent(agent.agentId, agent.revision)
    } else {
      await enableAgent(agent.agentId, agent.revision)
    }
    notice.value = `“${agent.agentName}”已${disabling ? '停用' : '启用'}。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function removeAgent(agent: Agent) {
  const message = `删除“${agent.agentName}”？删除后将从列表隐藏，历史配置与已定格快照不受影响；仍被引用时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await deleteAgent(agent.agentId, agent.revision)
    notice.value = `“${agent.agentName}”已删除。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

/** 保存产生新配置版本，发布把最新版本定格成快照并立即生效；无改动时无需重复发布。 */
function publishBlockReason(agent: Agent) {
  if (agent.status !== 'ENABLED') return '停用状态无法发布'
  if (agent.publishState === 'PUBLISHED') return '当前配置已发布，修改保存后即可重新发布'
  return ''
}

/** 已发布或已被关联的资源不允许删除，避免点击后才被后端拒绝。 */
function deleteBlockReason(agent: Agent) {
  if (agent.activeForTenant) return '当前企业生效的 Master 不能删除'
  if (agent.currentReleaseId) return '已发布的 Master 不能删除'
  if (agent.agentType === 'SUB_AGENT' && agent.usageCount > 0) return '已被 Master 委派，不能删除'
  return ''
}

function open(agent: Agent) {
  void router.push(`/management/agents/${agent.agentId}`)
}

function openEdit(agent: Agent) {
  void router.push({ path: `/management/agents/${agent.agentId}`, query: { mode: 'edit' } })
}

onMounted(() => {
  void loadTenants()
  if (canQuery.value) {
    void load()
  }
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
            Master
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': typeFilter === 'SUB_AGENT' }" @click="typeFilter = 'SUB_AGENT'">
            Sub
          </button>
        </div>

        <div class="studio-toolbar-right">
          <ElSelect
            v-if="canFilterTenant"
            v-model="selectedTenantId"
            clearable
            placeholder="全部企业"
            style="width: 168px"
            @change="load"
          >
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
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <ElAlert v-if="notice" class="management-notice" role="status" type="success" :title="notice" show-icon :closable="false" />

      <ConfigCatalogTable
        v-if="viewMode === 'list'"
        :rows="filtered"
        :loading="loading"
        empty-text="暂无符合条件的 Agent"
      >
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="Agent 名称" min-width="180">
          <template #default="{ row }: { row: Agent }">
            <div class="management-cell-main">
              <span class="management-cell-title">
                {{ row.agentName }}
                <span v-if="row.activeForTenant" class="studio-active-badge">当前生效</span>
              </span>
            </div>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="别称" min-width="140" show-overflow-tooltip>
          <template #default="{ row }: { row: Agent }">{{ row.displayAlias || '—' }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="Agent 编码" min-width="180" show-overflow-tooltip>
          <template #default="{ row }: { row: Agent }">
            <span class="catalog-code-link" title="查看只读配置详情" @click.stop="open(row)">{{ row.agentCode }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="类型" min-width="90">
          <template #default="{ row }: { row: Agent }">{{ agentTypeLabels[row.agentType] }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="配置版本" min-width="110">
          <template #default="{ row }: { row: Agent }">
            <span
              class="catalog-version-link"
              :title="`查看「${row.agentName}」的历史版本列表`"
              @click.stop="openVersionHistory(row)"
            >{{ versionLabel(row.latestVersionNo) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="发布版本" min-width="130">
          <template #default="{ row }: { row: Agent }">
            <span
              v-if="row.agentType === 'MASTER' && row.currentReleaseNo != null"
              class="catalog-version-link"
              title="查看当前生效发布快照"
              @click.stop="openReleaseSnapshot(row)"
            >Release #{{ row.currentReleaseNo }}</span>
            <span v-else>—</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="状态" min-width="140">
          <template #default="{ row }: { row: Agent }">
            <span class="management-tags">
              <span>{{ dotTitle(row) }}</span>
              <ElTag v-if="row.agentType === 'MASTER' && row.publishState === 'MODIFIED'" class="management-tag" type="warning" size="small">待更新</ElTag>
            </span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="组件" min-width="160">
          <template #default="{ row }: { row: Agent }">{{ componentStats(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="90" />
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: Agent }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Agent} -->
        <ElTableColumn label="操作" min-width="320" fixed="right">
          <template #default="{ row }: { row: Agent }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton
                v-if="canPublish && row.agentType === 'MASTER' && row.status === 'ENABLED' && row.currentReleaseId && !row.activeForTenant"
                link
                type="success"
                native-type="button"
                :disabled="busy"
                title="企业仅有一个生效 Master：切换后全部用户对话无感知改用该 Master 的当前发布快照"
                @click="activateAsTenant(row)"
              >
                切换生效
              </ElButton>
              <ElButton
                v-if="canPublish && row.agentType === 'MASTER'"
                link
                type="primary"
                native-type="button"
                :disabled="busy || Boolean(publishBlockReason(row))"
                :title="publishBlockReason(row)"
                @click="openPublish(row)"
              >
                发布
              </ElButton>
              <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(row) : open(row)">
                {{ canEdit ? '配置' : '查看' }}
              </ElButton>
              <ElButton v-if="canPublish" link type="primary" native-type="button" :disabled="busy" @click="toggleStatus(row)">
                {{ row.status === 'ENABLED' ? '停用' : '启用' }}
              </ElButton>
              <ElButton
                v-if="canPublish"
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

      <div v-else v-loading="loading">
        <div v-if="!filtered.length" class="management-card">
          <ElEmpty description="暂无符合条件的 Agent" :image-size="68" />
        </div>

        <div v-else class="studio-gallery">
          <article
            v-for="agent in filtered"
            :key="agent.agentId"
            class="studio-card"
            :class="{ 'is-tenant-active': agent.activeForTenant }"
            @click="open(agent)"
          >
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar" :class="{ 'is-master': agent.agentType === 'MASTER' }">
                    {{ agent.agentType === 'MASTER' ? 'M' : 'S' }}
                  </span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="agent.agentName">
                      {{ agent.agentName }}
                    </div>
                    <div class="studio-card-meta">
                      <span>{{ agentTypeLabels[agent.agentType] }}</span>
                      <span>·</span>
                      <span class="catalog-version-link" title="查看历史版本列表" @click.stop="openVersionHistory(agent)">{{ versionLabel(agent.latestVersionNo) }}</span>
                      <template v-if="agent.displayAlias">
                        <span>·</span>
                        <span>别称 {{ agent.displayAlias }}</span>
                      </template>
                      <template v-if="agent.agentType === 'MASTER' && agent.currentReleaseNo != null">
                        <span>·</span>
                        <span>#{{ agent.currentReleaseNo }}</span>
                      </template>
                      <template v-if="canFilterTenant">
                        <span>·</span>
                        <span>{{ tenantNameOf(agent.tenantId) }}</span>
                      </template>
                    </div>
                  </div>
                </div>
                <div class="studio-card-status">
                  <span v-if="agent.activeForTenant" class="studio-active-badge" title="本公司全部用户对话当前使用该配置">
                    当前生效
                  </span>
                  <span class="studio-dot" :class="dotClass(agent)" :title="dotTitle(agent)" />
                </div>
              </div>

              <p class="studio-card-desc" style="margin-top: 12px">
                {{ agent.description || '尚未填写职责描述' }}
              </p>
              <div class="studio-card-code" style="margin-top: 6px">{{ agent.agentCode }}</div>
            </div>

            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats">
                <template v-if="agent.agentType === 'MASTER' && agent.toolCount === 0 && agent.subagentCount === 0">
                  <span>独立对话</span>
                </template>
                <template v-else>
                  <span>{{ agent.toolCount }} 工具</span>
                  <template v-if="agent.agentType === 'MASTER'">
                    <span>·</span>
                    <span>{{ agent.subagentCount }} Sub</span>
                  </template>
                  <template v-else>
                    <span>·</span>
                    <span>被委派 {{ agent.usageCount }}</span>
                  </template>
                </template>
                <template v-if="agent.agentType === 'MASTER' && agent.publishState === 'MODIFIED'">
                  <span>·</span>
                  <span style="color: #b45309">待更新</span>
                </template>
              </span>

              <div class="studio-card-actions">
                <button
                  v-if="agent.agentType === 'MASTER' && agent.currentReleaseId"
                  type="button"
                  class="studio-release-link"
                  title="查看当前生效发布快照"
                  @click="openReleaseSnapshot(agent)"
                >
                  Release #{{ agent.currentReleaseNo }}
                </button>
                <button
                  v-if="canPublish && agent.agentType === 'MASTER' && agent.status === 'ENABLED' && agent.currentReleaseId && !agent.activeForTenant"
                  type="button"
                  class="studio-activate-chip"
                  :disabled="busy"
                  title="企业仅有一个生效 Master：切换后全部用户对话无感知改用该 Master 的当前发布快照"
                  @click="activateAsTenant(agent)"
                >
                  切换生效
                </button>
                <button
                  v-if="canPublish && agent.agentType === 'MASTER'"
                  type="button"
                  class="studio-pub-chip"
                  :disabled="busy || Boolean(publishBlockReason(agent))"
                  :title="publishBlockReason(agent)"
                  @click="openPublish(agent)"
                >
                  发布
                </button>
                <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(agent) : open(agent)">
                  {{ canEdit ? '配置' : '查看' }}
                </ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleStatus(agent)">
                        {{ agent.status === 'ENABLED' ? '停用 Agent' : '启用 Agent' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="Boolean(deleteBlockReason(agent))" @click="removeAgent(agent)">
                        <span :title="deleteBlockReason(agent)" style="color: #dc2626">删除 Agent</span>
                      </ElDropdownItem>
                    </ElDropdownMenu>
                  </template>
                </ElDropdown>
              </div>
            </footer>
          </article>
        </div>
      </div>

      <ConfigVersionHistoryDialog
        v-if="versionHistoryAgentId"
        kind="AGENT"
        :entity-id="versionHistoryAgentId"
        :entity-name="versionHistoryName"
        @close="versionHistoryAgentId = ''"
      />

      <PublishConfirmDialog
        v-if="publishPreview"
        :preview="publishPreview"
        :busy="busy"
        @close="publishPreview = null"
        @confirm="confirmPublish"
      />

      <ReleaseInspectorDrawer
        v-if="inspectingReleaseId"
        :agent-id="inspectingAgentId"
        :release-id="inspectingReleaseId"
        @close="inspectingReleaseId = null"
      />
    </template>
  </ManagementShell>
</template>

<style scoped>
.studio-card-status {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  flex-shrink: 0;
}

.studio-active-badge {
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  padding: 4px 9px;
  border-radius: 999px;
  background: #16a34a;
  color: #ffffff;
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.14);
  white-space: nowrap;
}

.studio-card.is-tenant-active {
  border-color: #86efac;
  box-shadow: 0 0 0 1px rgba(22, 163, 74, 0.18), 0 4px 14px rgba(22, 163, 74, 0.08);
}

.studio-activate-chip {
  font-size: 12px;
  font-weight: 500;
  padding: 2px 9px;
  border-radius: 6px;
  border: 1px solid #86efac;
  background: #f0fdf4;
  color: #15803d;
  cursor: pointer;
}

.studio-activate-chip:hover:not(:disabled) {
  background: #dcfce7;
  border-color: #4ade80;
}

.studio-activate-chip:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
