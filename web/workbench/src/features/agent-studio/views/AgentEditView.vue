<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import {
  ElButton,
  ElInput,
  ElInputNumber,
  ElOption,
  ElRadioButton,
  ElRadioGroup,
  ElSelect,
  ElTag,
} from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  createAgent,
  getAgentWorkspace,
  listAgentModelOptions,
  listAgentToolOptions,
  listSubagentOptions,
  saveAgent,
} from '../api/agentConfigApi'
import { listSkills } from '../../skill/api/skillApi'
import { listKnowledges } from '../../knowledge/api/knowledgeApi'
import type { Knowledge } from '../../knowledge/model/knowledge'
import type { Skill } from '../../skill/model/skill'
import type {
  AgentDelegationDraft,
  AgentDetail,
  AgentType,
  ModelOption,
  PromptSections,
  SubagentOption,
  ToolOption,
} from '../model/agentConfig'
import {
  agentTypeLabels,
  agentTypes,
  configStatusLabels,
  configStatusTones,
  DELEGATION_NAME_PATTERN,
  DESCRIPTION_LIMIT,
  emptyPromptSections,
  MAX_ITERS_LIMIT,
  publishStateLabels,
  publishStateTones,
  readinessLabels,
  readinessTones,
  sanitizeIdentifier,
  uniqueIdentifier,
  versionLabel,
} from '../model/agentConfigLabels'
import { tagType } from '../../../layouts/management/model/elementTheme'
import { toolCard } from '../model/agentBindings'
import { useEditorState } from '../../../layouts/management/composables/useEditorState'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'
import SectionedEditorLayout, { type AsideMetaItem, type EditorSectionAnchor } from '../../../layouts/management/components/SectionedEditorLayout.vue'
import ConfigReadonlyCards from '../components/ConfigReadonlyCards.vue'
import PromptSectionsEditor from '../components/PromptSectionsEditor.vue'
import ToolPickerDialog from '../components/ToolPickerDialog.vue'
import SubagentPickerDialog from '../components/SubagentPickerDialog.vue'
import UsageTable from '../components/UsageTable.vue'

/**
 * Agent 分步聚焦编辑页（方案 3）：1. 基础信息 → 2. 系统提示词 → 3. 工具与 Sub → 4. 版本与发布。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()

const canEdit = computed(() => access.can('management:agent:edit'))
const agentId = computed(() => {
  const raw = route.params.id ? String(route.params.id) : ''
  return raw && raw !== 'new' ? raw : null
})
const isCreate = computed(() => !agentId.value)

const readonlyView = ref(!isCreate.value && route.query.mode !== 'edit')
const detail = ref<AgentDetail | null>(null)
const toolOptions = ref<ToolOption[]>([])
const skillOptions = ref<Skill[]>([])
const knowledgeOptions = ref<Knowledge[]>([])
const subagentOptions = ref<SubagentOption[]>([])
const modelOptions = ref<ModelOption[]>([])
const loading = ref(false)
const busy = ref(false)
const showToolPicker = ref(false)
const showSubPicker = ref(false)

watch(
  () => [isCreate.value, route.query.mode],
  ([creating, mode]) => {
    readonlyView.value = !creating && mode !== 'edit'
  },
)


const initialType: AgentType = route.query.type === 'SUB_AGENT' ? 'SUB_AGENT' : 'MASTER'
const form = ref({
  agentName: '',
  displayAlias: '',
  agentType: initialType as AgentType,
  description: '',
  promptSections: emptyPromptSections() as PromptSections,
  maxIters: null as number | null,
  modelId: '',
  toolIds: [] as string[],
  skillIds: [] as string[],
  knowledgeIds: [] as string[],
  subagents: [] as AgentDelegationDraft[],
})

const { dirty, markClean, resetDirty } = useEditorState(() => JSON.stringify(form.value))

const title = computed(() => (isCreate.value ? '创建 Agent' : detail.value?.agent.agentName || 'Agent'))
const isMaster = computed(() => form.value.agentType === 'MASTER')

const sections = computed<EditorSectionAnchor[]>(() => [
  { key: 'basic', no: '01', label: '基础信息' },
  { key: 'prompt', no: '02', label: '结构化系统提示词' },
  { key: 'advanced', no: '03', label: '运行参数' },
  { key: 'usages', no: '04', label: '下游引用关系', hidden: isCreate.value || isMaster.value },
])

const readinessChecks = computed(() => {
  const checks = [
    { label: 'Agent 名称', ok: Boolean(form.value.agentName.trim()) },
    { label: '角色与定位（Role）', ok: Boolean(form.value.promptSections.role.trim()) },
    { label: '核心目标（Goal）', ok: Boolean(form.value.promptSections.goal.trim()) },
  ]
  if (!isMaster.value) {
    checks.push({ label: '职责描述（供主 Agent 委派）', ok: Boolean(form.value.description.trim()) })
  }
  return checks
})
const readinessDone = computed(() => readinessChecks.value.filter(c => c.ok).length)
const missingItems = computed(() => readinessChecks.value.filter(c => !c.ok).map(c => c.label))

const isStandalone = computed(() => isMaster.value && !form.value.toolIds.length && !form.value.skillIds.length && !form.value.subagents.length)

const asideMeta = computed<AsideMetaItem[]>(() => {
  const items: AsideMetaItem[] = [
    { label: '组件编码', value: detail.value?.agent.agentCode || '保存后自动生成', code: Boolean(detail.value?.agent.agentCode) },
    { label: '当前版本', value: detail.value ? versionLabel(detail.value.agent.latestVersionNo) : 'v1（待创建）' },
  ]
  if (isMaster.value) {
    items.push({
      label: '运行模式',
      value: isStandalone.value ? '独立对话模式（无组件）' : `协同编排（${form.value.toolIds.length} 工具 · ${form.value.skillIds.length} 技能 · ${form.value.subagents.length} Sub）`,
    })
    items.push({
      label: '线上快照',
      value: detail.value?.agent.currentReleaseNo != null ? `Release #${detail.value.agent.currentReleaseNo}` : '尚未发布',
    })
  }
  return items
})

const agentTips = computed(() =>
  isMaster.value
    ? [
        '此处只维护 Agent 本身的基础信息、模型与系统提示词。',
        '子 Agent、知识库、工具与技能的关联及正式上线统一在「版本发布」页面配置。',
        '保存只产生新配置版本，不会覆盖已发布的线上快照，也不会丢失已有组件关联。',
      ]
    : [
        'Sub 必须填写“职责描述”，主 Agent 会据此判断何时委派该子智能体。',
        'Sub 保存即产生新版本，不可独立发布，需被主 Agent 关联后随主 Agent 一并定格。',
      ],
)

const latestToolBindings = computed(() => detail.value?.latestVersion?.tools ?? [])

const toolCards = computed(() =>
  form.value.toolIds.map(id => toolCard(id, toolOptions.value, latestToolBindings.value)),
)

function delegationNameError(index: number): string {
  const name = form.value.subagents[index]?.delegationName.trim() ?? ''
  if (!name) return '请填写委派名称'
  if (!DELEGATION_NAME_PATTERN.test(name)) return '仅支持 1～80 位字母、数字、下划线或连字符'
  if (name === 'ask_user') return 'ask_user 是平台保留名称'
  if (toolCards.value.some(card => card.exposedName === name)) return '与已绑定工具的模型工具名冲突'
  const sameCount = form.value.subagents.filter(item => item.delegationName.trim() === name).length
  if (sameCount > 1) return '委派名称重复'
  return ''
}

function applyDetail(data: AgentDetail) {
  detail.value = data
  const latest = data.latestVersion
  form.value = {
    agentName: data.agent.agentName,
    displayAlias: data.agent.displayAlias || '',
    agentType: data.agent.agentType,
    description: latest?.description ?? '',
    promptSections: latest?.promptSections ? { ...emptyPromptSections(), ...latest.promptSections } : emptyPromptSections(),
    maxIters: latest?.maxIters ?? null,
    modelId: latest?.modelId ?? '',
    toolIds: latest?.tools ? latest.tools.map(t => t.toolId) : [],
    skillIds: latest?.skills ? latest.skills.map(s => s.skillId) : [],
    knowledgeIds: latest?.knowledges ? latest.knowledges.map(k => k.knowledgeId) : [],
    subagents: latest?.subagents
      ? latest.subagents.map(d => ({
          subagentId: d.subagentId,
          delegationName: d.delegationName,
          delegationDescription: d.delegationDescription || '',
          displayAlias: d.displayAlias || '',
        }))
      : [],
  }
  markClean()
}

async function switchAgentType(nextType: AgentType) {
  if (!isCreate.value || form.value.agentType === nextType) return
  if (nextType === 'SUB_AGENT' && form.value.subagents.length > 0) {
    const ok = await confirmManagement('切换为 Sub 将清空已配置的 Sub 委派，确定继续吗？', {
      danger: true,
      confirmText: '切换并清空',
    })
    if (!ok) return
    form.value.subagents = []
  }
  form.value.agentType = nextType
}

function addTools(ids: string[]) {
  const existing = new Set(form.value.toolIds)
  for (const id of ids) {
    if (!existing.has(id)) form.value.toolIds.push(id)
  }
  showToolPicker.value = false
}

function addSubagents(picked: SubagentOption[]) {
  const taken = [
    ...toolCards.value.map(c => c.exposedName),
    ...form.value.subagents.map(s => s.delegationName),
    'ask_user',
  ]
  for (const option of picked) {
    if (form.value.subagents.some(s => s.subagentId === option.agentId)) continue
    const baseName = sanitizeIdentifier(option.agentCode, 80)
    const delegationName = uniqueIdentifier(baseName, taken, 80)
    taken.push(delegationName)
    form.value.subagents.push({
      subagentId: option.agentId,
      delegationName,
      delegationDescription: option.description || '',
      displayAlias: option.displayAlias || '',
    })
  }
  showSubPicker.value = false
}

async function save() {
  if (!form.value.agentName.trim()) {
    managementTips.error('请先填写 Agent 名称')
    document.getElementById('sec-basic')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    return
  }
  for (let idx = 0; idx < form.value.subagents.length; idx++) {
    const msg = delegationNameError(idx)
    if (msg) {
      managementTips.error(`第 ${idx + 1} 项 Sub 委派：${msg}`)
      document.getElementById('sec-abilities')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
      return
    }
  }
  busy.value = true
  try {
    const payload = {
      revision: detail.value?.agent.revision,
      agentName: form.value.agentName.trim(),
      displayAlias: form.value.displayAlias.trim(),
      agentType: form.value.agentType,
      description: form.value.description.trim(),
      promptSections: form.value.promptSections,
      maxIters: form.value.maxIters || null,
      modelId: form.value.modelId || null,
      toolIds: form.value.toolIds,
      skillIds: form.value.skillIds,
      knowledgeIds: form.value.knowledgeIds,
      subagents: isMaster.value ? form.value.subagents : [],
    }
    if (isCreate.value) {
      const created = await createAgent(payload)
      applyDetail(created)
      await router.push({ path: '/management/agents', query: { notice: `Agent 已创建（编码 ${created.agent.agentCode}，配置版本 v${created.agent.latestVersionNo}）。` } })
    } else {
      const saved = await saveAgent(agentId.value!, payload)
      applyDetail(saved)
      await router.push({ path: '/management/agents', query: { notice: `已保存为新配置版本 v${saved.agent.latestVersionNo}（${readinessLabels[saved.agent.latestReadiness]}）。` } })
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function load() {
  loading.value = true
  try {
    const targetTenantId = agentId.value ? detail.value?.agent?.tenantId : undefined
    const [tools, subs, models, skills, knowledges] = await Promise.all([
      listAgentToolOptions(targetTenantId),
      listSubagentOptions(targetTenantId),
      listAgentModelOptions().catch(() => [] as ModelOption[]),
      listSkills().catch(() => [] as Skill[]),
      listKnowledges().catch(() => [] as Knowledge[]),
    ])
    const resolvedDetail = agentId.value ? await getAgentWorkspace(agentId.value) : null
    const ownerTenantId = resolvedDetail?.agent?.tenantId ?? targetTenantId
    const canBind = (resourceTenantId?: string) => {
      if (!ownerTenantId || !resourceTenantId) return true
      if (ownerTenantId === '0') return resourceTenantId === '0'
      return resourceTenantId === ownerTenantId || resourceTenantId === '0'
    }
    toolOptions.value = tools.filter(t => canBind(t.tenantId))
    subagentOptions.value = subs.filter(s => canBind(s.tenantId))
    modelOptions.value = models
    skillOptions.value = skills.filter(s => s.enabled && s.latestReadiness === 'READY' && canBind(s.tenantId))
    knowledgeOptions.value = knowledges.filter(k => k.status === 'ENABLED' && k.readiness === 'READY' && canBind(k.tenantId))
    if (resolvedDetail) {
      applyDetail(resolvedDetail)
      if (!canEdit.value) readonlyView.value = true
    } else {
      resetDirty()
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

watch(agentId, () => {
  void load()
})

onMounted(() => {
  void load()
})
</script>

<template>
  <ManagementShell :current="title">
    <SectionedEditorLayout
      v-model:readonly-view="readonlyView"
      back-path="/management/agents"
      back-label="Agent 列表"
      :eyebrow="isMaster ? 'Agent 配置 · 主协调智能体（主 Agent）' : 'Agent 配置 · 专职子智能体（Sub）'"
      :title="title"
      :code="detail?.agent.agentCode"
      :sections="sections"
      :readiness-done="readinessDone"
      :readiness-total="readinessChecks.length"
      :missing-items="missingItems"
      :meta-items="asideMeta"
      :tips="agentTips"
      :dirty="dirty"
      :can-save="canEdit"
      :can-toggle-readonly="!isCreate && Boolean(detail?.latestVersion)"
      :saving="busy || loading"
      :save-label="dirty ? '保存新版本' : '保存'"
      @save="save"
    >
      <template #status>
        <ElTag class="management-tag" :type="isMaster ? 'primary' : 'info'">{{ agentTypeLabels[form.agentType] }}</ElTag>
        <ElTag v-if="detail" class="management-tag" :class="configStatusTones[detail.agent.status]" :type="tagType(configStatusTones[detail.agent.status])">
          {{ configStatusLabels[detail.agent.status] }}
        </ElTag>
        <ElTag v-if="detail" class="management-tag" :class="readinessTones[detail.agent.latestReadiness]" :type="tagType(readinessTones[detail.agent.latestReadiness])">
          {{ versionLabel(detail.agent.latestVersionNo) }} · {{ readinessLabels[detail.agent.latestReadiness] }}
        </ElTag>
        <ElTag
          v-if="detail && isMaster && detail.agent.publishState"
          class="management-tag"
          :class="publishStateTones[detail.agent.publishState]"
          :type="tagType(publishStateTones[detail.agent.publishState])"
        >
          {{ publishStateLabels[detail.agent.publishState] }}
          <template v-if="detail.agent.currentReleaseNo != null"> #{{ detail.agent.currentReleaseNo }}</template>
        </ElTag>
      </template>

      <template #readonly>
        <ConfigReadonlyCards
          v-if="detail?.latestVersion"
          :agent="{ summary: detail.agent, version: detail.latestVersion }"
        />
      </template>

      <!-- 01 基础信息 -->
      <section id="sec-basic" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">01</span>
            <h2 class="mp-sec-title">基础信息</h2>
          </div>
          <span class="mp-sec-sub">{{ isMaster ? '保存仅新增配置版本，发布在列表卡片执行' : 'Sub 聚焦单一职责，随主 Agent 一并定格' }}</span>
        </div>
        <div class="mp-sec-body">
          <div class="management-form-grid">
            <label class="management-field">
              <span class="management-field-label">Agent 名称 <span class="management-required" /></span>
              <ElInput v-model="form.agentName" :disabled="!canEdit" maxlength="120" placeholder="后台识别名称，如：智能客服总控" />
            </label>
            <label class="management-field">
              <span class="management-field-label">前端展示别称 <span class="mp-optional-tag">选填</span></span>
              <ElInput v-model="form.displayAlias" :disabled="!canEdit" maxlength="60" placeholder="聊天事件卡片展示，留空使用 Agent 名称" />
            </label>
            <label class="management-field">
              <span class="management-field-label">类型</span>
              <ElRadioGroup :model-value="form.agentType" :disabled="!isCreate || !canEdit" @update:model-value="switchAgentType($event as AgentType)">
                <ElRadioButton v-for="item in agentTypes" :key="item" :value="item">
                  {{ agentTypeLabels[item] }}
                </ElRadioButton>
              </ElRadioGroup>
            </label>
            <label class="management-field">
              <span class="management-field-label">运行模型 <span class="mp-optional-tag">选填</span></span>
              <ElSelect v-model="form.modelId" :disabled="!canEdit" clearable filterable placeholder="默认使用平台默认模型">
                <ElOption
                  v-for="item in modelOptions"
                  :key="item.modelId"
                  :value="item.modelId"
                  :label="`${item.modelName}（${item.providerDesc} · ${item.modelIdentifier}）`"
                >
                  <span>{{ item.modelName }}</span>
                  <span class="management-cell-sub" style="margin-left: 8px">{{ item.providerDesc }} · {{ item.modelIdentifier }}</span>
                  <ElTag v-if="item.supportsImageInput" class="management-tag" type="primary" effect="plain" size="small" style="margin-left: 8px">视觉</ElTag>
                  <ElTag v-if="item.isDefault" class="management-tag" type="success" size="small" style="margin-left: 6px">默认</ElTag>
                </ElOption>
              </ElSelect>
            </label>
            <label class="management-field is-full">
              <span class="management-field-label">
                职责描述
                <span v-if="!isMaster" class="management-required" />
                <span v-else class="mp-optional-tag">选填</span>
              </span>
              <ElInput
                v-model="form.description"
                :disabled="!canEdit"
                type="textarea"
                :rows="3"
                :maxlength="DESCRIPTION_LIMIT"
                :placeholder="isMaster ? '简要说明该主 Agent 负责的业务场景（选填）' : '清晰说明该 Sub 的擅长领域，供主 Agent 决定何时委派（就绪必填）'"
              />
            </label>
          </div>
        </div>
      </section>

      <!-- 02 系统提示词 -->
      <section id="sec-prompt" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">02</span>
            <h2 class="mp-sec-title">结构化系统提示词</h2>
          </div>
          <span class="mp-sec-sub">角色与核心目标必填，其余按需展开</span>
        </div>
        <div class="mp-sec-body">
          <PromptSectionsEditor v-model="form.promptSections" :readonly="!canEdit" />
        </div>
      </section>

      <!-- 03 工具与 Sub -->
      <!-- 03 运行参数（关联编排统一在版本发布页完成） -->
      <section id="sec-advanced" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">03</span>
            <h2 class="mp-sec-title">运行参数</h2>
          </div>
          <span class="mp-sec-sub">子 Agent、知识库、工具与技能的关联统一在「版本发布」页面配置</span>
        </div>
        <div class="mp-sec-body">
          <label class="management-field" style="max-width: 280px">
            <span class="management-field-label">最大执行步数（1～{{ MAX_ITERS_LIMIT }}，留空使用平台默认）</span>
            <ElInputNumber v-model="form.maxIters" :disabled="!canEdit" :min="1" :max="MAX_ITERS_LIMIT" placeholder="使用平台默认" />
          </label>
          <div v-if="isMaster && !isCreate" class="ro-standalone-banner" style="margin-top: 12px">
            <strong>组件关联与发布已收口至「版本发布」</strong>
            <span>
              当前已保存的关联（{{ form.subagents.length }} 子 Agent · {{ form.knowledgeIds.length }} 知识库 · {{ form.toolIds.length }} 工具 · {{ form.skillIds.length }} 技能）会在保存时自动保留。
            </span>
            <ElButton link type="primary" native-type="button" @click="router.push('/management/releases')">前往版本发布配置关联 →</ElButton>
          </div>
        </div>
      </section>

      <!-- 04 Sub 下游引用关系 -->
      <section v-if="!isCreate && !isMaster" id="sec-usages" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">04</span>
            <h2 class="mp-sec-title">下游引用关系</h2>
          </div>
          <span class="mp-sec-sub">{{ detail?.usages.length ?? 0 }} 个引用方</span>
        </div>
        <div class="mp-sec-body">
          <UsageTable
            :usages="detail?.usages ?? []"
            owner-label="引用方主 Agent"
            :owner-path="usage => `/management/agents/${usage.ownerId}`"
            description="展示最新配置或当前生效发布委派该 Sub 的主 Agent。"
          />
        </div>
      </section>
    </SectionedEditorLayout>

    <ToolPickerDialog
      v-if="showToolPicker"
      :options="toolOptions"
      :excluded-tool-ids="form.toolIds"
      @close="showToolPicker = false"
      @add="addTools"
    />

    <SubagentPickerDialog
      v-if="showSubPicker"
      :options="subagentOptions"
      :excluded-agent-ids="[...(agentId ? [agentId] : []), ...form.subagents.map(s => s.subagentId)]"
      @close="showSubPicker = false"
      @add="addSubagents"
    />
  </ManagementShell>
</template>
