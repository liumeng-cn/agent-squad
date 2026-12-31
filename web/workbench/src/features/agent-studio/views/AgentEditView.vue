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
import { useAuthStore } from '../../auth/stores/auth'
import {
  createAgent,
  getAgentWorkspace,
  listAgentModelOptions,
  saveAgent,
} from '../api/agentConfigApi'
import type {
  AgentDetail,
  AgentType,
  ModelOption,
  PromptMode,
  PromptSections,
} from '../model/agentConfig'
import {
  agentTypeLabels,
  agentTypes,
  configStatusLabels,
  configStatusTones,
  DESCRIPTION_LIMIT,
  emptyPromptSections,
  MAX_ITERS_LIMIT,
  publishStateLabels,
  publishStateTones,
  readinessLabels,
  readinessTones,
  versionLabel,
} from '../model/agentConfigLabels'
import { tagType } from '../../../layouts/management/model/elementTheme'
import { useEditorState } from '../../../layouts/management/composables/useEditorState'
import { useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'
import SectionedEditorLayout, { type AsideMetaItem, type EditorSectionAnchor } from '../../../layouts/management/components/SectionedEditorLayout.vue'
import PromptSectionsEditor from '../components/PromptSectionsEditor.vue'
import UsageTable from '../components/UsageTable.vue'
import SafeMarkdown from '../../../shared/components/SafeMarkdown.vue'

/**
 * Agent 详情与编辑页
 *
 * 仅维护 Agent 单体定义（基础信息、对话模型、双模式提示词与运行参数）；
 * 横向能力绑定与发布统一在「版本发布」工作台完成。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()
const auth = useAuthStore()
const { canFilterTenant, tenantNameOf, isGlobalTenant, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const hasEditPerm = computed(() => access.can('management:agent:edit'))
const agentId = computed(() => {
  const raw = route.params.id ? String(route.params.id) : ''
  return raw && raw !== 'new' ? raw : null
})
const isCreate = computed(() => !agentId.value)

const detail = ref<AgentDetail | null>(null)
const modelOptions = ref<ModelOption[]>([])
const loading = ref(false)
const busy = ref(false)
const markdownViewMode = ref<'edit' | 'split' | 'preview'>('split')

const canEditCurrent = computed(() => {
  if (!hasEditPerm.value) return false
  if (isCreate.value) return true
  return !isReadOnlyGlobal(detail.value?.agent.tenantId)
})

const readonlyView = ref(false)

const initialType: AgentType = route.query.type === 'SUB_AGENT' ? 'SUB_AGENT' : 'MASTER'
const form = ref({
  agentName: '',
  displayAlias: '',
  agentType: initialType as AgentType,
  description: '',
  promptMode: 'STRUCTURED' as PromptMode,
  promptSections: emptyPromptSections() as PromptSections,
  systemPrompt: '',
  maxIters: null as number | null,
  modelId: '',
})

const { dirty, markClean, resetDirty } = useEditorState(() => JSON.stringify(form.value))

const title = computed(() => (isCreate.value ? '创建 Agent' : detail.value?.agent.agentName || 'Agent'))
const isMaster = computed(() => form.value.agentType === 'MASTER')

const sections = computed<EditorSectionAnchor[]>(() => [
  { key: 'basic', no: '01', label: '基础信息' },
  { key: 'prompt', no: '02', label: '系统提示词' },
  { key: 'advanced', no: '03', label: '运行参数' },
  { key: 'usages', no: '04', label: '下游引用关系', hidden: isCreate.value || isMaster.value },
])

function assembleSections(s: PromptSections): string {
  const parts: string[] = []
  if (s.role.trim()) parts.push(`## 角色与定位\n${s.role.trim()}`)
  if (s.goal.trim()) parts.push(`## 核心目标\n${s.goal.trim()}`)
  if (s.workflow.trim()) parts.push(`## 工作流程与策略\n${s.workflow.trim()}`)
  if (s.constraints.trim()) parts.push(`## 约束与边界\n${s.constraints.trim()}`)
  if (s.outputFormat.trim()) parts.push(`## 输出格式与风格\n${s.outputFormat.trim()}`)
  return parts.join('\n\n')
}

const readinessChecks = computed(() => {
  const checks = [{ label: 'Agent 名称', ok: Boolean(form.value.agentName.trim()) }]
  if (form.value.promptMode === 'MARKDOWN') {
    checks.push({ label: '系统提示词正文（Markdown）', ok: Boolean(form.value.systemPrompt.trim()) })
  } else {
    checks.push({ label: '角色与定位（Role）', ok: Boolean(form.value.promptSections.role.trim()) })
    checks.push({ label: '核心目标（Goal）', ok: Boolean(form.value.promptSections.goal.trim()) })
  }
  if (!isMaster.value) {
    checks.push({ label: '职责描述（供主 Agent 委派）', ok: Boolean(form.value.description.trim()) })
  }
  return checks
})
const readinessDone = computed(() => readinessChecks.value.filter(c => c.ok).length)
const missingItems = computed(() => readinessChecks.value.filter(c => !c.ok).map(c => c.label))

const asideMeta = computed<AsideMetaItem[]>(() => {
  const items: AsideMetaItem[] = [
    { label: '组件编码', value: detail.value?.agent.agentCode || '保存后自动生成', code: Boolean(detail.value?.agent.agentCode) },
    { label: '所属范围', value: detail.value ? tenantNameOf(detail.value.agent.tenantId) : (canFilterTenant.value ? '全局共享' : (auth.user?.tenantName || '当前企业')) },
    { label: '提示词模式', value: form.value.promptMode === 'MARKDOWN' ? '整体 Markdown' : '结构化分块' },
  ]
  if (isMaster.value) {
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
        '此处只维护 Agent 本身的基础信息、对话模型与系统提示词。',
        '支持「结构化分块」和「整体 Markdown（全自主）」两种提示词模式。',
        '子 Agent、知识库、工具与技能的关联及发布统一在「版本发布」工作台完成。',
      ]
    : [
        'Sub 必须填写“职责描述”，主 Agent 会据此判断何时委派该子智能体。',
        'Sub 不可独立发布，需在「版本发布」工作台被 Master 编排后一并定格。',
      ],
)

async function switchPromptMode(nextMode: PromptMode) {
  if (!canEditCurrent.value || form.value.promptMode === nextMode) return
  if (nextMode === 'MARKDOWN') {
    if (!form.value.systemPrompt.trim()) {
      form.value.systemPrompt = assembleSections(form.value.promptSections)
    }
    form.value.promptMode = 'MARKDOWN'
    return
  }
  const ok = await confirmManagement('切换回「结构化分块」将使用分块内容重新拼装系统提示词，确定继续吗？', {
    confirmText: '切换模式',
  })
  if (!ok) return
  form.value.promptMode = 'STRUCTURED'
}

function applyDetail(data: AgentDetail) {
  detail.value = data
  const latest = data.latestVersion
  form.value = {
    agentName: data.agent.agentName,
    displayAlias: data.agent.displayAlias || '',
    agentType: data.agent.agentType,
    description: latest?.description ?? '',
    promptMode: latest?.promptMode ?? 'STRUCTURED',
    promptSections: latest?.promptSections ? { ...emptyPromptSections(), ...latest.promptSections } : emptyPromptSections(),
    systemPrompt: latest?.systemPrompt ?? '',
    maxIters: latest?.maxIters ?? null,
    modelId: latest?.modelId ?? '',
  }
  readonlyView.value = !canEditCurrent.value
  markClean()
}

async function save() {
  if (!form.value.agentName.trim()) {
    managementTips.error('请先填写 Agent 名称')
    document.getElementById('sec-basic')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    return
  }
  busy.value = true
  try {
    const payload = {
      revision: detail.value?.agent.revision,
      agentName: form.value.agentName.trim(),
      displayAlias: form.value.displayAlias.trim(),
      agentType: form.value.agentType,
      description: form.value.description.trim(),
      promptMode: form.value.promptMode,
      promptSections: form.value.promptSections,
      systemPrompt: form.value.promptMode === 'MARKDOWN' ? form.value.systemPrompt : '',
      maxIters: form.value.maxIters || null,
      modelId: form.value.modelId || null,
      toolIds: [],
      skillIds: [],
      knowledgeIds: [],
      subagents: [],
    }
    if (isCreate.value) {
      const created = await createAgent(payload)
      applyDetail(created)
      await router.push({ path: '/management/agents', query: { notice: `Agent 已创建（编码 ${created.agent.agentCode}）。` } })
    } else {
      const saved = await saveAgent(agentId.value!, payload)
      applyDetail(saved)
      managementTips.success(`已保存（${readinessLabels[saved.agent.latestReadiness]}）。`)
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
    await loadTenants()
    const resolvedDetail = agentId.value ? await getAgentWorkspace(agentId.value) : null
    const ownerTenantId = resolvedDetail?.agent?.tenantId ?? (canFilterTenant.value ? '0' : undefined)
    modelOptions.value = await listAgentModelOptions(ownerTenantId, 'CHAT').catch(() => [] as ModelOption[])
    if (resolvedDetail) {
      applyDetail(resolvedDetail)
    } else {
      readonlyView.value = !canEditCurrent.value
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
      :can-save="canEditCurrent"
      :can-toggle-readonly="false"
      :saving="busy || loading"
      :save-label="isCreate ? '创建' : '保存'"
      @save="save"
    >
      <template #status>
        <ElTag class="management-tag" :type="isMaster ? 'primary' : 'info'">{{ agentTypeLabels[form.agentType] }}</ElTag>
        <ElTag v-if="detail && isGlobalTenant(detail.agent.tenantId)" class="management-tag" type="warning" effect="plain">
          全局共享
        </ElTag>
        <ElTag v-if="detail && isReadOnlyGlobal(detail.agent.tenantId)" class="management-tag" type="warning">只读</ElTag>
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

      <!-- 01 基础信息 -->
      <section id="sec-basic" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">01</span>
            <h2 class="mp-sec-title">基础信息</h2>
          </div>
          <span class="mp-sec-sub">{{ isMaster ? '仅维护 Agent 单体定义，关联与发布在工作台完成' : 'Sub 聚焦单一职责，随主 Agent 一并定格' }}</span>
        </div>
        <div class="mp-sec-body">
          <div class="management-form-grid">
            <label class="management-field">
              <span class="management-field-label">Agent 名称 <span class="management-required" /></span>
              <ElInput v-model="form.agentName" :disabled="!canEditCurrent" maxlength="120" placeholder="后台识别名称，如：智能客服总控" />
            </label>
            <label class="management-field">
              <span class="management-field-label">前端展示别称 <span class="mp-optional-tag">选填</span></span>
              <ElInput v-model="form.displayAlias" :disabled="!canEditCurrent" maxlength="60" placeholder="聊天事件卡片展示，留空使用 Agent 名称" />
            </label>
            <label class="management-field">
              <span class="management-field-label">类型</span>
              <ElRadioGroup v-model="form.agentType" :disabled="!isCreate || !canEditCurrent">
                <ElRadioButton v-for="item in agentTypes" :key="item" :value="item">
                  {{ agentTypeLabels[item] }}
                </ElRadioButton>
              </ElRadioGroup>
            </label>
            <label class="management-field">
              <span class="management-field-label">对话模型 <span class="mp-optional-tag">选填</span></span>
              <ElSelect v-model="form.modelId" :disabled="!canEditCurrent" clearable filterable placeholder="留空使用企业默认对话模型">
                <ElOption
                  v-for="item in modelOptions"
                  :key="item.modelId"
                  :value="item.modelId"
                  :label="`${item.modelName}（${item.providerDesc} · ${item.modelIdentifier}）`"
                >
                  <span>{{ item.modelName }}</span>
                  <span class="management-cell-sub" style="margin-left: 8px">{{ item.providerDesc }} · {{ item.modelIdentifier }}</span>
                  <ElTag v-if="isGlobalTenant(item.tenantId)" class="management-tag" type="warning" effect="plain" size="small" style="margin-left: 6px">全局</ElTag>
                  <ElTag v-if="item.supportsImageInput" class="management-tag" type="primary" effect="plain" size="small" style="margin-left: 6px">视觉</ElTag>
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
                :disabled="!canEditCurrent"
                type="textarea"
                :rows="3"
                :maxlength="DESCRIPTION_LIMIT"
                :placeholder="isMaster ? '简要说明该主 Agent 负责的业务场景（选填）' : '清晰说明该 Sub 的擅长领域，供主 Agent 决定何时委派（就绪必填）'"
              />
            </label>
          </div>
        </div>
      </section>

      <!-- 02 系统提示词（双模式） -->
      <section id="sec-prompt" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">02</span>
            <h2 class="mp-sec-title">系统提示词</h2>
          </div>
          <div style="display: flex; align-items: center; gap: 10px">
            <ElRadioGroup :model-value="form.promptMode" size="small" :disabled="!canEditCurrent" @update:model-value="switchPromptMode($event as PromptMode)">
              <ElRadioButton value="STRUCTURED">结构化分块</ElRadioButton>
              <ElRadioButton value="MARKDOWN">整体 Markdown</ElRadioButton>
            </ElRadioGroup>
          </div>
        </div>
        <div class="mp-sec-body">
          <PromptSectionsEditor v-if="form.promptMode === 'STRUCTURED'" v-model="form.promptSections" :readonly="!canEditCurrent" />

          <div v-else class="md-prompt-wrap">
            <div class="md-prompt-toolbar">
              <ElRadioGroup v-model="markdownViewMode" size="small">
                <ElRadioButton value="edit">编辑</ElRadioButton>
                <ElRadioButton value="split">分栏预览</ElRadioButton>
                <ElRadioButton value="preview">纯预览</ElRadioButton>
              </ElRadioGroup>
              <span class="md-prompt-count">{{ form.systemPrompt.length }} 字符</span>
            </div>
            <div class="md-prompt-panes" :class="`is-${markdownViewMode}`">
              <ElInput
                v-if="markdownViewMode !== 'preview'"
                v-model="form.systemPrompt"
                :disabled="!canEditCurrent"
                type="textarea"
                :rows="18"
                class="md-prompt-input"
                placeholder="使用 Markdown 编写完整系统提示词，支持标题、列表、表格、代码块…"
              />
              <div v-if="markdownViewMode !== 'edit'" class="md-prompt-preview">
                <SafeMarkdown v-if="form.systemPrompt.trim()" :text="form.systemPrompt" :streaming="false" />
                <div v-else class="md-prompt-empty">预览区：输入 Markdown 内容后将在此实时渲染</div>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- 03 运行参数 -->
      <section id="sec-advanced" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">03</span>
            <h2 class="mp-sec-title">运行参数</h2>
          </div>
          <span class="mp-sec-sub">子 Agent、知识库、工具与技能的关联统一在「版本发布」工作台配置</span>
        </div>
        <div class="mp-sec-body">
          <label class="management-field" style="max-width: 280px">
            <span class="management-field-label">最大执行步数（1～{{ MAX_ITERS_LIMIT }}，留空使用平台默认）</span>
            <ElInputNumber v-model="form.maxIters" :disabled="!canEditCurrent" :min="1" :max="MAX_ITERS_LIMIT" placeholder="使用平台默认" />
          </label>
          <div v-if="isMaster && !isCreate" class="ro-standalone-banner" style="margin-top: 12px">
            <strong>横向关联与发布已收口至「版本发布」</strong>
            <span>组件关联、子 Agent 编排、版本回滚与上线均在工作台统一操作。</span>
            <ElButton link type="primary" native-type="button" @click="router.push({ path: '/management/releases', query: { agentId: agentId || undefined } })">
              前往版本发布工作台 →
            </ElButton>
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
            description="展示最新草稿或当前生效发布委派该 Sub 的主 Agent。"
          />
        </div>
      </section>
    </SectionedEditorLayout>
  </ManagementShell>
</template>

<style scoped>
.md-prompt-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.md-prompt-count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.md-prompt-panes {
  display: grid;
  gap: 12px;
}
.md-prompt-panes.is-split {
  grid-template-columns: 1fr 1fr;
}
.md-prompt-input :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 13px;
  line-height: 1.6;
}
.md-prompt-preview {
  min-height: 360px;
  max-height: 520px;
  overflow: auto;
  padding: 12px 16px;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
}
.md-prompt-empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 24px 0;
  text-align: center;
}
</style>
