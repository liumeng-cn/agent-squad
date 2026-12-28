<script setup lang="ts">
import { ElButton, ElEmpty, ElInput, ElOption, ElSelect, ElTag } from 'element-plus'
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
  getAgentWorkspace,
  listAgentToolOptions,
  listAgents,
  listSubagentOptions,
  previewPublishAgent,
  publishAgent,
  saveAgent,
} from '../api/agentConfigApi'
import type {
  Agent,
  AgentDelegationDraft,
  AgentDetail,
  AgentPublishPreview,
  AgentReleaseDetail,
  AgentReleaseSummary,
  AgentSave,
  SubagentOption,
  ToolOption,
} from '../model/agentConfig'
import { formatTime } from '../model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

type PoolTab = 'subagent' | 'knowledge' | 'tool' | 'skill'

interface DragPayload {
  kind: PoolTab
  id: string
}

/**
 * 版本发布与拖拉拽编排工作台
 *
 * 将已配置就绪的 Sub Agent、知识库、工具与技能拖入 Master Agent 编排画布，
 * 生成新版本草稿、预览定格依赖并一键发布上线。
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
const preview = ref<AgentPublishPreview | null>(null)

const subagentPool = ref<SubagentOption[]>([])
const knowledgePool = ref<Knowledge[]>([])
const toolPool = ref<ToolOption[]>([])
const skillPool = ref<Skill[]>([])

const activePoolTab = ref<PoolTab>('subagent')
const poolKeyword = ref('')
const dragOverZone = ref<PoolTab | null>(null)

const draftSubagents = ref<AgentDelegationDraft[]>([])
const draftKnowledgeIds = ref<string[]>([])
const draftToolIds = ref<string[]>([])
const draftSkillIds = ref<string[]>([])
const initialSnapshot = ref('')

const publishDialogOpen = ref(false)
const releaseDetailOpen = ref(false)
const releaseDetailLoading = ref(false)
const releaseDetail = ref<AgentReleaseDetail | null>(null)

const dirty = computed(() => {
  if (!detail.value) return false
  return currentSnapshot() !== initialSnapshot.value
})

const selectedMaster = computed(() => detail.value?.agent ?? masters.value.find(item => item.agentId === selectedMasterId.value) ?? null)

const subagentMap = computed(() => new Map(subagentPool.value.map(item => [item.agentId, item])))
const knowledgeMap = computed(() => new Map(knowledgePool.value.map(item => [item.knowledgeId, item])))
const toolMap = computed(() => new Map(toolPool.value.map(item => [item.toolId, item])))
const skillMap = computed(() => new Map(skillPool.value.map(item => [item.skillId, item])))

const filteredSubagents = computed(() => {
  const kw = poolKeyword.value.trim().toLowerCase()
  return subagentPool.value.filter(item => !kw
    || item.agentName.toLowerCase().includes(kw)
    || item.agentCode.toLowerCase().includes(kw)
    || (item.description || '').toLowerCase().includes(kw))
})

const filteredKnowledges = computed(() => {
  const kw = poolKeyword.value.trim().toLowerCase()
  return knowledgePool.value.filter(item => !kw
    || item.knowledgeName.toLowerCase().includes(kw)
    || item.knowledgeCode.toLowerCase().includes(kw))
})

const filteredTools = computed(() => {
  const kw = poolKeyword.value.trim().toLowerCase()
  return toolPool.value.filter(item => !kw
    || item.toolName.toLowerCase().includes(kw)
    || item.exposedName.toLowerCase().includes(kw)
    || (item.description || '').toLowerCase().includes(kw))
})

const filteredSkills = computed(() => {
  const kw = poolKeyword.value.trim().toLowerCase()
  return skillPool.value.filter(item => !kw
    || item.title.toLowerCase().includes(kw)
    || item.skillCode.toLowerCase().includes(kw))
})

function currentSnapshot(): string {
  return JSON.stringify({
    subagents: draftSubagents.value,
    knowledgeIds: [...draftKnowledgeIds.value].sort(),
    toolIds: [...draftToolIds.value].sort(),
    skillIds: [...draftSkillIds.value].sort(),
  })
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
    const data = await getAgentWorkspace(agentId)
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

function defaultDelegationName(sub: SubagentOption): string {
  const cleaned = (sub.agentCode || sub.agentId).toLowerCase().replace(/[^a-z0-9_]/g, '_')
  const base = cleaned.startsWith('call_') ? cleaned : `call_${cleaned}`
  return base.slice(0, 48)
}

function isAttached(kind: PoolTab, id: string): boolean {
  if (kind === 'subagent') return draftSubagents.value.some(item => item.subagentId === id)
  if (kind === 'knowledge') return draftKnowledgeIds.value.includes(id)
  if (kind === 'tool') return draftToolIds.value.includes(id)
  return draftSkillIds.value.includes(id)
}

function attachItem(kind: PoolTab, id: string) {
  if (!canEdit.value || !detail.value) return
  if (isAttached(kind, id)) {
    managementTips.success('该组件已在当前编排画布中。')
    return
  }
  if (kind === 'subagent') {
    const sub = subagentMap.value.get(id)
    if (!sub) return
    draftSubagents.value.push({
      subagentId: sub.agentId,
      delegationName: defaultDelegationName(sub),
      delegationDescription: sub.description || `委派给 ${sub.agentName}`,
      displayAlias: sub.displayAlias || sub.agentName,
    })
  } else if (kind === 'knowledge') {
    draftKnowledgeIds.value.push(id)
  } else if (kind === 'tool') {
    draftToolIds.value.push(id)
  } else if (kind === 'skill') {
    draftSkillIds.value.push(id)
  }
}

function removeItem(kind: PoolTab, id: string) {
  if (!canEdit.value) return
  if (kind === 'subagent') {
    draftSubagents.value = draftSubagents.value.filter(item => item.subagentId !== id)
  } else if (kind === 'knowledge') {
    draftKnowledgeIds.value = draftKnowledgeIds.value.filter(item => item !== id)
  } else if (kind === 'tool') {
    draftToolIds.value = draftToolIds.value.filter(item => item !== id)
  } else if (kind === 'skill') {
    draftSkillIds.value = draftSkillIds.value.filter(item => item !== id)
  }
}

function onDragStart(event: DragEvent, kind: PoolTab, id: string) {
  if (!event.dataTransfer) return
  const payload: DragPayload = { kind, id }
  event.dataTransfer.setData('application/json', JSON.stringify(payload))
  event.dataTransfer.effectAllowed = 'copy'
}

function onZoneDragOver(event: DragEvent, zone: PoolTab) {
  event.preventDefault()
  dragOverZone.value = zone
}

function onZoneDragLeave(zone: PoolTab) {
  if (dragOverZone.value === zone) {
    dragOverZone.value = null
  }
}

function onZoneDrop(event: DragEvent, zone: PoolTab) {
  event.preventDefault()
  dragOverZone.value = null
  const raw = event.dataTransfer?.getData('application/json')
  if (!raw) return
  try {
    const payload = JSON.parse(raw) as DragPayload
    if (payload.kind !== zone) {
      managementTips.error('请拖放到对应类型的挂载区域')
      return
    }
    attachItem(payload.kind, payload.id)
  } catch {
    // 忽略非组件拖拽载荷
  }
}

function buildSavePayload(): AgentSave {
  const current = detail.value!
  const latest = current.latestVersion
  return {
    revision: current.agent.revision,
    agentName: current.agent.agentName,
    displayAlias: current.agent.displayAlias,
    agentType: current.agent.agentType,
    description: latest?.description ?? current.agent.description ?? '',
    promptSections: latest?.promptSections ?? {
      role: '',
      goal: '',
      workflow: '',
      constraints: '',
      outputFormat: '',
    },
    maxIters: latest?.maxIters ?? null,
    modelId: latest?.modelId ?? null,
    toolIds: [...draftToolIds.value],
    skillIds: [...draftSkillIds.value],
    knowledgeIds: [...draftKnowledgeIds.value],
    subagents: draftSubagents.value.map(item => ({ ...item })),
  }
}

async function saveDraftVersion(): Promise<boolean> {
  if (!detail.value || !canEdit.value) return false
  saving.value = true
  try {
    await saveAgent(detail.value.agent.agentId, buildSavePayload())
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
          <span class="management-page-title">版本发布与编排</span>
          <ElSelect
            v-model="selectedMasterId"
            placeholder="选择 Master Agent"
            style="width: 240px"
            :disabled="loading || workspaceLoading"
            @change="id => loadMasterWorkspace(String(id))"
          >
            <ElOption
              v-for="item in masters"
              :key="item.agentId"
              :label="`${item.agentName}（${item.agentCode}）`"
              :value="item.agentId"
            />
          </ElSelect>
          <ElTag v-if="selectedMaster?.currentReleaseNo" type="success" size="small" effect="plain">
            线上 R{{ selectedMaster.currentReleaseNo }}
          </ElTag>
          <ElTag v-if="selectedMaster?.latestVersionNo" size="small" effect="plain">
            草稿 v{{ selectedMaster.latestVersionNo }}
          </ElTag>
          <ElTag v-if="dirty" type="warning" size="small" effect="plain">有未保存编排变更</ElTag>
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
        <ElEmpty description="暂无 Master Agent，请先在 Agent 配置中创建并完善主 Agent">
          <ElButton type="primary" @click="router.push('/management/agents')">前往 Agent 配置</ElButton>
        </ElEmpty>
      </section>

      <div v-else class="release-workbench">
        <!-- 左栏：已就绪组件池 -->
        <aside class="management-card release-pool">
          <div class="management-card-header">
            <div class="management-card-heading">
              <div class="management-card-title">已就绪组件池</div>
              <div class="management-card-desc">拖拽组件到中间画布对应区域，或点击「关联」</div>
            </div>
          </div>
          <div class="management-card-body">
            <div class="pool-tabs">
              <button type="button" class="pool-tab" :class="{ 'is-active': activePoolTab === 'subagent' }" @click="activePoolTab = 'subagent'">
                子 Agent ({{ subagentPool.length }})
              </button>
              <button type="button" class="pool-tab" :class="{ 'is-active': activePoolTab === 'knowledge' }" @click="activePoolTab = 'knowledge'">
                知识库 ({{ knowledgePool.length }})
              </button>
              <button type="button" class="pool-tab" :class="{ 'is-active': activePoolTab === 'tool' }" @click="activePoolTab = 'tool'">
                工具 ({{ toolPool.length }})
              </button>
              <button type="button" class="pool-tab" :class="{ 'is-active': activePoolTab === 'skill' }" @click="activePoolTab = 'skill'">
                技能 ({{ skillPool.length }})
              </button>
            </div>
            <ElInput v-model="poolKeyword" placeholder="搜索组件名称或编码" clearable size="small" style="margin-bottom: 10px" />

            <div class="pool-list">
              <template v-if="activePoolTab === 'subagent'">
                <div
                  v-for="item in filteredSubagents"
                  :key="item.agentId"
                  class="pool-card"
                  :class="{ 'is-bound': isAttached('subagent', item.agentId) }"
                  :draggable="canEdit"
                  @dragstart="onDragStart($event, 'subagent', item.agentId)"
                >
                  <div class="pool-card-head">
                    <strong>{{ item.agentName }}</strong>
                    <ElButton
                      v-if="canEdit"
                      link
                      type="primary"
                      size="small"
                      native-type="button"
                      :disabled="isAttached('subagent', item.agentId)"
                      @click="attachItem('subagent', item.agentId)"
                    >
                      {{ isAttached('subagent', item.agentId) ? '已关联' : '+ 关联' }}
                    </ElButton>
                  </div>
                  <div class="pool-card-sub">{{ item.agentCode }} · v{{ item.latestVersionNo }} · {{ item.toolCount }} 工具</div>
                  <div v-if="item.description" class="pool-card-desc">{{ item.description }}</div>
                </div>
                <ElEmpty v-if="!filteredSubagents.length" description="暂无可用子 Agent" :image-size="48" />
              </template>

              <template v-else-if="activePoolTab === 'knowledge'">
                <div
                  v-for="item in filteredKnowledges"
                  :key="item.knowledgeId"
                  class="pool-card"
                  :class="{ 'is-bound': isAttached('knowledge', item.knowledgeId) }"
                  :draggable="canEdit"
                  @dragstart="onDragStart($event, 'knowledge', item.knowledgeId)"
                >
                  <div class="pool-card-head">
                    <strong>{{ item.knowledgeName }}</strong>
                    <ElButton
                      v-if="canEdit"
                      link
                      type="primary"
                      size="small"
                      native-type="button"
                      :disabled="isAttached('knowledge', item.knowledgeId)"
                      @click="attachItem('knowledge', item.knowledgeId)"
                    >
                      {{ isAttached('knowledge', item.knowledgeId) ? '已关联' : '+ 关联' }}
                    </ElButton>
                  </div>
                  <div class="pool-card-sub">{{ item.knowledgeCode }} · {{ item.docCount }} 文档 · {{ item.segmentCount }} 切片</div>
                </div>
                <ElEmpty v-if="!filteredKnowledges.length" description="暂无就绪知识库" :image-size="48" />
              </template>

              <template v-else-if="activePoolTab === 'tool'">
                <div
                  v-for="item in filteredTools"
                  :key="item.toolId"
                  class="pool-card"
                  :class="{ 'is-bound': isAttached('tool', item.toolId) }"
                  :draggable="canEdit"
                  @dragstart="onDragStart($event, 'tool', item.toolId)"
                >
                  <div class="pool-card-head">
                    <strong>{{ item.toolName }}</strong>
                    <ElButton
                      v-if="canEdit"
                      link
                      type="primary"
                      size="small"
                      native-type="button"
                      :disabled="isAttached('tool', item.toolId)"
                      @click="attachItem('tool', item.toolId)"
                    >
                      {{ isAttached('tool', item.toolId) ? '已关联' : '+ 关联' }}
                    </ElButton>
                  </div>
                  <div class="pool-card-sub">{{ item.exposedName }} · v{{ item.latestVersionNo }}</div>
                </div>
                <ElEmpty v-if="!filteredTools.length" description="暂无可用工具" :image-size="48" />
              </template>

              <template v-else>
                <div
                  v-for="item in filteredSkills"
                  :key="item.skillId"
                  class="pool-card"
                  :class="{ 'is-bound': isAttached('skill', item.skillId) }"
                  :draggable="canEdit"
                  @dragstart="onDragStart($event, 'skill', item.skillId)"
                >
                  <div class="pool-card-head">
                    <strong>{{ item.title }}</strong>
                    <ElButton
                      v-if="canEdit"
                      link
                      type="primary"
                      size="small"
                      native-type="button"
                      :disabled="isAttached('skill', item.skillId)"
                      @click="attachItem('skill', item.skillId)"
                    >
                      {{ isAttached('skill', item.skillId) ? '已关联' : '+ 关联' }}
                    </ElButton>
                  </div>
                  <div class="pool-card-sub">{{ item.skillCode }}</div>
                </div>
                <ElEmpty v-if="!filteredSkills.length" description="暂无就绪技能" :image-size="48" />
              </template>
            </div>
          </div>
        </aside>

        <!-- 中栏：可视化拖放编排画布 -->
        <section class="management-card release-canvas">
          <div class="management-card-header">
            <div class="management-card-heading">
              <div class="management-card-title">Master 编排画布</div>
              <div class="management-card-desc">以主 Agent 为核心，通过拖拉拽组装子 Agent、知识库、工具与技能关系</div>
            </div>
            <ElButton v-if="selectedMaster" link type="primary" native-type="button" @click="router.push(`/management/agents/${selectedMaster.agentId}`)">
              编辑提示词与模型 →
            </ElButton>
          </div>
          <div class="management-card-body">
            <div v-if="selectedMaster" class="master-hub">
              <div class="master-hub-badge">MASTER</div>
              <div class="master-hub-info">
                <strong>{{ selectedMaster.agentName }}</strong>
                <span>{{ selectedMaster.agentCode }} · 已关联 {{ draftSubagents.length }} 子 Agent · {{ draftKnowledgeIds.length }} 知识库 · {{ draftToolIds.length }} 工具 · {{ draftSkillIds.length }} 技能</span>
              </div>
            </div>
            <div class="hub-connector" />

            <div class="drop-grid">
              <!-- 子 Agent 槽位 -->
              <div
                class="drop-zone"
                :class="{ 'is-over': dragOverZone === 'subagent' }"
                @dragover="onZoneDragOver($event, 'subagent')"
                @dragleave="onZoneDragLeave('subagent')"
                @drop="onZoneDrop($event, 'subagent')"
              >
                <div class="drop-zone-head">
                  <strong>子 Agent 委派（{{ draftSubagents.length }}）</strong>
                  <span>拖入子 Agent</span>
                </div>
                <div v-if="draftSubagents.length" class="bound-list">
                  <div v-for="item in draftSubagents" :key="item.subagentId" class="bound-card">
                    <div class="bound-card-head">
                      <strong>{{ subagentMap.get(item.subagentId)?.agentName || item.displayAlias }}</strong>
                      <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeItem('subagent', item.subagentId)">移除</ElButton>
                    </div>
                    <div class="bound-card-fields">
                      <ElInput v-model="item.delegationName" size="small" placeholder="委派工具名" :disabled="!canEdit" />
                      <ElInput v-model="item.delegationDescription" size="small" placeholder="委派职责说明" :disabled="!canEdit" />
                    </div>
                  </div>
                </div>
                <div v-else class="drop-empty">将左侧「子 Agent」拖到此处建立委派关系</div>
              </div>

              <!-- 知识库槽位 -->
              <div
                class="drop-zone"
                :class="{ 'is-over': dragOverZone === 'knowledge' }"
                @dragover="onZoneDragOver($event, 'knowledge')"
                @dragleave="onZoneDragLeave('knowledge')"
                @drop="onZoneDrop($event, 'knowledge')"
              >
                <div class="drop-zone-head">
                  <strong>关联知识库（{{ draftKnowledgeIds.length }}）</strong>
                  <span>自动注入内置检索</span>
                </div>
                <div v-if="draftKnowledgeIds.length" class="bound-list">
                  <div v-for="id in draftKnowledgeIds" :key="id" class="bound-card">
                    <div class="bound-card-head">
                      <strong>{{ knowledgeMap.get(id)?.knowledgeName || id }}</strong>
                      <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeItem('knowledge', id)">移除</ElButton>
                    </div>
                    <div class="pool-card-sub">
                      {{ knowledgeMap.get(id)?.docCount ?? 0 }} 文档 · {{ knowledgeMap.get(id)?.segmentCount ?? 0 }} 切片
                    </div>
                  </div>
                </div>
                <div v-else class="drop-empty">将左侧「知识库」拖到此处，发布后自动启用内置检索</div>
              </div>

              <!-- 工具槽位 -->
              <div
                class="drop-zone"
                :class="{ 'is-over': dragOverZone === 'tool' }"
                @dragover="onZoneDragOver($event, 'tool')"
                @dragleave="onZoneDragLeave('tool')"
                @drop="onZoneDrop($event, 'tool')"
              >
                <div class="drop-zone-head">
                  <strong>关联工具（{{ draftToolIds.length }}）</strong>
                  <span>拖入工具</span>
                </div>
                <div v-if="draftToolIds.length" class="bound-list">
                  <div v-for="id in draftToolIds" :key="id" class="bound-card">
                    <div class="bound-card-head">
                      <strong>{{ toolMap.get(id)?.toolName || id }}</strong>
                      <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeItem('tool', id)">移除</ElButton>
                    </div>
                    <div class="pool-card-sub">{{ toolMap.get(id)?.exposedName || '' }}</div>
                  </div>
                </div>
                <div v-else class="drop-empty">将左侧「工具」拖到此处挂载外部或内置能力</div>
              </div>

              <!-- 技能槽位 -->
              <div
                class="drop-zone"
                :class="{ 'is-over': dragOverZone === 'skill' }"
                @dragover="onZoneDragOver($event, 'skill')"
                @dragleave="onZoneDragLeave('skill')"
                @drop="onZoneDrop($event, 'skill')"
              >
                <div class="drop-zone-head">
                  <strong>关联技能（{{ draftSkillIds.length }}）</strong>
                  <span>拖入技能包</span>
                </div>
                <div v-if="draftSkillIds.length" class="bound-list">
                  <div v-for="id in draftSkillIds" :key="id" class="bound-card">
                    <div class="bound-card-head">
                      <strong>{{ skillMap.get(id)?.title || id }}</strong>
                      <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeItem('skill', id)">移除</ElButton>
                    </div>
                    <div class="pool-card-sub">{{ skillMap.get(id)?.skillCode || '' }}</div>
                  </div>
                </div>
                <div v-else class="drop-empty">将左侧「技能」拖到此处挂载标准流程技能</div>
              </div>
            </div>
          </div>
        </section>

        <!-- 右栏：发布校验与历史快照 -->
        <aside class="management-card release-history">
          <div class="management-card-header">
            <div class="management-card-heading">
              <div class="management-card-title">发布状态与快照</div>
              <div class="management-card-desc">查看当前待发布校验结果与历次上线定格</div>
            </div>
          </div>
          <div class="management-card-body">
            <div v-if="preview" class="release-check-box">
              <div class="release-check-head">
                <strong>待发布校验</strong>
                <ElTag :type="preview.publishable ? 'success' : 'danger'" size="small" effect="plain">
                  {{ preview.publishable ? '可发布' : '存在阻塞项' }}
                </ElTag>
              </div>
              <div class="pool-card-sub">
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
                <div class="pool-card-sub">{{ formatTime(rel.publishedAt) }}</div>
              </div>
            </div>
            <ElEmpty v-else description="尚未发布过正式版本" :image-size="48" />
          </div>
        </aside>
      </div>
    </template>

    <!-- 发布确认弹窗 -->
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
          <div class="management-field-value">
            {{ preview.agentName }}（草稿 v{{ preview.masterVersionNo }}）
          </div>
          <div class="management-field-hint">
            发布后将把当前编排的子 Agent、知识库、工具与技能定格为不可变发布快照并立即生效。
          </div>
        </div>
        <div v-if="preview.errors.length" class="management-field-error">
          <div v-for="err in preview.errors" :key="err">{{ err }}</div>
        </div>
        <div v-else-if="preview.dependencies.length" class="bound-list">
          <div v-for="dep in preview.dependencies" :key="`${dep.resourceKind}-${dep.resourceId}`" class="bound-card">
            <div class="bound-card-head">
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

    <!-- 发布快照只读弹窗 -->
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
        <div class="drop-grid">
          <div class="drop-zone">
            <div class="drop-zone-head"><strong>定格子 Agent（{{ releaseDetail.subagents.length }}）</strong></div>
            <div v-if="releaseDetail.subagents.length" class="bound-list">
              <div v-for="sub in releaseDetail.subagents" :key="sub.subagentId" class="bound-card">
                <strong>{{ sub.subagentName }}</strong>
                <div class="pool-card-sub">{{ sub.delegationName }} · v{{ sub.versionNo }}</div>
              </div>
            </div>
            <div v-else class="drop-empty">无</div>
          </div>
          <div class="drop-zone">
            <div class="drop-zone-head"><strong>定格工具与技能（{{ releaseDetail.tools.length + (releaseDetail.skills?.length ?? 0) }}）</strong></div>
            <div v-if="releaseDetail.tools.length || releaseDetail.skills?.length" class="bound-list">
              <div v-for="tool in releaseDetail.tools" :key="tool.toolId" class="bound-card">
                <strong>{{ tool.toolName }}</strong>
                <div class="pool-card-sub">工具 · {{ tool.exposedName }}</div>
              </div>
              <div v-for="skill in (releaseDetail.skills ?? [])" :key="skill.skillId" class="bound-card">
                <strong>{{ skill.title }}</strong>
                <div class="pool-card-sub">技能 · {{ skill.skillCode }}</div>
              </div>
            </div>
            <div v-else class="drop-empty">无</div>
          </div>
        </div>
      </div>
    </ManagementDialog>
  </ManagementShell>
</template>

<style scoped>
.release-workbench { display: grid; grid-template-columns: 290px minmax(0, 1fr) 280px; gap: 16px; align-items: start; }
.pool-tabs { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; margin-bottom: 10px; }
.pool-tab { border: 1px solid var(--mp-border); background: var(--ds-surface, #fff); color: var(--ds-text-body); border-radius: 6px; padding: 6px 8px; font-size: 12px; cursor: pointer; }
.pool-tab.is-active { border-color: var(--ds-brand, #1677ff); color: var(--ds-brand, #1677ff); background: var(--ds-brand-subtle, #eff6ff); font-weight: 600; }
.pool-list { display: grid; gap: 8px; max-height: 560px; overflow: auto; }
.pool-card { border: 1px solid var(--mp-border); border-radius: 8px; padding: 10px; background: var(--ds-surface, #fff); cursor: grab; transition: border-color .15s; }
.pool-card:hover { border-color: var(--ds-brand, #1677ff); }
.pool-card.is-bound { background: var(--ds-surface-subtle, #f8fafc); opacity: .78; }
.pool-card-head { display: flex; align-items: center; justify-content: space-between; gap: 6px; font-size: 13px; }
.pool-card-sub { margin-top: 3px; font-size: 11.5px; color: var(--ds-text-muted); }
.pool-card-desc { margin-top: 4px; font-size: 12px; color: var(--ds-text-body); display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.master-hub { display: flex; align-items: center; gap: 12px; padding: 14px 16px; border: 2px solid var(--ds-brand, #1677ff); border-radius: 10px; background: var(--ds-brand-subtle, #eff6ff); }
.master-hub-badge { padding: 3px 8px; border-radius: 6px; background: var(--ds-brand, #1677ff); color: #fff; font-size: 11px; font-weight: 700; }
.master-hub-info { display: flex; flex-direction: column; gap: 2px; }
.master-hub-info strong { font-size: 15px; }
.master-hub-info span { font-size: 12px; color: var(--ds-text-muted); }
.hub-connector { width: 2px; height: 18px; margin: 0 auto; background: var(--ds-brand, #1677ff); opacity: .45; }
.drop-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.drop-zone { border: 1.5px dashed var(--mp-border); border-radius: 10px; padding: 12px; min-height: 180px; background: var(--ds-surface-subtle, #fafbfc); transition: border-color .15s, background .15s; }
.drop-zone.is-over { border-color: var(--ds-brand, #1677ff); background: var(--ds-brand-subtle, #eff6ff); }
.drop-zone-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 10px; font-size: 13px; }
.drop-zone-head span { font-size: 11.5px; color: var(--ds-text-muted); }
.drop-empty { padding: 28px 12px; text-align: center; font-size: 12px; color: var(--ds-text-muted); }
.bound-list { display: grid; gap: 8px; }
.bound-card { border: 1px solid var(--mp-border); border-radius: 8px; padding: 9px 10px; background: var(--ds-surface, #fff); }
.bound-card-head { display: flex; align-items: center; justify-content: space-between; gap: 6px; font-size: 12.5px; }
.bound-card-fields { display: grid; gap: 6px; margin-top: 8px; }
.release-check-box { border: 1px solid var(--mp-border); border-radius: 8px; padding: 10px 12px; margin-bottom: 14px; background: var(--ds-surface-subtle, #fafbfc); }
.release-check-head { display: flex; align-items: center; justify-content: space-between; font-size: 13px; }
.release-errors { margin: 8px 0 0; padding-left: 16px; color: #d92d20; font-size: 12px; line-height: 1.5; }
.release-list-title { font-size: 12.5px; font-weight: 600; margin-bottom: 8px; }
.release-list { display: grid; gap: 8px; max-height: 420px; overflow: auto; }
.release-row { border: 1px solid var(--mp-border); border-radius: 8px; padding: 9px 10px; cursor: pointer; }
.release-row:hover { border-color: var(--ds-brand, #1677ff); }
.release-row-head { display: flex; align-items: center; justify-content: space-between; font-size: 12.5px; }
@media (max-width: 1280px) { .release-workbench { grid-template-columns: 1fr; } .drop-grid { grid-template-columns: 1fr; } }
</style>
