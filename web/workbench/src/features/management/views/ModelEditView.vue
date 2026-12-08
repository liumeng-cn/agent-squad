<script setup lang="ts">
import {
  ElAlert,
  ElButton,
  ElInput,
  ElInputNumber,
  ElOption,
  ElSelect,
  ElSwitch,
  ElTag,
} from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  createModel,
  getModel,
  probeModel,
  saveModel,
} from '../api/agentConfigApi'
import type { ModelConfigItem, ModelProbeResult, ModelProvider } from '../model/agentConfig'
import { MODEL_PROVIDER_OPTIONS } from '../model/agentConfig'
import {
  configStatusLabels,
  configStatusTones,
  DESCRIPTION_LIMIT,
  formatTime,
  readinessLabels,
  readinessTones,
} from '../model/agentConfigLabels'
import { tagType } from '../model/elementTheme'
import { useEditorState } from '../composables/useEditorState'
import ManagementShell from '../components/ManagementShell.vue'
import SectionedEditorLayout, { type AsideMetaItem, type EditorSectionAnchor } from '../components/agent-config/SectionedEditorLayout.vue'

/**
 * 模型分块编辑页（方案 3）：01 基本信息 → 02 连接与鉴权（含连通性测试）→ 03 推理参数。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()

const canEdit = computed(() => access.can('management:model:edit'))
const modelId = computed(() => {
  const raw = route.params.id ? String(route.params.id) : ''
  return raw && raw !== 'new' ? raw : null
})
const isCreate = computed(() => !modelId.value)

const readonlyView = ref(false)
const detail = ref<ModelConfigItem | null>(null)
const loading = ref(false)
const busy = ref(false)
const probing = ref(false)
const error = ref('')
const notice = ref('')
const probeResult = ref<ModelProbeResult | null>(null)
const probeError = ref('')

const form = ref({
  modelName: '',
  description: '',
  provider: 'LM_STUDIO' as ModelProvider,
  baseUrl: MODEL_PROVIDER_OPTIONS[0].defaultBaseUrl,
  modelIdentifier: '',
  apiKey: '',
  temperature: null as number | null,
  maxTokens: null as number | null,
  timeoutSeconds: 60,
  enableThinking: false,
})

const { dirty, markClean, resetDirty } = useEditorState(() => JSON.stringify(form.value))

const title = computed(() => (isCreate.value ? '新建模型' : detail.value?.modelName || '模型'))

const sections = computed<EditorSectionAnchor[]>(() => [
  { key: 'basic', no: '01', label: '基本信息' },
  { key: 'connect', no: '02', label: '连接与鉴权' },
  { key: 'params', no: '03', label: '推理参数' },
])

const readinessChecks = computed(() => [
  { label: '接口地址（http/https）', ok: /^https?:\/\/.+/.test(form.value.baseUrl.trim()) },
  { label: '上游模型标识', ok: Boolean(form.value.modelIdentifier.trim()) },
  { label: '展示名称', ok: Boolean(form.value.modelName.trim()) },
])
const readinessDone = computed(() => readinessChecks.value.filter(c => c.ok).length)
const missingItems = computed(() => readinessChecks.value.filter(c => !c.ok).map(c => c.label))

const asideMeta = computed<AsideMetaItem[]>(() => [
  { label: '模型编码', value: detail.value?.modelCode || '保存后自动生成', code: Boolean(detail.value?.modelCode) },
  {
    label: '当前状态',
    value: detail.value
      ? `${configStatusLabels[detail.value.status]} · ${readinessLabels[detail.value.readiness]}`
      : '待创建',
  },
  { label: '默认模型', value: detail.value ? (detail.value.isDefault ? '是（平台默认）' : '否') : '—' },
  { label: 'Agent 引用', value: detail.value ? `${detail.value.usageCount} 处` : '—' },
  { label: '最近更新', value: detail.value ? formatTime(detail.value.lastUpdateTime) : '—' },
])

const modelTips = [
  '任意阶段均可直接保存，连接信息未填齐会标记为“未就绪”，不影响草稿沉淀。',
  '只有“启用 + 已就绪”的模型才会出现在 Agent 配置候选项中；默认模型供未显式指定模型的 Agent 使用。',
  '密钥留空表示沿用已保存密钥；连通性测试按当前表单参数发起一次极小对话请求。',
]

watch(
  () => [form.value.provider, form.value.baseUrl, form.value.modelIdentifier, form.value.apiKey, form.value.timeoutSeconds],
  () => {
    probeResult.value = null
    probeError.value = ''
  },
)

function providerDefault(provider: ModelProvider): string {
  return MODEL_PROVIDER_OPTIONS.find(option => option.value === provider)?.defaultBaseUrl ?? ''
}

function changeProvider(next: ModelProvider) {
  const current = form.value.baseUrl.trim()
  if (!current || current === providerDefault(form.value.provider)) {
    form.value.baseUrl = providerDefault(next)
  }
  form.value.provider = next
}

function applyDetail(data: ModelConfigItem) {
  detail.value = data
  form.value = {
    modelName: data.modelName,
    description: data.description || '',
    provider: data.provider,
    baseUrl: data.baseUrl || '',
    modelIdentifier: data.modelIdentifier || '',
    apiKey: '',
    temperature: data.temperature ?? null,
    maxTokens: data.maxTokens ?? null,
    timeoutSeconds: data.timeoutSeconds ?? 60,
    enableThinking: Boolean(data.enableThinking),
  }
  markClean()
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    if (modelId.value) {
      applyDetail(await getModel(modelId.value))
      if (!canEdit.value) readonlyView.value = true
    } else {
      resetDirty()
    }
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!form.value.modelName.trim()) {
    error.value = '请先填写展示名称'
    document.getElementById('sec-basic')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    return
  }
  const baseUrl = form.value.baseUrl.trim()
  if (baseUrl && !/^https?:\/\/.+/.test(baseUrl)) {
    error.value = '接口地址必须以 http:// 或 https:// 开头'
    document.getElementById('sec-connect')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    const payload = {
      revision: detail.value?.revision,
      modelName: form.value.modelName.trim(),
      description: form.value.description.trim(),
      provider: form.value.provider,
      baseUrl,
      modelIdentifier: form.value.modelIdentifier.trim(),
      apiKey: form.value.apiKey || null,
      temperature: form.value.temperature,
      maxTokens: form.value.maxTokens,
      timeoutSeconds: form.value.timeoutSeconds || 60,
      enableThinking: form.value.enableThinking,
    }
    if (isCreate.value) {
      const created = await createModel(payload)
      applyDetail(created)
      notice.value = `模型已创建（编码 ${created.modelCode}，${readinessLabels[created.readiness]}）。`
      await router.replace(`/management/models/${created.modelId}`)
    } else {
      const saved = await saveModel(modelId.value!, payload)
      applyDetail(saved)
      notice.value = `已保存（${readinessLabels[saved.readiness]}）。`
    }
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function runProbe() {
  if (!form.value.baseUrl.trim()) {
    probeError.value = '请先填写接口地址再测试连通性'
    return
  }
  if (!form.value.modelIdentifier.trim()) {
    probeError.value = '请先填写上游模型标识再测试连通性'
    return
  }
  probing.value = true
  probeError.value = ''
  probeResult.value = null
  try {
    probeResult.value = await probeModel({
      modelId: modelId.value,
      provider: form.value.provider,
      baseUrl: form.value.baseUrl.trim(),
      modelIdentifier: form.value.modelIdentifier.trim(),
      apiKey: form.value.apiKey || null,
      timeoutSeconds: form.value.timeoutSeconds || 10,
    })
  } catch (reason) {
    probeError.value = errorMessage(reason)
  } finally {
    probing.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <ManagementShell :current="title">
    <SectionedEditorLayout
      v-model:readonly-view="readonlyView"
      back-path="/management/models"
      back-label="模型列表"
      eyebrow="Agent 配置 · 模型接入"
      :title="title"
      :code="detail?.modelCode"
      :sections="sections"
      :readiness-done="readinessDone"
      :readiness-total="readinessChecks.length"
      :missing-items="missingItems"
      :meta-items="asideMeta"
      :tips="modelTips"
      :dirty="dirty"
      :can-save="canEdit"
      :can-toggle-readonly="!isCreate && Boolean(detail)"
      :saving="busy || loading"
      :save-label="dirty ? '保存修改' : '保存'"
      @save="save"
    >
      <template #status>
        <ElTag v-if="detail" class="management-tag" :class="configStatusTones[detail.status]" :type="tagType(configStatusTones[detail.status])">
          {{ configStatusLabels[detail.status] }}
        </ElTag>
        <ElTag v-if="detail" class="management-tag" :class="readinessTones[detail.readiness]" :type="tagType(readinessTones[detail.readiness])">
          {{ readinessLabels[detail.readiness] }}
        </ElTag>
        <ElTag v-if="detail?.isDefault" class="management-tag" type="warning" effect="dark">默认</ElTag>
      </template>

      <template #readonly>
        <div v-if="detail" class="management-form-grid">
          <label class="management-field">
            <span class="management-field-label">展示名称</span>
            <ElInput :model-value="detail.modelName" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">模型编码</span>
            <ElInput :model-value="detail.modelCode" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">供应商</span>
            <ElInput :model-value="detail.providerDesc" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">上游模型标识</span>
            <ElInput :model-value="detail.modelIdentifier || '未配置'" disabled />
          </label>
          <label class="management-field is-full">
            <span class="management-field-label">接口地址</span>
            <ElInput :model-value="detail.baseUrl || '未配置'" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">访问密钥</span>
            <ElInput :model-value="detail.hasApiKey ? detail.apiKeyMasked || '已保存（脱敏）' : '未配置'" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">采样温度</span>
            <ElInput :model-value="detail.temperature == null ? '模型默认' : String(detail.temperature)" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">最大输出 Token</span>
            <ElInput :model-value="detail.maxTokens == null ? '不限' : String(detail.maxTokens)" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">超时秒数</span>
            <ElInput :model-value="`${detail.timeoutSeconds} 秒`" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">深度思考</span>
            <ElInput :model-value="detail.enableThinking ? '开启' : '关闭'" disabled />
          </label>
          <label class="management-field">
            <span class="management-field-label">平台默认模型</span>
            <ElInput :model-value="detail.isDefault ? '是' : '否'" disabled />
          </label>
          <label class="management-field is-full">
            <span class="management-field-label">用途说明</span>
            <ElInput :model-value="detail.description || '尚未填写'" type="textarea" :rows="3" disabled />
          </label>
        </div>
      </template>

      <template #messages>
        <ElAlert v-if="error" type="error" :title="error" show-icon :closable="false" />
        <ElAlert v-if="notice" type="success" :title="notice" show-icon :closable="false" />
      </template>

      <!-- 01 基本信息 -->
      <section id="sec-basic" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">01</span>
            <h2 class="mp-sec-title">基本信息</h2>
          </div>
          <span class="mp-sec-sub">名称、供应商与用途说明</span>
        </div>
        <div class="mp-sec-body">
          <div class="management-form-grid">
            <label class="management-field">
              <span class="management-field-label">展示名称 <span class="management-required" /></span>
              <ElInput v-model="form.modelName" :disabled="!canEdit" maxlength="120" placeholder="如：通义千问 3.6 主力模型" />
            </label>
            <label class="management-field">
              <span class="management-field-label">模型编码（自动生成）</span>
              <ElInput :model-value="detail?.modelCode || '保存后自动生成'" disabled />
            </label>
            <label class="management-field">
              <span class="management-field-label">供应商 <span class="management-required" /></span>
              <ElSelect :model-value="form.provider" :disabled="!canEdit" @change="changeProvider">
                <ElOption v-for="option in MODEL_PROVIDER_OPTIONS" :key="option.value" :value="option.value" :label="option.label" />
              </ElSelect>
              <span class="management-field-hint">统一按 OpenAI 兼容协议接入；切换供应商时自动带出默认接口地址。</span>
            </label>
            <label class="management-field is-full">
              <span class="management-field-label">用途说明 <span class="mp-optional-tag">选填</span></span>
              <ElInput v-model="form.description" :disabled="!canEdit" type="textarea" :rows="3" :maxlength="DESCRIPTION_LIMIT" placeholder="说明该模型的业务用途与适用场景" />
            </label>
          </div>
        </div>
      </section>

      <!-- 02 连接与鉴权 -->
      <section id="sec-connect" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">02</span>
            <h2 class="mp-sec-title">连接与鉴权</h2>
          </div>
          <span class="mp-sec-sub">接口地址、模型标识与密钥</span>
        </div>
        <div class="mp-sec-body">
          <div class="management-form-grid">
            <label class="management-field is-full">
              <span class="management-field-label">接口地址（http / https） <span class="management-required" /></span>
              <ElInput v-model="form.baseUrl" :disabled="!canEdit" maxlength="2048" placeholder="https://api.example.com/v1" />
            </label>
            <label class="management-field">
              <span class="management-field-label">上游模型标识 <span class="management-required" /></span>
              <ElInput v-model="form.modelIdentifier" :disabled="!canEdit" maxlength="160" placeholder="如：qwen/qwen3.6-35b-a3b" />
            </label>
            <label class="management-field">
              <span class="management-field-label">访问密钥 <span class="mp-optional-tag">选填</span></span>
              <ElInput
                v-model="form.apiKey"
                :disabled="!canEdit"
                type="password"
                show-password
                maxlength="512"
                autocomplete="new-password"
                :placeholder="detail?.hasApiKey ? '留空保持已存密钥不变' : '本地模型可留空'"
              />
              <span v-if="detail?.hasApiKey" class="management-field-hint">
                当前已保存密钥（{{ detail.apiKeyMasked || '已脱敏' }}），留空则保持不变。
              </span>
            </label>
          </div>

          <div class="studio-subblock">
            <div class="studio-subblock-head">
              <span class="studio-subblock-title">实时连通性测试</span>
              <ElButton native-type="button" :loading="probing" :disabled="busy" @click="runProbe">测试连通性</ElButton>
            </div>
            <ElAlert v-if="probeError" type="error" :title="probeError" show-icon :closable="false" />
            <div v-if="probeResult" class="config-test-result" :class="probeResult.success ? 'is-success' : 'is-fail'">
              <div class="config-test-head">
                <ElTag :type="probeResult.success ? 'success' : 'danger'" size="small">
                  {{ probeResult.success ? '连通成功' : '连通失败' }}
                </ElTag>
                <span>耗时 {{ probeResult.durationMs }} ms</span>
                <span v-if="probeResult.message">{{ probeResult.message }}</span>
              </div>
              <template v-if="probeResult.success && probeResult.replyPreview">
                <div class="prompt-preview-title">模型回复预览</div>
                <pre class="prompt-preview-content">{{ probeResult.replyPreview }}</pre>
              </template>
            </div>
          </div>
        </div>
      </section>

      <!-- 03 推理参数 -->
      <section id="sec-params" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">03</span>
            <h2 class="mp-sec-title">推理参数</h2>
          </div>
          <span class="mp-sec-sub">采样、输出上限与超时策略</span>
        </div>
        <div class="mp-sec-body">
          <div class="management-form-grid">
            <label class="management-field">
              <span class="management-field-label">采样温度（0～2） <span class="mp-optional-tag">选填</span></span>
              <ElInputNumber v-model="form.temperature" :disabled="!canEdit" :min="0" :max="2" :step="0.1" placeholder="模型默认" />
              <span class="management-field-hint">留空使用模型默认值；越低越稳定，越高越有创造性。</span>
            </label>
            <label class="management-field">
              <span class="management-field-label">最大输出 Token <span class="mp-optional-tag">选填</span></span>
              <ElInputNumber v-model="form.maxTokens" :disabled="!canEdit" :min="1" :max="262144" :step="1024" placeholder="不限" />
              <span class="management-field-hint">留空表示不限制单次输出长度。</span>
            </label>
            <label class="management-field">
              <span class="management-field-label">请求超时（秒，5～600）</span>
              <ElInputNumber v-model="form.timeoutSeconds" :disabled="!canEdit" :min="5" :max="600" :step="5" />
            </label>
            <label class="management-field">
              <span class="management-field-label">深度思考模式</span>
              <ElSwitch v-model="form.enableThinking" :disabled="!canEdit" active-text="开启" inactive-text="关闭" inline-prompt />
              <span class="management-field-hint">仅部分推理模型支持；开启后响应更慢但推理更充分。</span>
            </label>
          </div>
        </div>
      </section>
    </SectionedEditorLayout>
  </ManagementShell>
</template>