<script setup lang="ts">
import { ElButton, ElEmpty, ElInput, ElOption, ElSelect, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import { listKnowledges } from '../../knowledge/api/knowledgeApi'
import type { Knowledge } from '../../knowledge/model/knowledge'
import { listSkills } from '../../skill/api/skillApi'
import type { Skill } from '../../skill/model/skill'
import {
  getAgentRelease,
  getAgentReleaseWorkspace,
  listAgentToolOptions,
  listAgents,
  listSubagentOptions,
  previewPublishAgent,
  publishAgent,
  saveAgentReleaseDraft,
} from '../api/agentConfigApi'
import type {
  Agent,
  AgentDelegationDraft,
  AgentDetail,
  AgentPublishPreview,
  AgentReleaseDetail,
  AgentReleaseSummary,
  AgentReleaseDraft,
  AgentReleaseBindings,
  AgentReleaseWorkspace,
  SubagentOption,
  ToolOption,
} from '../model/agentConfig'
import { formatTime } from '../model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 版本发布与组件关联工作台
 *
 * 各组件（主 Agent/Sub Agent、知识库、工具、技能）独立配置就绪后，
 * 统一在此通过下拉选择建立关联关系、保存编排版本并提交正式发布。
 */
const router = useRouter()
const access = useManagementStore()

const canQuery = computed(() => access.can('management:agent:query'))
const canEdit = computed(() => access.can('management:agent:edit'))
const canPublish = computed(() => access.can('management:agent:publish'))

const loading = ref(false)
const workspaceLoading = ref(false)
const saving = ref(false)
const publishing = ref(false)

const masters = ref<Agent[]>([])
const selectedMasterId = ref('')
const detail = ref<AgentDetail | null>(null)
const releaseWorkspace = ref<AgentReleaseWorkspace | null>(null)
const preview = ref<AgentPublishPreview | null>(null)

const subagentPool = ref<SubagentOption[]>([])
const knowledgePool = ref<Knowledge[]>([])
const toolPool = ref<ToolOption[]>([])
const skillPool = ref<Skill[]>([])

const draftSubagents = ref<AgentDelegationDraft[]>([])
const draftKnowledgeIds = ref<string[]>([])
const draftToolIds = ref<string[]>([])
const draftSkillIds = ref<string[]>([])
const subagentBindings = ref<Record<string, AgentReleaseBindings>>({})
const initialSnapshot = ref('')

const publishDialogOpen = ref(false)
const releaseDetailOpen = ref(false)
const releaseDetailLoading = ref(false)
const releaseDetail = ref<AgentReleaseDetail | null>(null)

const selectedMaster = computed(() =>
  detail.value?.agent ?? masters.value.find(item => item.agentId === selectedMasterId.value) ?? null)

/**
 * 与后端 TenantContextUtils.canBindResource 保持一致：
 * 平台共享(0)只能绑定平台共享(0)；企业主体(>0)可绑定本企业或平台共享(0)。
 */
function canBindToMaster(masterTenantId: string | number | undefined, resourceTenantId: string | number | undefined): boolean {
  if (masterTenantId === undefined || masterTenantId === null || resourceTenantId === undefined || resourceTenantId === null) {
    return true
  }
  const owner = String(masterTenantId)
  const resource = String(resourceTenantId)
  if (owner === '0') {
    return resource === '0'
  }
  return resource === owner || resource === '0'
}

function tenantBadge(tenantId: string | number | undefined): string {
  return String(tenantId ?? '') === '0' ? ' · 平台共享' : ''
}

const availableSubagents = computed(() =>
  subagentPool.value.filter(item => canBindToMaster(selectedMaster.value?.tenantId, item.tenantId)))
const availableKnowledges = computed(() =>
  knowledgePool.value.filter(item => canBindToMaster(selectedMaster.value?.tenantId, item.tenantId)))
const availableTools = computed(() =>
  toolPool.value.filter(item => canBindToMaster(selectedMaster.value?.tenantId, item.tenantId)))
const availableSkills = computed(() =>
  skillPool.value.filter(item => canBindToMaster(selectedMaster.value?.tenantId, item.tenantId)))

const subagentMap = computed(() => new Map(subagentPool.value.map(item => [item.agentId, item])))

const selectedSubagentIds = computed<string[]>({
  get: () => draftSubagents.value.map(item => item.subagentId),
  set: (ids: string[]) => {
    const existingById = new Map(draftSubagents.value.map(item => [item.subagentId, item]))
    const next: AgentDelegationDraft[] = []
    for (const id of ids) {
      const existing = existingById.get(id)
      if (existing) {
        next.push(existing)
      } else {
        const sub = subagentMap.value.get(id)
        if (sub) {
          next.push({
            subagentId: sub.agentId,
            delegationName: defaultDelegationName(sub),
            delegationDescription: sub.description || `委派给 ${sub.agentName}`,
            displayAlias: sub.displayAlias || sub.agentName,
          })
        }
      }
    }
    draftSubagents.value = next
  },
})

const dirty = computed(() => {
  if (!detail.value) return false
  return currentSnapshot() !== initialSnapshot.value
})

function currentSnapshot(): string {
  return JSON.stringify({
    subagents: draftSubagents.value,
    knowledgeIds: [...draftKnowledgeIds.value].sort(),
    toolIds: [...draftToolIds.value].sort(),
    skillIds: [...draftSkillIds.value].sort(),
    subagentBindings: Object.fromEntries(Object.entries(subagentBindings.value).sort()),
  })
}

function defaultDelegationName(sub: SubagentOption): string {
  const cleaned = (sub.agentCode || sub.agentId).toLowerCase().replace(/[^a-z0-9_]/g, '_')
  const base = cleaned.startsWith('call_') ? cleaned : `call_${cleaned}`
  return base.slice(0, 48)
}

async function loadAll() {
  if (!canQuery.value) return
  loading.value = true
  try {
    const [agentList, subs, knowledges, tools, skills] = await Promise.all([
      listAgents(),
      listSubagentOptions(),
      listKnowledges(),
      listAgentToolOptions(),
      listSkills(),
    ])
    masters.value = agentList.filter(item => item.agentType === 'MASTER')
    subagentPool.value = subs
    knowledgePool.value = knowledges.filter(item => item.status === 'ENABLED' && item.readiness === 'READY')
    toolPool.value = tools
    skillPool.value = skills.filter(item => item.enabled && item.latestReadiness === 'READY')

    if (!selectedMasterId.value && masters.value.length) {
      const active = masters.value.find(item => item.activeForTenant) ?? masters.value[0]
      selectedMasterId.value = active.agentId
    }
    if (selectedMasterId.value) {
      await loadMasterWorkspace(selectedMasterId.value)
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function loadMasterWorkspace(agentId: string) {
  if (!agentId) return
  workspaceLoading.value = true
  try {
    const workspace = await getAgentReleaseWorkspace(agentId)
    releaseWorkspace.value = workspace
    const data = workspace.master
    detail.value = data
    const latest = data.latestVersion
    draftSubagents.value = (latest?.subagents ?? []).map(item => ({
      subagentId: item.subagentId,
      delegationName: item.delegationName,
      delegationDescription: item.delegationDescription || item.subagentDescription || '',
      displayAlias: item.displayAlias || item.subagentDisplayAlias || item.subagentName,
    }))
    draftKnowledgeIds.value = (latest?.knowledges ?? []).map(item => item.knowledgeId)
    draftToolIds.value = (latest?.tools ?? []).map(item => item.toolId)
    draftSkillIds.value = (latest?.skills ?? []).map(item => item.skillId)
    subagentBindings.value = Object.fromEntries(workspace.subagents.map(item => [
      item.agent.agentId,
      {
        toolIds: (item.latestVersion?.tools ?? []).map(row => row.toolId),
        skillIds: (item.latestVersion?.skills ?? []).map(row => row.skillId),
        knowledgeIds: (item.latestVersion?.knowledges ?? []).map(row => row.knowledgeId),
      },
    ]))
    initialSnapshot.value = currentSnapshot()
    await refreshPreview(agentId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    workspaceLoading.value = false
  }
}

async function refreshPreview(agentId: string) {
  try {
    preview.value = await previewPublishAgent(agentId)
  } catch {
    preview.value = null
  }
}

function removeSubagent(subagentId: string) {
  draftSubagents.value = draftSubagents.value.filter(item => item.subagentId !== subagentId)
}

async function saveDraftVersion(): Promise<boolean> {
  if (!detail.value || !canEdit.value) return false
  saving.value = true
  try {
    const body: AgentReleaseDraft = {
      masterRevision: detail.value.agent.revision,
      masterBindings: {
        toolIds: [...draftToolIds.value],
        skillIds: [...draftSkillIds.value],
        knowledgeIds: [...draftKnowledgeIds.value],
      },
      subagents: draftSubagents.value.map(item => ({
        subagentId: item.subagentId,
        subagentRevision: releaseWorkspace.value?.subagents.find(row => row.agent.agentId === item.subagentId)?.agent.revision ?? 0,
        delegation: { ...item },
        bindings: subagentBindings.value[item.subagentId] ?? { toolIds: [], skillIds: [], knowledgeIds: [] },
      })),
    }
    await saveAgentReleaseDraft(detail.value.agent.agentId, body)
    managementTips.success('已保存新的编排草稿版本。')
    await loadMasterWorkspace(detail.value.agent.agentId)
    return true
  } catch (reason) {
    managementTips.error(errorMessage(reason))
    return false
  } finally {
    saving.value = false
  }
}

async function openPublishModal() {
  if (!detail.value || !canPublish.value) return
  if (dirty.value) {
    const saved = await saveDraftVersion()
    if (!saved) return
  } else {
    await refreshPreview(detail.value.agent.agentId)
  }
  publishDialogOpen.value = true
}

async function confirmPublish() {
  if (!detail.value || !preview.value || !preview.value.publishable) return
  publishing.value = true
  try {
    const opId = `rel_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
    await publishAgent(detail.value.agent.agentId, {
      revision: preview.value.revision,
      dependencyDigest: preview.value.dependencyDigest,
      publishOperationId: opId,
    })
    managementTips.success('版本已发布上线，运行时即时生效。')
    publishDialogOpen.value = false
    await loadAll()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    publishing.value = false
  }
}

async function openReleaseSnapshot(item: AgentReleaseSummary) {
  if (!selectedMasterId.value) return
  releaseDetailOpen.value = true
  releaseDetailLoading.value = true
  releaseDetail.value = null
  try {
    releaseDetail.value = await getAgentRelease(selectedMasterId.value, item.releaseId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    releaseDetailLoading.value = false
  }
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <ManagementShell current="版本发布">
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty"><p class="management-empty-title">暂无查询权限</p></div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills">
          <span class="management-page-title">版本发布</span>
          <ElSelect
            v-model="selectedMasterId"
            placeholder="选择主 Agent"
            style="width: 260px"
            :disabled="loading || workspaceLoading"
            @change="id => loadMasterWorkspace(String(id))"
          >
            <ElOption
              v-for="item in masters"
              :key="item.agentId"
              :label="`${item.agentName}（${item.agentCode}${tenantBadge(item.tenantId)}）`"
              :value="item.agentId"
            />
          </ElSelect>
          <ElTag v-if="selectedMaster?.currentReleaseNo" type="success" size="small" effect="plain">
            线上 R{{ selectedMaster.currentReleaseNo }}
          </ElTag>
          <ElTag v-if="selectedMaster?.latestVersionNo" size="small" effect="plain">
            草稿 v{{ selectedMaster.latestVersionNo }}
          </ElTag>
          <ElTag v-if="dirty" type="warning" size="small" effect="plain">有未保存关联变更</ElTag>
        </div>
        <div class="studio-toolbar-right">
          <ElButton native-type="button" :loading="loading || workspaceLoading" @click="loadAll">刷新</ElButton>
          <ElButton v-if="canEdit && selectedMaster" native-type="button" :loading="saving" :disabled="!dirty" @click="saveDraftVersion">
            保存编排版本
          </ElButton>
          <ElButton
            v-if="canPublish && selectedMaster"
            type="primary"
            native-type="button"
            class="management-primary"
            :loading="saving || publishing"
            @click="openPublishModal"
          >
            {{ dirty ? '保存并发布上线' : '发布上线' }}
          </ElButton>
        </div>
      </div>

      <section v-if="!masters.length && !loading" class="management-card">
        <ElEmpty description="暂无主 Agent，请先在 Agent 配置中创建主 Agent">
          <ElButton type="primary" @click="router.push('/management/agents')">前往 Agent 配置</ElButton>
        </ElEmpty>
      </section>

      <div v-else class="release-layout">
        <div class="release-main">
          <!-- 01 子 Agent 委派 -->
          <section class="mp-sec-card">
            <div class="mp-sec-head">
              <div class="mp-sec-title-wrap">
                <span class="mp-sec-num">01</span>
                <h2 class="mp-sec-title">关联子 Agent</h2>
              </div>
              <span class="mp-sec-sub">选择已就绪的子 Agent 建立委派关系（共 {{ draftSubagents.length }} 个）</span>
            </div>
            <div class="mp-sec-body">
              <label class="management-field">
                <span class="management-field-label">选择子 Agent</span>
                <ElSelect
                  v-model="selectedSubagentIds"
                  multiple
                  filterable
                  clearable
                  :disabled="!canEdit"
                  placeholder="下拉选择要委派的子 Agent"
                  style="width: 100%"
                >
                  <ElOption
                    v-for="item in availableSubagents"
                    :key="item.agentId"
                    :label="`${item.agentName}（${item.agentCode} · v${item.latestVersionNo}${tenantBadge(item.tenantId)}）`"
                    :value="item.agentId"
                  />
                </ElSelect>
              </label>

              <ElTable v-if="draftSubagents.length" :data="draftSubagents" stripe style="width: 100%; margin-top: 12px">
                <ElTableColumn label="子 Agent" min-width="150">
                  <template #default="{ row }">
                    <strong>{{ subagentMap.get(row.subagentId)?.agentName || row.displayAlias }}</strong>
                  </template>
                </ElTableColumn>
                <ElTableColumn label="委派工具名" min-width="180">
                  <template #default="{ row }">
                    <ElInput v-model="row.delegationName" size="small" :disabled="!canEdit" placeholder="例如 call_order_sub" />
                  </template>
                </ElTableColumn>
                <ElTableColumn label="委派职责说明" min-width="220">
                  <template #default="{ row }">
                    <ElInput v-model="row.delegationDescription" size="small" :disabled="!canEdit" placeholder="主 Agent 据此判断何时调用该子 Agent" />
                  </template>
                </ElTableColumn>
                <ElTableColumn v-if="canEdit" label="操作" width="80" fixed="right">
                  <template #default="{ row }">
                    <ElButton link type="danger" size="small" native-type="button" @click="removeSubagent(row.subagentId)">移除</ElButton>
                  </template>
                </ElTableColumn>
              </ElTable>
            </div>
          </section>

          <!-- 02 知识库关联 -->
          <section class="mp-sec-card">
            <div class="mp-sec-head">
              <div class="mp-sec-title-wrap">
                <span class="mp-sec-num">02</span>
                <h2 class="mp-sec-title">关联知识库</h2>
              </div>
              <span class="mp-sec-sub">绑定后自动注入平台内置 knowledge_search 检索能力，无需单独配工具</span>
            </div>
            <div class="mp-sec-body">
              <label class="management-field">
                <span class="management-field-label">选择知识库（已选 {{ draftKnowledgeIds.length }} 个）</span>
                <ElSelect
                  v-model="draftKnowledgeIds"
                  multiple
                  filterable
                  clearable
                  :disabled="!canEdit"
                  placeholder="下拉选择已就绪的知识库"
                  style="width: 100%"
                >
                  <ElOption
                    v-for="item in availableKnowledges"
                    :key="item.knowledgeId"
                    :label="`${item.knowledgeName}（${item.docCount} 文档 · ${item.segmentCount} 切片${tenantBadge(item.tenantId)}）`"
                    :value="item.knowledgeId"
                  />
                </ElSelect>
              </label>
            </div>
          </section>

          <!-- 03 工具与技能关联 -->
          <section class="mp-sec-card">
            <div class="mp-sec-head">
              <div class="mp-sec-title-wrap">
                <span class="mp-sec-num">03</span>
                <h2 class="mp-sec-title">关联工具与技能</h2>
              </div>
              <span class="mp-sec-sub">为当前主 Agent 挂载外部/内置工具与标准技能包</span>
            </div>
            <div class="mp-sec-body">
              <div class="management-form-grid">
                <label class="management-field">
                  <span class="management-field-label">关联工具（{{ draftToolIds.length }}）</span>
                  <ElSelect
                    v-model="draftToolIds"
                    multiple
                    filterable
                    clearable
                    :disabled="!canEdit"
                    placeholder="下拉选择已就绪的工具"
                    style="width: 100%"
                  >
                    <ElOption
                      v-for="item in availableTools"
                      :key="item.toolId"
                      :label="`${item.toolName}（${item.exposedName}${tenantBadge(item.tenantId)}）`"
                      :value="item.toolId"
                    />
                  </ElSelect>
                </label>
                <label class="management-field">
                  <span class="management-field-label">关联技能（{{ draftSkillIds.length }}）</span>
                  <ElSelect
                    v-model="draftSkillIds"
                    multiple
                    filterable
                    clearable
                    :disabled="!canEdit"
                    placeholder="下拉选择已就绪的技能包"
                    style="width: 100%"
                  >
                    <ElOption
                      v-for="item in availableSkills"
                      :key="item.skillId"
                      :label="`${item.title}（${item.skillCode}${tenantBadge(item.tenantId)}）`"
                      :value="item.skillId"
                    />
                  </ElSelect>
                </label>
              </div>
            </div>
          </section>

          <!-- 04 子 Agent 组件关系 -->
          <section v-if="releaseWorkspace?.subagents.length" class="mp-sec-card">
            <div class="mp-sec-head">
              <div class="mp-sec-title-wrap">
                <span class="mp-sec-num">04</span>
                <h2 class="mp-sec-title">子 Agent 组件关系</h2>
              </div>
              <span class="mp-sec-sub">子 Agent 配置为共享关系，保存后影响后续发布，已上线快照不受影响</span>
            </div>
            <div class="mp-sec-body">
              <div v-for="sub in releaseWorkspace.subagents" :key="sub.agent.agentId" class="release-check-box">
                <div class="release-row-head">
                  <strong>{{ sub.agent.agentName }}</strong>
                  <ElTag size="small" effect="plain">v{{ sub.agent.latestVersionNo }} · {{ sub.agent.latestReadiness }}</ElTag>
                </div>
                <div class="management-form-grid" style="margin-top: 12px">
                  <label class="management-field">
                    <span class="management-field-label">工具</span>
                    <ElSelect v-model="subagentBindings[sub.agent.agentId].toolIds" multiple filterable clearable :disabled="!canEdit" placeholder="选择子 Agent 工具" style="width: 100%">
                      <ElOption v-for="item in availableTools" :key="item.toolId" :label="`${item.toolName}（${item.exposedName}${tenantBadge(item.tenantId)}）`" :value="item.toolId" />
                    </ElSelect>
                  </label>
                  <label class="management-field">
                    <span class="management-field-label">技能</span>
                    <ElSelect v-model="subagentBindings[sub.agent.agentId].skillIds" multiple filterable clearable :disabled="!canEdit" placeholder="选择子 Agent 技能" style="width: 100%">
                      <ElOption v-for="item in availableSkills" :key="item.skillId" :label="`${item.title}（${item.skillCode}${tenantBadge(item.tenantId)}）`" :value="item.skillId" />
                    </ElSelect>
                  </label>
                  <label class="management-field is-full">
                    <span class="management-field-label">知识库</span>
                    <ElSelect v-model="subagentBindings[sub.agent.agentId].knowledgeIds" multiple filterable clearable :disabled="!canEdit" placeholder="选择子 Agent 知识库" style="width: 100%">
                      <ElOption v-for="item in availableKnowledges" :key="item.knowledgeId" :label="`${item.knowledgeName}（${item.docCount} 文档 · ${item.segmentCount} 切片${tenantBadge(item.tenantId)}）`" :value="item.knowledgeId" />
                    </ElSelect>
                  </label>
                </div>
              </div>
            </div>
          </section>
        </div>

        <!-- 右栏：发布校验与历史快照 -->
        <aside class="management-card release-aside">
          <div class="management-card-header">
            <div class="management-card-heading">
              <div class="management-card-title">发布校验与快照</div>
              <div class="management-card-desc">确认依赖就绪后一键定格上线</div>
            </div>
            <ElButton v-if="selectedMaster" link type="primary" native-type="button" @click="router.push(`/management/agents/${selectedMaster.agentId}`)">
              编辑 Agent
            </ElButton>
          </div>
          <div class="management-card-body">
            <div v-if="preview" class="release-check-box">
              <div class="release-check-head">
                <strong>待发布校验</strong>
                <ElTag :type="preview.publishable ? 'success' : 'danger'" size="small" effect="plain">
                  {{ preview.publishable ? '可发布' : '存在阻塞项' }}
                </ElTag>
              </div>
              <div class="release-meta">
                草稿 v{{ preview.masterVersionNo ?? '-' }} · 依赖定格 {{ preview.dependencies.length }} 项
              </div>
              <ul v-if="preview.errors.length" class="release-errors">
                <li v-for="err in preview.errors" :key="err">{{ err }}</li>
              </ul>
            </div>

            <div class="release-list-title">历史发布记录（{{ detail?.releases.length ?? 0 }}）</div>
            <div v-if="detail?.releases.length" class="release-list">
              <div v-for="rel in detail.releases" :key="rel.releaseId" class="release-row" @click="openReleaseSnapshot(rel)">
                <div class="release-row-head">
                  <strong>R{{ rel.releaseNo }} · v{{ rel.masterVersionNo }}</strong>
                  <ElTag v-if="rel.current" type="success" size="small" effect="plain">线上生效</ElTag>
                </div>
                <div class="release-meta">{{ formatTime(rel.publishedAt) }}</div>
              </div>
            </div>
            <ElEmpty v-else description="尚未发布过正式版本" :image-size="48" />
          </div>
        </aside>
      </div>
    </template>

    <ManagementDialog
      v-if="publishDialogOpen && preview"
      title="确认发布新版本"
      :busy="publishing"
      :dirty="false"
      @close="publishDialogOpen = false"
    >
      <div class="management-form">
        <div class="management-field">
          <div class="management-field-label">发布对象</div>
          <div class="management-field-value">{{ preview.agentName }}（草稿 v{{ preview.masterVersionNo }}）</div>
          <div class="management-field-hint">发布后将把当前关联的子 Agent、知识库、工具与技能定格为不可变发布快照并立即生效。</div>
        </div>
        <div v-if="preview.errors.length" class="management-field-error">
          <div v-for="err in preview.errors" :key="err">{{ err }}</div>
        </div>
        <div v-else-if="preview.dependencies.length" class="release-list">
          <div v-for="dep in preview.dependencies" :key="`${dep.resourceKind}-${dep.resourceId}`" class="release-row">
            <div class="release-row-head">
              <strong>{{ dep.resourceName }}</strong>
              <ElTag size="small" effect="plain">{{ dep.resourceKind }} · v{{ dep.versionNo ?? '-' }}</ElTag>
            </div>
          </div>
        </div>
      </div>
      <template #actions>
        <ElButton
          type="primary"
          native-type="button"
          class="management-primary"
          :loading="publishing"
          :disabled="!preview.publishable"
          @click="confirmPublish"
        >
          确认发布上线
        </ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog
      v-if="releaseDetailOpen"
      :title="releaseDetail ? `发布快照 R${releaseDetail.releaseNo}` : '发布快照详情'"
      :busy="releaseDetailLoading"
      :dirty="false"
      :wide="true"
      @close="releaseDetailOpen = false"
    >
      <div v-if="releaseDetail" class="management-form">
        <div class="management-field">
          <div class="management-field-label">{{ releaseDetail.masterName }}（v{{ releaseDetail.masterVersionNo }}）</div>
          <div class="management-field-hint">发布时间：{{ formatTime(releaseDetail.publishedAt) }}</div>
        </div>
        <div class="management-form-grid">
          <div class="release-check-box">
            <div class="release-list-title">定格子 Agent（{{ releaseDetail.subagents.length }}）</div>
            <div v-if="releaseDetail.subagents.length" class="release-list">
              <div v-for="sub in releaseDetail.subagents" :key="sub.subagentId" class="release-row">
                <strong>{{ sub.subagentName }}</strong>
                <div class="release-meta">{{ sub.delegationName }} · v{{ sub.versionNo }}</div>
              </div>
            </div>
            <div v-else class="release-meta">无</div>
          </div>
          <div class="release-check-box">
            <div class="release-list-title">定格工具与技能（{{ releaseDetail.tools.length + (releaseDetail.skills?.length ?? 0) }}）</div>
            <div v-if="releaseDetail.tools.length || releaseDetail.skills?.length" class="release-list">
              <div v-for="tool in releaseDetail.tools" :key="tool.toolId" class="release-row">
                <strong>{{ tool.toolName }}</strong>
                <div class="release-meta">工具 · {{ tool.exposedName }}</div>
              </div>
              <div v-for="skill in (releaseDetail.skills ?? [])" :key="skill.skillId" class="release-row">
                <strong>{{ skill.title }}</strong>
                <div class="release-meta">技能 · {{ skill.skillCode }}</div>
              </div>
            </div>
            <div v-else class="release-meta">无</div>
          </div>
        </div>
      </div>
    </ManagementDialog>
  </ManagementShell>
</template>

<style scoped>
.release-layout { display: grid; grid-template-columns: minmax(0, 1fr) 320px; gap: 16px; align-items: start; }
.release-main { display: grid; gap: 16px; min-width: 0; }
.release-aside { min-width: 0; }
.release-check-box { border: 1px solid var(--mp-border); border-radius: 8px; padding: 12px; margin-bottom: 14px; background: var(--ds-surface-subtle, #fafbfc); }
.release-check-head { display: flex; align-items: center; justify-content: space-between; font-size: 13px; }
.release-meta { margin-top: 4px; font-size: 12px; color: var(--ds-text-muted); }
.release-errors { margin: 8px 0 0; padding-left: 16px; color: #d92d20; font-size: 12px; line-height: 1.5; }
.release-list-title { font-size: 12.5px; font-weight: 600; margin-bottom: 8px; }
.release-list { display: grid; gap: 8px; max-height: 440px; overflow: auto; }
.release-row { border: 1px solid var(--mp-border); border-radius: 8px; padding: 9px 10px; cursor: pointer; background: var(--ds-surface, #fff); }
.release-row:hover { border-color: var(--ds-brand, #1677ff); }
.release-row-head { display: flex; align-items: center; justify-content: space-between; font-size: 12.5px; }
@media (max-width: 1100px) { .release-layout { grid-template-columns: 1fr; } }
</style>
