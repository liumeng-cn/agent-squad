<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElCheckboxGroup,
  ElCollapse,
  ElCollapseItem,
  ElInput,
  ElInputNumber,
  ElOption,
  ElRadio,
  ElRadioGroup,
  ElSelect,
  ElSwitch,
  ElTag,
} from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import { getTenantConfig, saveTenantConfig } from '../api/agentConfigApi'
import { fetchTenantOptions, type TenantOption } from '../../iam/api/tenantApi'
import { ENTERPRISE_TYPE_OPTIONS, type TenantConfig } from '../model/agentConfig'
import { formatTime } from '../model/agentConfigLabels'
import {
  bytesToMb,
  defaultFilePolicy,
  defaultUiFeatures,
  mbToBytes,
  type FileCategory,
  type FilePolicy,
} from '../../../shared/model/filePolicy'
import { useEditorState } from '../../../layouts/management/composables/useEditorState'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'
import SectionedEditorLayout, { type AsideMetaItem, type EditorSectionAnchor } from '../../../layouts/management/components/SectionedEditorLayout.vue'

/**
 * 企业能力配置全页分节编辑器
 *
 * 取代原侧边抽屉：企业类型软标签、页面功能开关、文件上传与限额、文件分类策略四段式配置；
 * 保存时展示后端模型能力冲突（MODEL_CAPABILITY_MISMATCH）并提供跳转模型配置。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()

const canUpdate = computed(() => access.can('management:tenant:update'))

type RetentionPreset = 'days-30' | 'days-90' | 'forever' | 'custom'

const IMAGE_EXTENSION_OPTIONS = ['jpg', 'jpeg', 'png', 'webp']
const IMAGE_PIXEL_OPTIONS = [
  { label: '400 万像素', value: 4_000_000 },
  { label: '800 万像素', value: 8_000_000 },
  { label: '1600 万像素（默认）', value: 16_777_216 },
  { label: '不限制', value: 0 },
]

const tenantId = computed(() => String(route.params.id ?? ''))
const tenantMeta = ref<TenantOption | null>(null)
const tenantName = ref(String(route.query.name ?? ''))
const loading = ref(false)
const saving = ref(false)
/** 后端返回的模型能力冲突原因，出现时展示跳转模型配置的快捷操作。 */
const capabilityError = ref('')
const detail = ref<TenantConfig | null>(null)
const feishuHasAppSecret = ref(false)
const feishuAppSecretMasked = ref('')

const form = reactive({
  enterpriseType: 'ASSISTANT',
  fileUploadEnabled: false,
  retentionPreset: 'days-90' as RetentionPreset,
  fileRetentionDays: 90,
  uiImageUploadEntry: true,
  uiImagePreview: true,
  imageEnabled: true,
  imageExtensions: [...IMAGE_EXTENSION_OPTIONS] as string[],
  imageMaxWidth: 4096,
  imageMaxHeight: 4096,
  /** 最大总像素档位，0 表示不限制 */
  imageMaxPixels: 16_777_216,
  maxFilesPerMessage: 4,
  maxFileSizeMb: 5,
  maxTotalSizeMb: 20,
  feishuEnabled: false,
  feishuBaseUrl: 'https://open.feishu.cn',
  feishuAppId: '',
  feishuAppSecret: '',
})

const { dirty, markClean } = useEditorState(() => JSON.stringify(form))

const title = computed(() => (tenantName.value ? `企业能力配置 · ${tenantName.value}` : '企业能力配置'))

const advancedSizeOpen = ref<string[]>([])

const sections = computed<EditorSectionAnchor[]>(() => [
  { key: 'basics', no: '01', label: '基础定位' },
  { key: 'upload', no: '02', label: '文件上传配置' },
  { key: 'feishu', no: '03', label: '飞书知识库集成' },
])

const readinessChecks = computed(() => [
  { label: '企业类型', ok: Boolean(form.enterpriseType) },
  { label: '文件限额合法', ok: form.maxFileSizeMb > 0 && form.maxTotalSizeMb >= form.maxFileSizeMb },
  { label: '文件保留策略', ok: form.retentionPreset !== 'custom' || Boolean(form.fileRetentionDays) },
])
const readinessDone = computed(() => readinessChecks.value.filter(c => c.ok).length)
const missingItems = computed(() => readinessChecks.value.filter(c => !c.ok).map(c => c.label))

const asideMeta = computed<AsideMetaItem[]>(() => [
  { label: '所属企业', value: tenantName.value || tenantId.value || '—' },
  { label: '企业编码', value: tenantMeta.value?.tenantCode || '—', code: Boolean(tenantMeta.value?.tenantCode) },
  { label: '配置修订', value: detail.value ? `#${detail.value.revision}` : '尚未保存' },
  { label: '最近更新', value: detail.value?.lastUpdateTime ? formatTime(detail.value.lastUpdateTime) : '—' },
])

const configTips = [
  '保存后全企业即时生效，聊天工作台按此处配置渲染上传入口与限额校验。',
  '开启文件上传时，请确保生效模型已声明对应能力（如视觉模型），否则保存将被后端拦截。',
  '文件分类策略中未开放的类型，工作台不提供对应上传入口。',
]

/** 能力冲突文案可辨识时（提到模型或图片）才提供跳转模型配置入口。 */
const isCapabilityConflict = computed(() => /图片|模型/.test(capabilityError.value))

function enterpriseDescription(value: string): string {
  return ENTERPRISE_TYPE_OPTIONS.find(option => option.value === value)?.description ?? '自定义软标签，仅用于分组统计。'
}

function applyRetention(days: number) {
  form.fileRetentionDays = days
  form.retentionPreset = days === 0 ? 'forever' : days === 30 ? 'days-30' : days === 90 ? 'days-90' : 'custom'
}

/** 与后端缺省语义一致：字段缺失用平台默认补齐，分类型策略尊重显式缺失（未开放的类型不补回）。 */
function mergePolicy(source?: FilePolicy | null): FilePolicy {
  const defaults = defaultFilePolicy()
  if (!source) {
    return defaults
  }
  const categories: FilePolicy['categories'] = {}
  if (source.categories) {
    for (const key of Object.keys(source.categories) as FileCategory[]) {
      categories[key] = { ...(defaults.categories?.[key] ?? {}), ...source.categories[key] }
    }
  }
  return { global: { ...defaults.global, ...(source.global ?? {}) }, categories }
}

function applyConfig(data: TenantConfig) {
  detail.value = data
  form.enterpriseType = data.enterpriseType || 'ASSISTANT'
  form.fileUploadEnabled = Boolean(data.fileUploadEnabled)
  applyRetention(data.fileRetentionDays ?? 90)
  const ui = { ...defaultUiFeatures(), ...(data.uiFeatureJson ?? {}) }
  form.uiImageUploadEntry = ui.imageUploadEntry !== false
  form.uiImagePreview = ui.imagePreview !== false
  const policy = mergePolicy(data.filePolicyJson)
  const image = policy.categories?.IMAGE
  form.imageEnabled = Boolean(image)
  form.imageExtensions = image?.extensions?.length ? [...image.extensions] : [...IMAGE_EXTENSION_OPTIONS]
  form.imageMaxWidth = image?.maxWidth ?? 4096
  form.imageMaxHeight = image?.maxHeight ?? 4096
  form.imageMaxPixels = image?.maxPixels ?? 0
  form.maxFilesPerMessage = policy.global?.maxFilesPerMessage ?? 4
  form.maxFileSizeMb = bytesToMb(policy.global?.maxFileSizeBytes ?? 5 * 1024 * 1024)
  form.maxTotalSizeMb = bytesToMb(policy.global?.maxTotalSizeBytes ?? 20 * 1024 * 1024)
  const feishu = data.feishuConfigJson
  form.feishuEnabled = Boolean(feishu?.enabled)
  form.feishuBaseUrl = feishu?.baseUrl || 'https://open.feishu.cn'
  form.feishuAppId = feishu?.appId || ''
  form.feishuAppSecret = ''
  feishuHasAppSecret.value = Boolean(feishu?.hasAppSecret)
  feishuAppSecretMasked.value = feishu?.appSecretMasked || ''
  markClean()
}

async function resolveTenantMeta() {
  if (!tenantId.value) {
    return
  }
  try {
    const options = await fetchTenantOptions()
    const found = options.find(item => item.tenantId === tenantId.value)
    if (found) {
      tenantMeta.value = found
      if (!tenantName.value) {
        tenantName.value = found.tenantName
      }
    }
  } catch {
    // 企业信息解析失败时回退路由参数展示，不阻断配置加载
  }
}

async function load() {
  if (!tenantId.value) {
    managementTips.error('缺少企业 ID，无法加载配置')
    return
  }
  loading.value = true
  capabilityError.value = ''
  try {
    await resolveTenantMeta()
    applyConfig(await getTenantConfig(tenantId.value))
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

function applyEdgePreset(pixels: number) {
  form.imageMaxWidth = pixels
  form.imageMaxHeight = pixels
}

function buildPolicy(): FilePolicy {
  return {
    global: {
      maxFileSizeBytes: mbToBytes(form.maxFileSizeMb),
      maxFilesPerMessage: form.maxFilesPerMessage,
      maxTotalSizeBytes: mbToBytes(form.maxTotalSizeMb),
    },
    categories: form.imageEnabled
      ? {
          IMAGE: {
            extensions: form.imageExtensions,
            maxWidth: form.imageMaxWidth || null,
            maxHeight: form.imageMaxHeight || null,
            maxPixels: form.imageMaxPixels || null,
          },
        }
      : {},
  }
}

function validate(): string | undefined {
  if (form.imageEnabled && !form.imageExtensions.length) {
    return '图片分类已启用，请至少保留一种允许格式'
  }
  if (form.maxFileSizeMb <= 0) {
    return '单文件大小上限必须大于 0'
  }
  if (form.maxTotalSizeMb < form.maxFileSizeMb) {
    return '单条消息总大小上限不能小于单文件上限'
  }
  if (form.retentionPreset === 'custom' && (!form.fileRetentionDays || form.fileRetentionDays > 3650)) {
    return '自定义保留天数需在 1～3650 之间'
  }
  if (form.feishuEnabled) {
    if (!form.feishuAppId.trim()) {
      return '开启飞书集成时请填写 App ID'
    }
    if (!form.feishuAppSecret.trim() && !feishuHasAppSecret.value) {
      return '开启飞书集成时请填写 App Secret'
    }
  }
  return undefined
}

async function save() {
  const validationError = validate()
  if (validationError) {
    managementTips.error(validationError)
    return
  }
  if (!canUpdate.value) {
    return
  }
  saving.value = true
  capabilityError.value = ''
  try {
    const saved = await saveTenantConfig({
      revision: detail.value?.revision ?? 0,
      tenantId: Number(tenantId.value),
      enterpriseType: form.enterpriseType,
      fileUploadEnabled: form.fileUploadEnabled,
      filePolicyJson: buildPolicy(),
      uiFeatureJson: { imageUploadEntry: form.uiImageUploadEntry, imagePreview: form.uiImagePreview },
      feishuConfigJson: {
        enabled: form.feishuEnabled,
        baseUrl: form.feishuBaseUrl.trim() || 'https://open.feishu.cn',
        appId: form.feishuAppId.trim(),
        appSecret: form.feishuAppSecret.trim(),
      },
      fileRetentionDays: form.fileRetentionDays,
    })
    applyConfig(saved)
    managementTips.success(`能力配置已保存（修订 #${saved.revision}），工作台即时生效。`)
  } catch (reason) {
    if (reason instanceof ApiError && reason.code === 409) {
      capabilityError.value = reason.message
    } else {
      managementTips.error(errorMessage(reason))
    }
  } finally {
    saving.value = false
  }
}

function gotoModels() {
  capabilityError.value = ''
  void router.push('/management/models')
}

onMounted(() => {
  void load()
})
</script>

<template>
  <ManagementShell :current="title">
    <SectionedEditorLayout
      back-path="/management/tenants"
      back-label="企业列表"
      eyebrow="企业管理 · 能力配置"
      :title="title"
      :code="tenantMeta?.tenantCode"
      :sections="sections"
      :readiness-done="readinessDone"
      :readiness-total="readinessChecks.length"
      :missing-items="missingItems"
      :meta-items="asideMeta"
      :tips="configTips"
      :dirty="dirty"
      :can-save="canUpdate"
      :saving="saving || loading"
      :save-label="dirty ? '保存配置' : '保存'"
      @save="save"
    >
      <template #status>
        <ElTag class="management-tag" type="primary">能力配置</ElTag>
        <ElTag v-if="!canUpdate" class="management-tag" type="info">只读</ElTag>
      </template>

      <template #messages>
        <!-- 能力冲突拦截 -->
        <div v-if="capabilityError" class="tc-conflict" role="alert">
          <ElAlert type="error" :closable="false" show-icon>
            <template #title>
              <div class="tc-conflict-body">
                <div class="tc-conflict-title">模型能力不匹配，保存被拦截</div>
                <div class="tc-conflict-reason">{{ capabilityError }}</div>
                <div class="tc-conflict-actions">
                  <ElButton v-if="isCapabilityConflict" type="primary" size="small" native-type="button" @click="gotoModels">
                    前往模型配置
                  </ElButton>
                  <ElButton size="small" native-type="button" @click="capabilityError = ''">我知道了</ElButton>
                </div>
              </div>
            </template>
          </ElAlert>
        </div>
      </template>

      <!-- 01 基础定位 -->
      <section id="sec-basics" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">01</span>
            <h2 class="mp-sec-title">基础定位</h2>
          </div>
          <span class="mp-sec-sub">企业类型软标签，用于分组统计</span>
        </div>
        <div class="mp-sec-body">
          <label class="management-field" style="max-width: 520px">
            <span class="management-field-label">企业类型</span>
            <ElSelect
              v-model="form.enterpriseType"
              filterable
              allow-create
              default-first-option
              :disabled="!canUpdate || saving"
              placeholder="选择或输入自定义类型"
            >
              <ElOption
                v-for="option in ENTERPRISE_TYPE_OPTIONS"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </ElSelect>
            <span class="management-field-hint">{{ enterpriseDescription(form.enterpriseType) }}</span>
          </label>
        </div>
      </section>

      <!-- 02 文件上传配置 -->
      <section id="sec-upload" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">02</span>
            <h2 class="mp-sec-title">文件上传配置</h2>
          </div>
          <span class="mp-sec-sub">关闭时隐藏全部上传入口；开启后按以下格式与限额校验</span>
        </div>
        <div class="mp-sec-body">
          <label class="management-field">
            <span class="management-field-label">文件上传总开关</span>
            <ElSwitch v-model="form.fileUploadEnabled" :disabled="!canUpdate || saving" active-text="开启" inactive-text="关闭" inline-prompt />
            <span class="management-field-hint">关闭后工作台不展示任何上传入口；开启时需保证生效模型支持对应能力。</span>
          </label>

          <template v-if="form.fileUploadEnabled">
            <div class="studio-subblock">
              <span class="studio-subblock-title">图片格式与全局限额</span>
              <label class="management-field" style="margin-bottom: 14px">
                <span class="management-field-label">允许图片格式</span>
                <ElCheckboxGroup v-model="form.imageExtensions" :disabled="!canUpdate || saving">
                  <ElCheckbox v-for="extension in IMAGE_EXTENSION_OPTIONS" :key="extension" :value="extension">
                    {{ extension }}
                  </ElCheckbox>
                </ElCheckboxGroup>
                <span class="management-field-hint">未勾选的格式将被前端与服务端双重拦截（首期仅开放图片，文档/音视频后续扩展）。</span>
              </label>

              <div class="management-form-grid">
                <label class="management-field">
                  <span class="management-field-label">单条消息最多文件数</span>
                  <ElInputNumber v-model="form.maxFilesPerMessage" :disabled="!canUpdate || saving" :min="1" :max="20" :step="1" />
                </label>
                <label class="management-field">
                  <span class="management-field-label">单文件大小上限（MB）</span>
                  <ElInputNumber v-model="form.maxFileSizeMb" :disabled="!canUpdate || saving" :min="0.1" :max="200" :step="1" :precision="1" />
                </label>
                <label class="management-field">
                  <span class="management-field-label">单条消息总大小上限（MB）</span>
                  <ElInputNumber v-model="form.maxTotalSizeMb" :disabled="!canUpdate || saving" :min="0.1" :max="1000" :step="1" :precision="1" />
                </label>
              </div>
            </div>

            <div class="studio-subblock">
              <span class="studio-subblock-title">文件保留天数</span>
              <ElRadioGroup
                :model-value="form.retentionPreset"
                :disabled="!canUpdate || saving"
                @update:model-value="preset => {
                  form.retentionPreset = preset as RetentionPreset
                  if (preset === 'days-30') form.fileRetentionDays = 30
                  else if (preset === 'days-90') form.fileRetentionDays = 90
                  else if (preset === 'forever') form.fileRetentionDays = 0
                }"
              >
                <ElRadio value="days-30">30 天</ElRadio>
                <ElRadio value="days-90">90 天</ElRadio>
                <ElRadio value="forever">永久</ElRadio>
                <ElRadio value="custom">自定义</ElRadio>
              </ElRadioGroup>
              <ElInputNumber
                v-if="form.retentionPreset === 'custom'"
                v-model="form.fileRetentionDays"
                :disabled="!canUpdate || saving"
                :min="1"
                :max="3650"
                :step="1"
                style="margin-left: 12px; width: 140px"
              />
              <p class="management-help" style="margin-top: 10px">0 天表示不自动清理；到期后消息内附件将不可再预览与下载。</p>
            </div>

            <ElCollapse v-model="advancedSizeOpen">
              <ElCollapseItem title="高级尺寸限制（默认最大 4096×4096 · 1600 万像素）" name="size">
                <div class="tc-row">
                  <label class="management-field">
                    <span class="management-field-label">最大宽度（px）</span>
                    <ElInputNumber v-model="form.imageMaxWidth" :disabled="!canUpdate || saving" :min="64" :max="8192" :step="64" />
                  </label>
                  <label class="management-field">
                    <span class="management-field-label">最大高度（px）</span>
                    <ElInputNumber v-model="form.imageMaxHeight" :disabled="!canUpdate || saving" :min="64" :max="8192" :step="64" />
                  </label>
                  <div class="tc-presets">
                    <ElButton size="small" native-type="button" :disabled="!canUpdate || saving" @click="applyEdgePreset(2048)">2K 预设</ElButton>
                    <ElButton size="small" native-type="button" :disabled="!canUpdate || saving" @click="applyEdgePreset(4096)">4K 预设</ElButton>
                  </div>
                </div>
                <label class="management-field" style="margin-top: 12px">
                  <span class="management-field-label">最大总像素档位</span>
                  <ElSelect v-model="form.imageMaxPixels" :disabled="!canUpdate || saving" style="width: 260px">
                    <ElOption v-for="option in IMAGE_PIXEL_OPTIONS" :key="String(option.value)" :label="option.label" :value="option.value" />
                  </ElSelect>
                </label>
              </ElCollapseItem>
            </ElCollapse>
          </template>
        </div>
      </section>

      <!-- 03 飞书知识库集成 -->
      <section id="sec-feishu" class="mp-sec-card">
        <div class="mp-sec-head">
          <div class="mp-sec-title-wrap">
            <span class="mp-sec-num">03</span>
            <h2 class="mp-sec-title">飞书知识库集成</h2>
          </div>
          <span class="mp-sec-sub">按企业隔离配置自建应用凭据，用于知识库飞书 Wiki/云文档预检与后台同步</span>
        </div>
        <div class="mp-sec-body">
          <label class="management-field">
            <span class="management-field-label">启用飞书集成</span>
            <ElSwitch v-model="form.feishuEnabled" :disabled="!canUpdate || saving" active-text="开启" inactive-text="关闭" inline-prompt />
            <span class="management-field-hint">开启后，本企业知识库导入飞书文档时自动按此处凭据换取并缓存应用令牌。</span>
          </label>

          <template v-if="form.feishuEnabled">
            <div class="management-form-grid">
              <label class="management-field">
                <span class="management-field-label">开放平台地址（Base URL）</span>
                <ElInput v-model="form.feishuBaseUrl" :disabled="!canUpdate || saving" placeholder="https://open.feishu.cn" />
                <span class="management-field-hint">国内飞书默认 https://open.feishu.cn；国际版 Lark 可填 https://open.larksuite.com。</span>
              </label>
              <label class="management-field">
                <span class="management-field-label">应用 App ID</span>
                <ElInput v-model="form.feishuAppId" :disabled="!canUpdate || saving" placeholder="例如 cli_a1b2c3d4e5f6" />
              </label>
            </div>

            <label class="management-field">
              <span class="management-field-label">应用 App Secret</span>
              <ElInput
                v-model="form.feishuAppSecret"
                type="password"
                show-password
                :disabled="!canUpdate || saving"
                :placeholder="feishuHasAppSecret ? `已配置（${feishuAppSecretMasked}），留空表示不修改` : '请输入飞书自建应用 App Secret'"
              />
              <span class="management-field-hint">
                需在飞书开放平台开通 wiki:wiki:readonly、docx:document:readonly 权限，并将该自建应用添加为目标 Wiki 空间成员。
              </span>
            </label>
          </template>
        </div>
      </section>
    </SectionedEditorLayout>
  </ManagementShell>
</template>

<style scoped>
.tc-card { border: 1px solid var(--ds-border-2, #e1e5ea); border-radius: 10px; padding: 12px 14px; }
.tc-card.is-off { opacity: .8; }
.tc-card-head { display: flex; align-items: center; gap: 8px; }
.tc-card-name { font-size: 13px; font-weight: 600; color: var(--ds-text, #101828); }
.tc-card-spacer { flex: 1; }
.tc-card-body { display: flex; flex-direction: column; gap: 14px; margin-top: 12px; }
.tc-card-off-hint { margin: 10px 0 0; font-size: 12px; color: var(--ds-text-muted, #98a2b3); }
.tc-card.is-placeholder { background: var(--ds-surface-subtle, #fafbfc); opacity: .75; }
.tc-row { display: flex; align-items: flex-end; gap: 14px; flex-wrap: wrap; }
.tc-row .management-field { flex: 1; min-width: 150px; }
.tc-presets { display: flex; gap: 8px; padding-bottom: 2px; }
.tc-conflict-body { display: flex; flex-direction: column; gap: 8px; }
.tc-conflict-title { font-weight: 600; }
.tc-conflict-reason { font-weight: 400; font-size: 12.5px; line-height: 1.7; }
.tc-conflict-actions { display: flex; gap: 8px; margin-top: 4px; }
</style>
