<script setup lang="ts">
import { ElButton, ElEmpty, ElInput, ElOption, ElSelect, ElTable, ElTableColumn, ElTag, vLoading } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  activateAgentRelease,
  deactivateAgent,
  getAgentRelease,
  getAgentReleaseWorkspace,
  listAgentKnowledgeOptions,
  listAgents,
  listAgentSkillOptions,
  listAgentToolOptions,
  listSubagentOptions,
  previewPublishAgent,
  publishAgent,
  saveAgentReleaseDraft,
} from '../api/agentConfigApi'
import type {
  Agent,
  AgentDelegationDraft,
  AgentDetail,
  AgentPublishDependency,
  AgentPublishPreview,
  AgentReleaseBindings,
  AgentReleaseDetail,
  AgentReleaseDraft,
  AgentReleaseSummary,
  AgentReleaseWorkspace,
  KnowledgeOption,
  SkillOption,
  SubagentOption,
  ToolOption,
} from '../model/agentConfig'
import {
  DELEGATION_NAME_PATTERN,
  formatTime,
  readinessLabels,
  toolTypeLabels,
} from '../model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 版本发布与组件关联工作台（全宽纯列表版 · 唯一关联绑定入口）
 *
 * 主 Agent 与知识库/工具/技能/子 Agent 全部采用「下拉选中即新增一行列表」方式维护；
 * 发布校验在点击「发布上线」时触发，历史发布记录收纳至右上角「发布历史」弹窗。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:agent:query'))
const hasEditPerm = computed(() => access.can('management:agent:edit'))
const hasPublishPerm = computed(() => access.can('management:agent:publish'))

const loading = ref(false)
const workspaceLoading = ref(false)
const saving = ref(false)
const publishing = ref(false)

const masters = ref<Agent[]>([])
const selectedMasterId = ref('')
const previousMasterId = ref('')
const detail = ref<AgentDetail | null>(null)
const releaseWorkspace = ref<AgentReleaseWorkspace | null>(null)
const preview = ref<AgentPublishPreview | null>(null)

const subagentPool = ref<SubagentOption[]>([])
const knowledgePool = ref<KnowledgeOption[]>([])
const toolPool = ref<ToolOption[]>([])
const skillPool = ref<SkillOption[]>([])

const draftSubagents = ref<AgentDelegationDraft[]>([])
const draftKnowledgeIds = ref<string[]>([])
const draftToolIds = ref<string[]>([])
const draftSkillIds = ref<string[]>([])
const subagentBindings = ref<Record<string, AgentReleaseBindings>>({})
const initialSnapshot = ref('')

// 右上角单选添加下拉（选中即追加列表并重置为空）
const kbPicker = ref('')
const toolPicker = ref('')
const skillPicker = ref('')
const subPicker = ref('')
const expandedSubIds = ref<string[]>([])

const historyDialogOpen = ref(false)
const publishDialogOpen = ref(false)
const releaseDetailOpen = ref(false)
const releaseDetailLoading = ref(false)
const releaseDetail = ref<AgentReleaseDetail | null>(null)

const selectedMaster = computed(() =>
  detail.value?.agent ?? masters.value.find(item => item.agentId === selectedMasterId.value) ?? null)

const isReadOnlyMaster = computed(() => isReadOnlyGlobal(selectedMaster.value?.tenantId))
const canEdit = computed(() => hasEditPerm.value && !isReadOnlyMaster.value)
const canPublish = computed(() => hasPublishPerm.value && !isReadOnlyMaster.value)

const kindLabels: Record<AgentPublishDependency['resourceKind'], string> = {
  MASTER: '主 Agent',
  SUB_AGENT: '子 Agent',
  TOOL: '工具',
  MCP: 'MCP 服务',
  KNOWLEDGE: '知识库',
  SKILL: '技能',
}

function tenantOptionSuffix(tenantId: string | number | undefined): string {
  return isGlobalTenant(tenantId) ? ' · 全局共享' : ''
}

const masterRows = computed(() => (detail.value ? [detail.value] : []))

const subagentMap = computed(() => new Map(subagentPool.value.map(item => [item.agentId, item])))
const knowledgeMap = computed(() => new Map(knowledgePool.value.map(item => [item.knowledgeId, item])))
const toolMap = computed(() => new Map(toolPool.value.map(item => [item.toolId, item])))
const skillMap = computed(() => new Map(skillPool.value.map(item => [item.skillId, item])))

const boundKbMetaMap = computed(() => {
  const map = new Map<string, { name: string; code: string; usable: boolean; reason: string | null }>()
  for (const row of detail.value?.latestVersion?.knowledges ?? []) {
    map.set(row.knowledgeId, { name: row.knowledgeName, code: row.knowledgeCode, usable: row.usable, reason: row.unusableReason })
  }
  for (const sub of releaseWorkspace.value?.subagents ?? []) {
    for (const row of sub.latestVersion?.knowledges ?? []) {
      map.set(row.knowledgeId, { name: row.knowledgeName, code: row.knowledgeCode, usable: row.usable, reason: row.unusableReason })
    }
  }
  return map
})

const boundToolMetaMap = computed(() => {
  const map = new Map<string, { name: string; code: string; exposed: string; type: string; usable: boolean; reason: string | null }>()
  for (const row of detail.value?.latestVersion?.tools ?? []) {
    map.set(row.toolId, { name: row.toolName, code: row.toolCode, exposed: row.exposedName, type: row.toolType, usable: row.usable, reason: row.unusableReason })
  }
  for (const sub of releaseWorkspace.value?.subagents ?? []) {
    for (const row of sub.latestVersion?.tools ?? []) {
      map.set(row.toolId, { name: row.toolName, code: row.toolCode, exposed: row.exposedName, type: row.toolType, usable: row.usable, reason: row.unusableReason })
    }
  }
  return map
})

const boundSkillMetaMap = computed(() => {
  const map = new Map<string, { name: string; code: string; desc: string; usable: boolean; reason: string | null }>()
  for (const row of detail.value?.latestVersion?.skills ?? []) {
    map.set(row.skillId, { name: row.title, code: row.skillCode, desc: row.description, usable: row.usable, reason: row.unusableReason })
  }
  for (const sub of releaseWorkspace.value?.subagents ?? []) {
    for (const row of sub.latestVersion?.skills ?? []) {
      map.set(row.skillId, { name: row.title, code: row.skillCode, desc: row.description, usable: row.usable, reason: row.unusableReason })
    }
  }
  return map
})

const boundSubMetaMap = computed(() => {
  const map = new Map<string, { name: string; code: string; tenantId?: string }>()
  for (const row of detail.value?.latestVersion?.subagents ?? []) {
    map.set(row.subagentId, { name: row.subagentName, code: row.subagentCode })
  }
  for (const sub of releaseWorkspace.value?.subagents ?? []) {
    map.set(sub.agent.agentId, { name: sub.agent.agentName, code: sub.agent.agentCode, tenantId: sub.agent.tenantId })
  }
  return map
})

const availableKnowledgeOptions = computed(() => {
  const chosen = new Set(draftKnowledgeIds.value)
  return knowledgePool.value.filter(item => !chosen.has(item.knowledgeId))
})

const availableToolOptions = computed(() => {
  const chosen = new Set(draftToolIds.value)
  return toolPool.value.filter(item => !chosen.has(item.toolId))
})

const availableSkillOptions = computed(() => {
  const chosen = new Set(draftSkillIds.value)
  return skillPool.value.filter(item => !chosen.has(item.skillId))
})

const availableSubagentOptions = computed(() => {
  const chosen = new Set(draftSubagents.value.map(item => item.subagentId))
  return subagentPool.value.filter(item => !chosen.has(item.agentId))
})

const selectedKnowledgeRows = computed(() =>
  draftKnowledgeIds.value.map(id => {
    const opt = knowledgeMap.value.get(id)
    const fallback = boundKbMetaMap.value.get(id)
    return {
      knowledgeId: id,
      knowledgeName: opt?.knowledgeName || fallback?.name || id,
      knowledgeCode: opt?.knowledgeCode || fallback?.code || '—',
      tenantId: opt?.tenantId,
      description: opt?.description || '',
      usable: fallback ? fallback.usable : true,
      unusableReason: fallback?.reason ?? null,
    }
  }),
)

const selectedToolRows = computed(() =>
  draftToolIds.value.map(id => {
    const opt = toolMap.value.get(id)
    const fallback = boundToolMetaMap.value.get(id)
    const toolType = opt?.toolType || fallback?.type || ''
    return {
      toolId: id,
      toolName: opt?.toolName || fallback?.name || id,
      toolCode: opt?.toolCode || fallback?.code || '—',
      exposedName: opt?.exposedName || fallback?.exposed || '—',
      toolTypeLabel: toolType ? (toolTypeLabels[toolType as keyof typeof toolTypeLabels] || toolType) : '—',
      tenantId: opt?.tenantId,
      usable: fallback ? fallback.usable : true,
      unusableReason: fallback?.reason ?? null,
    }
  }),
)

const selectedSkillRows = computed(() =>
  draftSkillIds.value.map(id => {
    const opt = skillMap.value.get(id)
    const fallback = boundSkillMetaMap.value.get(id)
    return {
      skillId: id,
      title: opt?.title || fallback?.name || id,
      skillCode: opt?.skillCode || fallback?.code || '—',
      tenantId: opt?.tenantId,
      description: opt?.description || fallback?.desc || '',
      usable: fallback ? fallback.usable : true,
      unusableReason: fallback?.reason ?? null,
    }
  }),
)

function ensureSubagentBinding(subagentId: string): AgentReleaseBindings {
  if (!subagentBindings.value[subagentId]) {
    subagentBindings.value[subagentId] = { toolIds: [], skillIds: [], knowledgeIds: [] }
  }
  return subagentBindings.value[subagentId]
}

function subLabel(subagentId: string) {
  const opt = subagentMap.value.get(subagentId)
  const fallback = boundSubMetaMap.value.get(subagentId)
  return {
    name: opt?.agentName || fallback?.name || subagentId,
    code: opt?.agentCode || fallback?.code || '—',
  }
}

function kbName(id: string) {
  return knowledgeMap.value.get(id)?.knowledgeName || boundKbMetaMap.value.get(id)?.name || id
}

function toolName(id: string) {
  return toolMap.value.get(id)?.toolName || boundToolMetaMap.value.get(id)?.name || id
}

function skillName(id: string) {
  return skillMap.value.get(id)?.title || boundSkillMetaMap.value.get(id)?.name || id
}

function subCapabilitySummary(subagentId: string) {
  const b = ensureSubagentBinding(subagentId)
  return `知识库 ${b.knowledgeIds.length} · 工具 ${b.toolIds.length} · 技能 ${b.skillIds.length}`
}

function subAvailableKbs(subagentId: string) {
  const chosen = new Set(ensureSubagentBinding(subagentId).knowledgeIds)
  return knowledgePool.value.filter(item => !chosen.has(item.knowledgeId))
}

function subAvailableTools(subagentId: string) {
  const chosen = new Set(ensureSubagentBinding(subagentId).toolIds)
  return toolPool.value.filter(item => !chosen.has(item.toolId))
}

function subAvailableSkills(subagentId: string) {
  const chosen = new Set(ensureSubagentBinding(subagentId).skillIds)
  return skillPool.value.filter(item => !chosen.has(item.skillId))
}

function addKnowledge(id: string) {
  if (id && !draftKnowledgeIds.value.includes(id)) {
    draftKnowledgeIds.value = [...draftKnowledgeIds.value, id]
  }
  kbPicker.value = ''
}

function removeKnowledge(id: string) {
  draftKnowledgeIds.value = draftKnowledgeIds.value.filter(item => item !== id)
}

function addTool(id: string) {
  if (id && !draftToolIds.value.includes(id)) {
    draftToolIds.value = [...draftToolIds.value, id]
  }
  toolPicker.value = ''
}

function removeTool(id: string) {
  draftToolIds.value = draftToolIds.value.filter(item => item !== id)
}

function addSkill(id: string) {
  if (id && !draftSkillIds.value.includes(id)) {
    draftSkillIds.value = [...draftSkillIds.value, id]
  }
  skillPicker.value = ''
}

function removeSkill(id: string) {
  draftSkillIds.value = draftSkillIds.value.filter(item => item !== id)
}

function addSubagent(id: string) {
  if (id && !draftSubagents.value.some(item => item.subagentId === id)) {
    const sub = subagentMap.value.get(id)
    if (sub) {
      const takenNames = new Set(draftSubagents.value.map(item => item.delegationName))
      draftSubagents.value = [
        ...draftSubagents.value,
        {
          subagentId: sub.agentId,
          delegationName: uniqueDelegationName(sub, takenNames),
          delegationDescription: sub.description || `委派给 ${sub.agentName}`,
          displayAlias: sub.displayAlias || sub.agentName,
        },
      ]
      ensureSubagentBinding(sub.agentId)
      if (!expandedSubIds.value.includes(sub.agentId)) {
        expandedSubIds.value = [...expandedSubIds.value, sub.agentId]
      }
    }
  }
  subPicker.value = ''
}

function removeSubagent(subagentId: string) {
  draftSubagents.value = draftSubagents.value.filter(item => item.subagentId !== subagentId)
  delete subagentBindings.value[subagentId]
  expandedSubIds.value = expandedSubIds.value.filter(id => id !== subagentId)
}

function toggleSubExpand(subagentId: string) {
  if (expandedSubIds.value.includes(subagentId)) {
    expandedSubIds.value = expandedSubIds.value.filter(id => id !== subagentId)
  } else {
    expandedSubIds.value = [...expandedSubIds.value, subagentId]
  }
}

function addSubBinding(subagentId: string, kind: 'knowledgeIds' | 'toolIds' | 'skillIds', id: string) {
  if (!id) return
  const b = ensureSubagentBinding(subagentId)
  if (!b[kind].includes(id)) {
    b[kind] = [...b[kind], id]
  }
}

function removeSubBinding(subagentId: string, kind: 'knowledgeIds' | 'toolIds' | 'skillIds', id: string) {
  const b = ensureSubagentBinding(subagentId)
  b[kind] = b[kind].filter(item => item !== id)
}

const dirty = computed(() => {
  if (!detail.value) return false
  return currentSnapshot() !== initialSnapshot.value
})

function currentSnapshot(): string {
  const normalizedBindings = Object.fromEntries(
    Object.entries(subagentBindings.value)
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([key, value]) => [
        key,
        {
          toolIds: [...value.toolIds].sort(),
          skillIds: [...value.skillIds].sort(),
          knowledgeIds: [...value.knowledgeIds].sort(),
        },
      ]),
  )
  return JSON.stringify({
    subagents: draftSubagents.value,
    knowledgeIds: [...draftKnowledgeIds.value].sort(),
    toolIds: [...draftToolIds.value].sort(),
    skillIds: [...draftSkillIds.value].sort(),
    subagentBindings: normalizedBindings,
  })
}

function uniqueDelegationName(sub: SubagentOption, taken: Set<string>): string {
  const cleaned = (sub.agentCode || sub.agentId).toLowerCase().replace(/[^a-z0-9_]/g, '_')
  const base = (cleaned.startsWith('call_') ? cleaned : `call_${cleaned}`).slice(0, 44)
  let candidate = base
  let seq = 2
  while (taken.has(candidate) || candidate === 'ask_user') {
    candidate = `${base}_${seq++}`
  }
  return candidate
}

async function loadOptionsForTenant(tenantId?: string) {
  const [subs, knowledges, tools, skills] = await Promise.all([
    listSubagentOptions(tenantId).catch(() => [] as SubagentOption[]),
    listAgentKnowledgeOptions(tenantId).catch(() => [] as KnowledgeOption[]),
    listAgentToolOptions(tenantId).catch(() => [] as ToolOption[]),
    listAgentSkillOptions(tenantId).catch(() => [] as SkillOption[]),
  ])
  subagentPool.value = subs
  knowledgePool.value = knowledges
  toolPool.value = tools
  skillPool.value = skills
}

async function loadAll() {
  if (!canQuery.value) return
  loading.value = true
  try {
    await loadTenants()
    const agentList = await listAgents()
    masters.value = agentList.filter(item => item.agentType === 'MASTER')

    const queryAgentId = typeof route.query.agentId === 'string' ? route.query.agentId : ''
    if (!selectedMasterId.value && masters.value.length) {
      const fromQuery = queryAgentId ? masters.value.find(item => item.agentId === queryAgentId) : undefined
      const active = fromQuery ?? masters.value.find(item => item.activeForTenant) ?? masters.value[0]
      selectedMasterId.value = active.agentId
    }
    if (selectedMasterId.value) {
      previousMasterId.value = selectedMasterId.value
      await loadMasterWorkspace(selectedMasterId.value)
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function handleMasterChange(nextId: string) {
  if (nextId === previousMasterId.value) return
  if (dirty.value) {
    const ok = await confirmManagement('当前 Master 有未保存的关联改动，切换将丢弃这些改动，确认继续吗？', {
      danger: true,
      confirmText: '放弃并切换',
    })
    if (!ok) {
      selectedMasterId.value = previousMasterId.value
      return
    }
  }
  previousMasterId.value = nextId
  await loadMasterWorkspace(nextId)
}

async function loadMasterWorkspace(agentId: string) {
  if (!agentId) return
  workspaceLoading.value = true
  try {
    const workspace = await getAgentReleaseWorkspace(agentId)
    releaseWorkspace.value = workspace
    const data = workspace.master
    detail.value = data
    await loadOptionsForTenant(data.agent.tenantId)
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
    const nextBindings: Record<string, AgentReleaseBindings> = {}
    for (const item of workspace.subagents) {
      nextBindings[item.agent.agentId] = {
        toolIds: (item.latestVersion?.tools ?? []).map(row => row.toolId),
        skillIds: (item.latestVersion?.skills ?? []).map(row => row.skillId),
        knowledgeIds: (item.latestVersion?.knowledges ?? []).map(row => row.knowledgeId),
      }
    }
    for (const sub of draftSubagents.value) {
      if (!nextBindings[sub.subagentId]) {
        nextBindings[sub.subagentId] = { toolIds: [], skillIds: [], knowledgeIds: [] }
      }
    }
    subagentBindings.value = nextBindings
    expandedSubIds.value = []
    initialSnapshot.value = currentSnapshot()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    workspaceLoading.value = false
  }
}

async function fetchPreview(agentId: string): Promise<boolean> {
  if (!canPublish.value) {
    preview.value = null
    return false
  }
  try {
    preview.value = await previewPublishAgent(agentId)
    return true
  } catch (reason) {
    preview.value = null
    managementTips.error(`发布预检失败：${errorMessage(reason)}`)
    return false
  }
}

function validateDelegations(): string | null {
  const seen = new Set<string>()
  for (const item of draftSubagents.value) {
    const name = item.delegationName.trim()
    if (!name || !DELEGATION_NAME_PATTERN.test(name)) {
      return `子 Agent 委派名「${name || '空'}」格式不合法（仅允许 1～80 位字母、数字、下划线或短横线）`
    }
    if (name === 'ask_user') {
      return 'ask_user 是平台保留名称，请更换委派名'
    }
    if (seen.has(name)) {
      return `委派名称重复：${name}`
    }
    seen.add(name)
  }
  return null
}

async function saveDraftVersion(): Promise<boolean> {
  if (!detail.value || !canEdit.value) return false
  const validationError = validateDelegations()
  if (validationError) {
    managementTips.error(validationError)
    return false
  }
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
        delegation: { ...item, delegationName: item.delegationName.trim() },
        bindings: subagentBindings.value[item.subagentId] ?? { toolIds: [], skillIds: [], knowledgeIds: [] },
      })),
    }
    await saveAgentReleaseDraft(detail.value.agent.agentId, body)
    managementTips.success('已保存编排草稿（不影响当前线上生效版本）。')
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
  }
  const ok = await fetchPreview(detail.value.agent.agentId)
  if (!ok || !preview.value) return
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

async function rollbackToRelease(item: AgentReleaseSummary) {
  if (!detail.value || !canPublish.value) return
  const ok = await confirmManagement(`确认将线上生效版本切换/回滚为 R${item.releaseNo} 吗？`, {
    confirmText: '确认切换',
  })
  if (!ok) return
  publishing.value = true
  try {
    await activateAgentRelease(detail.value.agent.agentId, item.releaseId, detail.value.agent.revision)
    managementTips.success(`已切换生效版本为 R${item.releaseNo}。`)
    historyDialogOpen.value = false
    await loadAll()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    publishing.value = false
  }
}

async function offlineMaster() {
  if (!detail.value || !canPublish.value) return
  const ok = await confirmManagement(`确认下线「${detail.value.agent.agentName}」吗？下线后可停用或删除该 Master。`, {
    danger: true,
    confirmText: '确认下线',
  })
  if (!ok) return
  publishing.value = true
  try {
    await deactivateAgent(detail.value.agent.agentId, detail.value.agent.revision)
    managementTips.success('Master 已下线。')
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

onBeforeRouteLeave(async () => {
  if (!dirty.value) return true
  return confirmManagement('当前编排草稿尚未保存，确认离开本页面吗？', {
    danger: true,
    confirmText: '放弃并离开',
  })
})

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
      <!-- 顶部操作栏：单行对齐，固定选择器宽度 -->
      <div class="release-toolbar-card">
        <div class="release-toolbar-left">
          <span class="release-toolbar-label">当前发布对象</span>
          <ElSelect
            v-model="selectedMasterId"
            class="release-master-select"
            filterable
            placeholder="选择主 Agent"
            :disabled="loading || workspaceLoading"
            @change="id => handleMasterChange(String(id))"
          >
            <ElOption
              v-for="item in masters"
              :key="item.agentId"
              :label="`${item.agentName}（${item.agentCode}${tenantOptionSuffix(item.tenantId)}）`"
              :value="item.agentId"
            />
          </ElSelect>
          <ElTag v-if="selectedMaster?.activeForTenant" type="success" size="small" effect="dark">当前生效</ElTag>
          <ElTag v-if="selectedMaster?.currentReleaseNo" type="success" size="small" effect="plain">
            线上 R{{ selectedMaster.currentReleaseNo }}
          </ElTag>
          <ElTag v-if="isReadOnlyMaster" type="warning" size="small">全局共享 · 只读</ElTag>
          <ElTag v-if="dirty" type="warning" size="small" effect="plain">有未保存变更</ElTag>
        </div>
        <div class="release-toolbar-right">
          <ElButton
            v-if="selectedMaster"
            native-type="button"
            @click="historyDialogOpen = true"
          >
            发布历史（{{ detail?.releases.length ?? 0 }}）
          </ElButton>
          <ElButton native-type="button" :loading="loading || workspaceLoading" @click="loadAll">刷新</ElButton>
          <ElButton
            v-if="canPublish && selectedMaster?.activeForTenant"
            type="danger"
            plain
            native-type="button"
            :loading="publishing"
            @click="offlineMaster"
          >
            下线
          </ElButton>
          <ElButton
            v-if="canEdit && selectedMaster"
            native-type="button"
            :loading="saving"
            :disabled="!dirty"
            @click="saveDraftVersion"
          >
            保存草稿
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

      <!-- 全宽五段纯列表组件编排区 -->
      <div v-else class="release-stack" v-loading="workspaceLoading">
        <!-- 01 主 Agent 组件 -->
        <section class="release-sec-card">
          <div class="release-sec-head">
            <div class="release-sec-title-wrap">
              <span class="mp-sec-num">01</span>
              <h2 class="release-sec-title">主 Agent</h2>
              <span class="release-sec-meta">作为本次发布的根组件，通过上方下拉切换</span>
            </div>
            <span class="release-sec-count">已选 <strong>{{ masterRows.length }}</strong> 个</span>
          </div>
          <ElTable :data="masterRows" class="release-table">
            <ElTableColumn label="Agent 名称" min-width="190">
              <template #default="{ row }">
                <strong class="release-name-text">{{ row.agent.agentName }}</strong>
              </template>
            </ElTableColumn>
            <ElTableColumn label="编码" min-width="175" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ row.agent.agentCode }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="所属范围" min-width="130">
              <template #default="{ row }">
                <ElTag v-if="isGlobalTenant(row.agent.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
                <span v-else>{{ tenantNameOf(row.agent.tenantId) }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="对话模型" min-width="170" show-overflow-tooltip>
              <template #default="{ row }">
                <span>{{ row.latestVersion?.modelName || '企业默认模型' }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="提示词模式" min-width="130">
              <template #default="{ row }">
                <ElTag size="small" type="primary" effect="plain">
                  {{ row.latestVersion?.promptMode === 'MARKDOWN' ? '整体 Markdown' : '结构化分块' }}
                </ElTag>
              </template>
            </ElTableColumn>
            <!-- @vue-generic {AgentDetail} -->
            <ElTableColumn label="版本 / 状态" min-width="140">
              <template #default="{ row }: { row: AgentDetail }">
                <ElTag
                  size="small"
                  :type="row.agent.latestReadiness === 'READY' ? 'success' : 'warning'"
                  effect="plain"
                >
                  v{{ row.agent.latestVersionNo }} · {{ readinessLabels[row.agent.latestReadiness] }}
                </ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn label="操作" width="120" align="right">
              <template #default="{ row }">
                <ElButton
                  link
                  type="primary"
                  native-type="button"
                  @click="router.push(`/management/agents/${row.agent.agentId}`)"
                >
                  {{ canEdit ? '编辑 Agent' : '查看 Agent' }}
                </ElButton>
              </template>
            </ElTableColumn>
          </ElTable>
        </section>

        <!-- 02 关联知识库 -->
        <section class="release-sec-card">
          <div class="release-sec-head">
            <div class="release-sec-title-wrap">
              <span class="mp-sec-num">02</span>
              <h2 class="release-sec-title">关联知识库</h2>
              <span class="release-sec-meta">已选 <strong>{{ draftKnowledgeIds.length }}</strong> 个</span>
            </div>
            <ElSelect
              v-if="canEdit"
              v-model="kbPicker"
              class="release-picker"
              filterable
              :disabled="!availableKnowledgeOptions.length"
              :placeholder="availableKnowledgeOptions.length ? '+ 选择并添加知识库' : '已全部关联'"
              @change="id => addKnowledge(String(id))"
            >
              <ElOption
                v-for="item in availableKnowledgeOptions"
                :key="item.knowledgeId"
                :label="`${item.knowledgeName}（${item.knowledgeCode}${tenantOptionSuffix(item.tenantId)}）`"
                :value="item.knowledgeId"
              />
            </ElSelect>
          </div>
          <ElTable v-if="selectedKnowledgeRows.length" :data="selectedKnowledgeRows" class="release-table">
            <ElTableColumn prop="knowledgeName" label="知识库名称" min-width="200">
              <template #default="{ row }">
                <strong class="release-name-text">{{ row.knowledgeName }}</strong>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="knowledgeCode" label="编码" min-width="175" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ row.knowledgeCode }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="所属范围" min-width="130">
              <template #default="{ row }">
                <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
                <span v-else-if="row.tenantId">{{ tenantNameOf(row.tenantId) }}</span>
                <span v-else class="release-muted">—</span>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="description" label="说明" min-width="220" show-overflow-tooltip>
              <template #default="{ row }">
                <span>{{ row.description || '—' }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="状态" min-width="120">
              <template #default="{ row }">
                <ElTag size="small" :type="row.usable ? 'success' : 'danger'" effect="plain">
                  {{ row.usable ? '已启用' : (row.unusableReason || '不可用') }}
                </ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn v-if="canEdit" label="操作" width="100" align="right">
              <template #default="{ row }">
                <ElButton link type="danger" native-type="button" @click="removeKnowledge(row.knowledgeId)">移除</ElButton>
              </template>
            </ElTableColumn>
          </ElTable>
          <div v-else class="release-empty-strip">暂未关联知识库，请从右上角下拉选择</div>
        </section>

        <!-- 03 关联工具 -->
        <section class="release-sec-card">
          <div class="release-sec-head">
            <div class="release-sec-title-wrap">
              <span class="mp-sec-num">03</span>
              <h2 class="release-sec-title">关联工具</h2>
              <span class="release-sec-meta">已选 <strong>{{ draftToolIds.length }}</strong> 个 · 仅展示外部 HTTP / MCP 工具</span>
            </div>
            <ElSelect
              v-if="canEdit"
              v-model="toolPicker"
              class="release-picker"
              filterable
              :disabled="!availableToolOptions.length"
              :placeholder="availableToolOptions.length ? '+ 选择并添加工具' : '已全部关联'"
              @change="id => addTool(String(id))"
            >
              <ElOption
                v-for="item in availableToolOptions"
                :key="item.toolId"
                :label="`${item.toolName}（${item.exposedName}${tenantOptionSuffix(item.tenantId)}）`"
                :value="item.toolId"
              />
            </ElSelect>
          </div>
          <ElTable v-if="selectedToolRows.length" :data="selectedToolRows" class="release-table">
            <ElTableColumn prop="toolName" label="工具名称" min-width="190">
              <template #default="{ row }">
                <strong class="release-name-text">{{ row.toolName }}</strong>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="toolCode" label="编码" min-width="175" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ row.toolCode }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="exposedName" label="模型工具名" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ row.exposedName }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="toolTypeLabel" label="类型" min-width="100">
              <template #default="{ row }">
                <ElTag size="small" type="info" effect="plain">{{ row.toolTypeLabel }}</ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn label="所属范围" min-width="130">
              <template #default="{ row }">
                <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
                <span v-else-if="row.tenantId">{{ tenantNameOf(row.tenantId) }}</span>
                <span v-else class="release-muted">—</span>
              </template>
            </ElTableColumn>
            <ElTableColumn v-if="canEdit" label="操作" width="100" align="right">
              <template #default="{ row }">
                <ElButton link type="danger" native-type="button" @click="removeTool(row.toolId)">移除</ElButton>
              </template>
            </ElTableColumn>
          </ElTable>
          <div v-else class="release-empty-strip">暂未关联工具，请从右上角下拉选择</div>
        </section>

        <!-- 04 关联技能 -->
        <section class="release-sec-card">
          <div class="release-sec-head">
            <div class="release-sec-title-wrap">
              <span class="mp-sec-num">04</span>
              <h2 class="release-sec-title">关联技能</h2>
              <span class="release-sec-meta">已选 <strong>{{ draftSkillIds.length }}</strong> 个</span>
            </div>
            <ElSelect
              v-if="canEdit"
              v-model="skillPicker"
              class="release-picker"
              filterable
              :disabled="!availableSkillOptions.length"
              :placeholder="availableSkillOptions.length ? '+ 选择并添加技能' : '已全部关联'"
              @change="id => addSkill(String(id))"
            >
              <ElOption
                v-for="item in availableSkillOptions"
                :key="item.skillId"
                :label="`${item.title}（${item.skillCode}${tenantOptionSuffix(item.tenantId)}）`"
                :value="item.skillId"
              />
            </ElSelect>
          </div>
          <ElTable v-if="selectedSkillRows.length" :data="selectedSkillRows" class="release-table">
            <ElTableColumn prop="title" label="技能名称" min-width="200">
              <template #default="{ row }">
                <strong class="release-name-text">{{ row.title }}</strong>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="skillCode" label="编码" min-width="175" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ row.skillCode }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="所属范围" min-width="130">
              <template #default="{ row }">
                <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
                <span v-else-if="row.tenantId">{{ tenantNameOf(row.tenantId) }}</span>
                <span v-else class="release-muted">—</span>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="description" label="说明" min-width="220" show-overflow-tooltip>
              <template #default="{ row }">
                <span>{{ row.description || '—' }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="状态" min-width="120">
              <template #default="{ row }">
                <ElTag size="small" :type="row.usable ? 'success' : 'danger'" effect="plain">
                  {{ row.usable ? '已启用' : (row.unusableReason || '不可用') }}
                </ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn v-if="canEdit" label="操作" width="100" align="right">
              <template #default="{ row }">
                <ElButton link type="danger" native-type="button" @click="removeSkill(row.skillId)">移除</ElButton>
              </template>
            </ElTableColumn>
          </ElTable>
          <div v-else class="release-empty-strip">暂未关联技能，请从右上角下拉选择</div>
        </section>

        <!-- 05 关联子 Agent -->
        <section class="release-sec-card">
          <div class="release-sec-head">
            <div class="release-sec-title-wrap">
              <span class="mp-sec-num">05</span>
              <h2 class="release-sec-title">关联子 Agent</h2>
              <span class="release-sec-meta">已选 <strong>{{ draftSubagents.length }}</strong> 个 · 专属能力仅在当前主 Agent 内生效</span>
            </div>
            <ElSelect
              v-if="canEdit"
              v-model="subPicker"
              class="release-picker"
              filterable
              :disabled="!availableSubagentOptions.length"
              :placeholder="availableSubagentOptions.length ? '+ 选择并添加子 Agent' : '已全部关联'"
              @change="id => addSubagent(String(id))"
            >
              <ElOption
                v-for="item in availableSubagentOptions"
                :key="item.agentId"
                :label="`${item.agentName}（${item.agentCode}${tenantOptionSuffix(item.tenantId)}）`"
                :value="item.agentId"
              />
            </ElSelect>
          </div>
          <ElTable
            v-if="draftSubagents.length"
            :data="draftSubagents"
            row-key="subagentId"
            :expand-row-keys="expandedSubIds"
            class="release-table release-sub-table"
          >
            <ElTableColumn type="expand" width="1">
              <template #default="{ row }">
                <div class="release-sub-expand">
                  <div class="release-sub-cap-grid">
                    <!-- 专属知识库 -->
                    <div class="release-sub-cap-box">
                      <div class="release-sub-cap-head">
                        <strong>专属知识库（{{ ensureSubagentBinding(row.subagentId).knowledgeIds.length }}）</strong>
                      </div>
                      <ElSelect
                        v-if="canEdit"
                        model-value=""
                        filterable
                        size="small"
                        class="release-sub-picker"
                        :disabled="!subAvailableKbs(row.subagentId).length"
                        :placeholder="subAvailableKbs(row.subagentId).length ? '+ 添加知识库' : '已全部关联'"
                        @change="id => addSubBinding(row.subagentId, 'knowledgeIds', String(id))"
                      >
                        <ElOption
                          v-for="item in subAvailableKbs(row.subagentId)"
                          :key="item.knowledgeId"
                          :label="item.knowledgeName"
                          :value="item.knowledgeId"
                        />
                      </ElSelect>
                      <div v-if="ensureSubagentBinding(row.subagentId).knowledgeIds.length" class="release-sub-cap-list">
                        <div
                          v-for="id in ensureSubagentBinding(row.subagentId).knowledgeIds"
                          :key="id"
                          class="release-sub-cap-row"
                        >
                          <span class="release-sub-cap-name">{{ kbName(id) }}</span>
                          <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeSubBinding(row.subagentId, 'knowledgeIds', id)">移除</ElButton>
                        </div>
                      </div>
                      <div v-else class="release-sub-cap-empty">未绑定</div>
                    </div>

                    <!-- 专属工具 -->
                    <div class="release-sub-cap-box">
                      <div class="release-sub-cap-head">
                        <strong>专属工具（{{ ensureSubagentBinding(row.subagentId).toolIds.length }}）</strong>
                      </div>
                      <ElSelect
                        v-if="canEdit"
                        model-value=""
                        filterable
                        size="small"
                        class="release-sub-picker"
                        :disabled="!subAvailableTools(row.subagentId).length"
                        :placeholder="subAvailableTools(row.subagentId).length ? '+ 添加工具' : '已全部关联'"
                        @change="id => addSubBinding(row.subagentId, 'toolIds', String(id))"
                      >
                        <ElOption
                          v-for="item in subAvailableTools(row.subagentId)"
                          :key="item.toolId"
                          :label="item.toolName"
                          :value="item.toolId"
                        />
                      </ElSelect>
                      <div v-if="ensureSubagentBinding(row.subagentId).toolIds.length" class="release-sub-cap-list">
                        <div
                          v-for="id in ensureSubagentBinding(row.subagentId).toolIds"
                          :key="id"
                          class="release-sub-cap-row"
                        >
                          <span class="release-sub-cap-name">{{ toolName(id) }}</span>
                          <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeSubBinding(row.subagentId, 'toolIds', id)">移除</ElButton>
                        </div>
                      </div>
                      <div v-else class="release-sub-cap-empty">未绑定</div>
                    </div>

                    <!-- 专属技能 -->
                    <div class="release-sub-cap-box">
                      <div class="release-sub-cap-head">
                        <strong>专属技能（{{ ensureSubagentBinding(row.subagentId).skillIds.length }}）</strong>
                      </div>
                      <ElSelect
                        v-if="canEdit"
                        model-value=""
                        filterable
                        size="small"
                        class="release-sub-picker"
                        :disabled="!subAvailableSkills(row.subagentId).length"
                        :placeholder="subAvailableSkills(row.subagentId).length ? '+ 添加技能' : '已全部关联'"
                        @change="id => addSubBinding(row.subagentId, 'skillIds', String(id))"
                      >
                        <ElOption
                          v-for="item in subAvailableSkills(row.subagentId)"
                          :key="item.skillId"
                          :label="item.title"
                          :value="item.skillId"
                        />
                      </ElSelect>
                      <div v-if="ensureSubagentBinding(row.subagentId).skillIds.length" class="release-sub-cap-list">
                        <div
                          v-for="id in ensureSubagentBinding(row.subagentId).skillIds"
                          :key="id"
                          class="release-sub-cap-row"
                        >
                          <span class="release-sub-cap-name">{{ skillName(id) }}</span>
                          <ElButton v-if="canEdit" link type="danger" size="small" native-type="button" @click="removeSubBinding(row.subagentId, 'skillIds', id)">移除</ElButton>
                        </div>
                      </div>
                      <div v-else class="release-sub-cap-empty">未绑定</div>
                    </div>
                  </div>
                </div>
              </template>
            </ElTableColumn>

            <ElTableColumn label="子 Agent 名称" min-width="160">
              <template #default="{ row }">
                <strong class="release-name-text">{{ subLabel(row.subagentId).name }}</strong>
              </template>
            </ElTableColumn>
            <ElTableColumn label="编码" min-width="165" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="release-code-text">{{ subLabel(row.subagentId).code }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="委派工具名" min-width="190">
              <template #default="{ row }">
                <ElInput v-model="row.delegationName" size="small" :disabled="!canEdit" placeholder="例如 call_order_sub" />
              </template>
            </ElTableColumn>
            <ElTableColumn label="委派职责说明" min-width="220">
              <template #default="{ row }">
                <ElInput v-model="row.delegationDescription" size="small" :disabled="!canEdit" placeholder="主 Agent 据此判断何时委派" />
              </template>
            </ElTableColumn>
            <ElTableColumn label="专属能力" min-width="180">
              <template #default="{ row }">
                <span class="release-cap-summary">{{ subCapabilitySummary(row.subagentId) }}</span>
              </template>
            </ElTableColumn>
            <ElTableColumn label="操作" width="170" align="right">
              <template #default="{ row }">
                <div class="release-row-actions">
                  <ElButton link type="primary" native-type="button" @click="toggleSubExpand(row.subagentId)">
                    {{ expandedSubIds.includes(row.subagentId) ? '收起能力' : '配置专属能力' }}
                  </ElButton>
                  <ElButton v-if="canEdit" link type="danger" native-type="button" @click="removeSubagent(row.subagentId)">移除</ElButton>
                </div>
              </template>
            </ElTableColumn>
          </ElTable>
          <div v-else class="release-empty-strip">暂未关联子 Agent，请从右上角下拉选择</div>
        </section>
      </div>
    </template>

    <!-- 发布历史弹窗 -->
    <ManagementDialog
      v-if="historyDialogOpen"
      :title="`发布历史 · ${selectedMaster?.agentName || ''}`"
      :busy="publishing"
      :dirty="false"
      :wide="true"
      @close="historyDialogOpen = false"
    >
      <ElTable v-if="detail?.releases.length" :data="detail.releases" class="release-table">
        <ElTableColumn label="版本号" width="100">
          <template #default="{ row }">
            <strong class="release-name-text">R{{ row.releaseNo }}</strong>
          </template>
        </ElTableColumn>
        <ElTableColumn label="发布时间" min-width="180">
          <template #default="{ row }">
            <span>{{ formatTime(row.publishedAt) }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn label="状态" width="120">
          <template #default="{ row }">
            <ElTag v-if="row.current" type="success" size="small" effect="plain">当前生效</ElTag>
            <ElTag v-else type="info" size="small" effect="plain">历史版本</ElTag>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {AgentReleaseSummary} -->
        <ElTableColumn label="操作" width="200" align="right">
          <template #default="{ row }: { row: AgentReleaseSummary }">
            <div class="release-row-actions">
              <ElButton link type="primary" native-type="button" @click="openReleaseSnapshot(row)">查看快照</ElButton>
              <ElButton
                v-if="!row.current && canPublish"
                link
                type="primary"
                native-type="button"
                :disabled="publishing"
                @click="rollbackToRelease(row)"
              >
                切至此版本
              </ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ElTable>
      <ElEmpty v-else description="尚未发布过正式版本" :image-size="48" />
    </ManagementDialog>

    <!-- 确认发布弹窗（点击发布上线时触发校验与定格清单） -->
    <ManagementDialog
      v-if="publishDialogOpen && preview"
      title="确认发布新版本"
      :busy="publishing"
      :dirty="false"
      :wide="true"
      @close="publishDialogOpen = false"
    >
      <div class="management-form">
        <div class="management-field">
          <div class="management-field-label">发布对象：{{ preview.agentName }}</div>
          <div class="management-field-hint">发布后将把当前关联的主 Agent、子 Agent、知识库、工具与技能定格为不可变发布快照并立即生效。</div>
        </div>
        <div v-if="preview.errors.length" class="release-error-box">
          <div class="release-error-title">存在阻塞项，暂无法发布：</div>
          <ul>
            <li v-for="err in preview.errors" :key="err">{{ err }}</li>
          </ul>
        </div>
        <ElTable v-else-if="preview.dependencies.length" :data="preview.dependencies" class="release-table" max-height="360">
          <ElTableColumn prop="resourceName" label="组件名称" min-width="200">
            <template #default="{ row }">
              <strong class="release-name-text">{{ row.resourceName }}</strong>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {AgentPublishDependency} -->
          <ElTableColumn label="组件类型" width="120">
            <template #default="{ row }: { row: AgentPublishDependency }">
              <ElTag size="small" effect="plain">{{ kindLabels[row.resourceKind] || row.resourceKind }}</ElTag>
            </template>
          </ElTableColumn>
          <ElTableColumn prop="scope" label="依赖来源" min-width="180" show-overflow-tooltip />
        </ElTable>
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

    <!-- 发布快照只读详情弹窗 -->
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
          <div class="management-field-label">{{ releaseDetail.masterName }}</div>
          <div class="management-field-hint">
            发布时间：{{ formatTime(releaseDetail.publishedAt) }}
            <template v-if="releaseDetail.modelName"> · 模型：{{ releaseDetail.modelName }}</template>
          </div>
        </div>
        <div v-if="releaseDetail.systemPrompt" class="release-snapshot-box">
          <div class="release-snapshot-title">定格系统提示词</div>
          <pre class="release-snapshot-pre">{{ releaseDetail.systemPrompt }}</pre>
        </div>
        <div class="management-form-grid">
          <div class="release-snapshot-box">
            <div class="release-snapshot-title">定格子 Agent（{{ releaseDetail.subagents.length }}）</div>
            <div v-if="releaseDetail.subagents.length" class="release-snapshot-list">
              <div v-for="sub in releaseDetail.subagents" :key="sub.subagentId" class="release-snapshot-row">
                <strong>{{ sub.subagentName }}</strong>
                <span class="release-muted">{{ sub.delegationName }}</span>
              </div>
            </div>
            <div v-else class="release-muted">无</div>
          </div>
          <div class="release-snapshot-box">
            <div class="release-snapshot-title">定格知识库（{{ releaseDetail.knowledges?.length ?? 0 }}）</div>
            <div v-if="releaseDetail.knowledges?.length" class="release-snapshot-list">
              <div v-for="kb in releaseDetail.knowledges" :key="kb.knowledgeId" class="release-snapshot-row">
                <strong>{{ kb.knowledgeName }}</strong>
                <span class="release-muted">{{ kb.knowledgeCode }}</span>
              </div>
            </div>
            <div v-else class="release-muted">无</div>
          </div>
          <div class="release-snapshot-box" style="grid-column: 1 / -1">
            <div class="release-snapshot-title">定格工具与技能（{{ releaseDetail.tools.length + (releaseDetail.skills?.length ?? 0) }}）</div>
            <div v-if="releaseDetail.tools.length || releaseDetail.skills?.length" class="release-snapshot-list">
              <div v-for="tool in releaseDetail.tools" :key="tool.toolId" class="release-snapshot-row">
                <strong>{{ tool.toolName }}</strong>
                <span class="release-muted">工具 · {{ tool.exposedName }}</span>
              </div>
              <div v-for="skill in (releaseDetail.skills ?? [])" :key="skill.skillId" class="release-snapshot-row">
                <strong>{{ skill.title }}</strong>
                <span class="release-muted">技能 · {{ skill.skillCode }}</span>
              </div>
            </div>
            <div v-else class="release-muted">无</div>
          </div>
        </div>
      </div>
    </ManagementDialog>
  </ManagementShell>
</template>

<style scoped>
.release-toolbar-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 16px;
  padding: 12px 20px;
  background: #ffffff;
  border: 1px solid #eaecf0;
  border-radius: 14px;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.04);
}
.release-toolbar-left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.release-toolbar-label {
  font-size: 13px;
  font-weight: 500;
  color: #475467;
  white-space: nowrap;
}
.release-toolbar-card :deep(.el-select.release-master-select) {
  width: 290px;
  flex: 0 0 290px;
}
.release-toolbar-right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.release-toolbar-right :deep(.el-button + .el-button) {
  margin-left: 0;
}

.release-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
  width: 100%;
  min-width: 0;
}
.release-sec-card {
  background: #ffffff;
  border: 1px solid #eaecf0;
  border-radius: 14px;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.04);
  overflow: hidden;
}
.release-sec-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding: 14px 20px;
}
.release-sec-title-wrap {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.release-sec-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #101828;
  line-height: 1.4;
}
.release-sec-meta {
  font-size: 12.5px;
  color: #667085;
}
.release-sec-count {
  font-size: 12.5px;
  color: #667085;
  white-space: nowrap;
}
.release-sec-head :deep(.el-select.release-picker) {
  width: 260px;
  flex: 0 0 260px;
}

.release-table {
  width: 100%;
  --el-table-border-color: #e7ebf2;
  --el-table-header-bg-color: #f5f7fa;
  --el-table-row-hover-bg-color: #f8fafc;
}
.release-table :deep(.el-table__header-wrapper th.el-table__cell) {
  padding: 10px 0;
  font-size: 12.5px;
  font-weight: 600;
  color: #606266;
  border-top: 1px solid #e7ebf2;
}
.release-table :deep(.el-table__body-wrapper td.el-table__cell) {
  padding: 11px 0;
  font-size: 13px;
  color: #262626;
}
.release-table :deep(.cell) {
  padding: 0 16px;
}
.release-sub-table :deep(.el-table__expand-column .cell) {
  padding: 0;
}
.release-sub-table :deep(.el-table__expand-icon) {
  display: none;
}

.release-name-text {
  font-weight: 500;
  color: #101828;
}
.release-code-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12.5px;
  color: #475467;
}
.release-cap-summary {
  font-size: 12.5px;
  color: #475467;
  white-space: nowrap;
}
.release-muted {
  font-size: 12.5px;
  color: #98a2b3;
}
.release-row-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  white-space: nowrap;
}
.release-row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.release-empty-strip {
  padding: 18px 20px;
  border-top: 1px solid #e7ebf2;
  text-align: center;
  font-size: 12.5px;
  color: #98a2b3;
}

/* 子 Agent 专属能力展开区 */
.release-sub-expand {
  padding: 12px 20px 16px;
  background: #fafbfc;
}
.release-sub-cap-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.release-sub-cap-box {
  background: #ffffff;
  border: 1px solid #eaecf0;
  border-radius: 10px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}
.release-sub-cap-head {
  font-size: 12.5px;
  color: #101828;
}
.release-sub-cap-box :deep(.el-select.release-sub-picker) {
  width: 100%;
}
.release-sub-cap-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.release-sub-cap-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 0;
  border-top: 1px solid #f2f4f7;
  font-size: 12.5px;
}
.release-sub-cap-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #344054;
}
.release-sub-cap-empty {
  font-size: 12px;
  color: #98a2b3;
  padding: 4px 0;
}

/* 弹窗内部块 */
.release-error-box {
  border: 1px solid #fecdca;
  background: #fef3f2;
  color: #b42318;
  border-radius: 8px;
  padding: 12px 14px;
  font-size: 12.5px;
}
.release-error-title {
  font-weight: 600;
  margin-bottom: 6px;
}
.release-error-box ul {
  margin: 0;
  padding-left: 18px;
  line-height: 1.6;
}
.release-snapshot-box {
  border: 1px solid #eaecf0;
  background: #fafbfc;
  border-radius: 10px;
  padding: 12px;
}
.release-snapshot-title {
  font-size: 12.5px;
  font-weight: 600;
  color: #101828;
  margin-bottom: 8px;
}
.release-snapshot-pre {
  margin: 0;
  white-space: pre-wrap;
  font-size: 12px;
  line-height: 1.6;
  max-height: 180px;
  overflow: auto;
  color: #344054;
}
.release-snapshot-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.release-snapshot-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 10px;
  background: #ffffff;
  border: 1px solid #eaecf0;
  border-radius: 8px;
  font-size: 12.5px;
}

@media (max-width: 1100px) {
  .release-sub-cap-grid {
    grid-template-columns: 1fr;
  }
  .release-toolbar-card :deep(.el-select.release-master-select),
  .release-sec-head :deep(.el-select.release-picker) {
    width: 100%;
    flex: 1 1 220px;
  }
}
</style>
