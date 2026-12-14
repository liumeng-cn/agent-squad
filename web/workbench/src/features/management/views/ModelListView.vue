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
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  deleteModel,
  disableModel,
  enableModel,
  listModels,
  setDefaultModel,
} from '../api/agentConfigApi'
import type { ConfigStatus, ModelConfigItem, ModelProvider } from '../model/agentConfig'
import { MODEL_PROVIDER_OPTIONS } from '../model/agentConfig'
import { formatTime, readinessLabels } from '../model/agentConfigLabels'
import { confirmManagement } from '../components/confirmManagement'
import { useTenantFilter } from '../composables/useTenantFilter'
import { useCatalogViewMode } from '../composables/useCatalogViewMode'
import ConfigCatalogTable from '../components/agent-config/ConfigCatalogTable.vue'
import ViewModeSwitch from '../components/agent-config/ViewModeSwitch.vue'
import ManagementShell from '../components/ManagementShell.vue'

/**
 * 模型目录：供应商与状态胶囊筛选，支持列表与卡片双模式并记忆选择。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:model:query'))
const canEdit = computed(() => access.can('management:model:edit'))
const canPublish = computed(() => access.can('management:model:publish'))

const models = ref<ModelConfigItem[]>([])
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const keyword = ref('')
const statusFilter = ref<'' | ConfigStatus>('')
const providerFilter = ref<'' | ModelProvider>('')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return models.value.filter(item => {
    const matchStatus = !statusFilter.value || item.status === statusFilter.value
    const matchProvider = !providerFilter.value || item.provider === providerFilter.value
    const matchText =
      !q ||
      [item.modelName, item.modelCode, item.description, item.modelIdentifier, item.baseUrl, item.providerDesc].some(v =>
        (v || '').toLowerCase().includes(q),
      )
    return matchStatus && matchProvider && matchText
  })
})

function dotClass(model: ModelConfigItem) {
  if (model.status !== 'ENABLED') return 'is-disabled'
  return model.readiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(model: ModelConfigItem) {
  if (model.status !== 'ENABLED') return '已停用'
  return readinessLabels[model.readiness]
}

function canSetDefault(model: ModelConfigItem) {
  return canPublish.value && model.status === 'ENABLED' && model.readiness === 'READY' && !model.isDefault
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    models.value = await listModels({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function makeDefault(model: ModelConfigItem) {
  const message = `将“${model.modelName}”设为平台默认模型？未显式指定模型的 Agent 将统一使用它。`
  if (!(await confirmManagement(message, { confirmText: '设为默认' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await setDefaultModel(model.modelId, model.revision)
    notice.value = `“${model.modelName}”已设为平台默认模型。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function toggleStatus(model: ModelConfigItem) {
  const disabling = model.status === 'ENABLED'
  const message = disabling
    ? `停用“${model.modelName}”？停用后不可再被 Agent 关联；被启用 Agent 引用或作为平台默认模型时无法停用。`
    : `启用“${model.modelName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    if (disabling) {
      await disableModel(model.modelId, model.revision)
    } else {
      await enableModel(model.modelId, model.revision)
    }
    notice.value = `“${model.modelName}”已${disabling ? '停用' : '启用'}。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function removeModel(model: ModelConfigItem) {
  const message = `删除“${model.modelName}”？删除后将从列表隐藏；仍被 Agent 引用或作为平台默认模型时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await deleteModel(model.modelId, model.revision)
    notice.value = `“${model.modelName}”已删除。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

/** 已发布或已被关联的资源不允许删除，避免点击后才被后端拒绝。 */
function deleteBlockReason(model: ModelConfigItem) {
  if (model.isDefault) return '默认模型不能删除'
  if (model.usageCount > 0) return '已被 Agent 使用，不能删除'
  return ''
}

function openEdit(model: ModelConfigItem) {
  void router.push({ path: `/management/models/${model.modelId}`, query: { mode: 'edit' } })
}

function open(model: ModelConfigItem) {
  void router.push(`/management/models/${model.modelId}`)
}

onMounted(() => {
  // 编辑页保存成功后跳回列表，用 query 透出结果提示并立即清理，避免刷新重复展示
  const savedNotice = route.query.notice
  if (typeof savedNotice === 'string' && savedNotice) {
    notice.value = savedNotice
    void router.replace({ path: route.path })
  }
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
        <p class="management-empty-desc">当前角色尚未授予模型查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === '' }" @click="statusFilter = ''">
            全部 {{ models.length }}
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'">
            启用
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'">
            停用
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
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索模型名称、编码或标识" />
          <ElButton
            v-if="canEdit"
            type="primary"
            native-type="button"
            class="management-primary"
            @click="router.push('/management/models/new')"
          >
            + 新建模型
          </ElButton>
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <div class="studio-pills" role="group" aria-label="供应商筛选">
        <button type="button" class="studio-pill" :class="{ 'is-active': providerFilter === '' }" @click="providerFilter = ''">
          全部供应商
        </button>
        <button
          v-for="option in MODEL_PROVIDER_OPTIONS"
          :key="option.value"
          type="button"
          class="studio-pill"
          :class="{ 'is-active': providerFilter === option.value }"
          @click="providerFilter = option.value"
        >
          {{ option.label }}
        </button>
      </div>

      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <ElAlert v-if="notice" class="management-notice" role="status" type="success" :title="notice" show-icon :closable="false" />

      <ConfigCatalogTable
        v-if="viewMode === 'list'"
        :rows="filtered"
        :loading="loading"
        empty-text="暂无符合条件的模型"
      >
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="模型名称" min-width="180">
          <template #default="{ row }: { row: ModelConfigItem }">
            <div class="management-cell-main">
              <span class="management-cell-title">
                {{ row.modelName }}
                <ElTag v-if="row.isDefault" class="management-tag" type="warning" effect="dark" size="small">默认</ElTag>
              </span>
            </div>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="模型编码" min-width="180" show-overflow-tooltip>
          <template #default="{ row }: { row: ModelConfigItem }">
            <span class="catalog-code-link" title="查看只读配置详情" @click.stop="open(row)">{{ row.modelCode }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="providerDesc" label="供应商" min-width="110" show-overflow-tooltip />
        <ElTableColumn prop="modelIdentifier" label="上游模型标识" min-width="200" show-overflow-tooltip />
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="能力" min-width="90">
          <template #default="{ row }: { row: ModelConfigItem }">
            <ElTag v-if="row.supportsImageInput || row.capabilitiesJson?.supportsImageInput" class="management-tag" type="primary" effect="plain" size="small">视觉</ElTag>
            <span v-else>—</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="状态" min-width="110">
          <template #default="{ row }: { row: ModelConfigItem }">{{ dotTitle(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="90" />
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: ModelConfigItem }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="操作" min-width="220" fixed="right">
          <template #default="{ row }: { row: ModelConfigItem }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton
                v-if="canSetDefault(row)"
                link
                type="primary"
                native-type="button"
                :disabled="busy"
                @click="makeDefault(row)"
              >
                设为默认
              </ElButton>
              <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(row) : open(row)">
                {{ canEdit ? '编辑' : '查看' }}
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
                @click="removeModel(row)"
              >
                删除
              </ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>

      <div v-else v-loading="loading">
        <div v-if="!filtered.length" class="management-card">
          <ElEmpty description="暂无符合条件的模型" :image-size="68" />
        </div>

        <div v-else class="studio-gallery">
          <article v-for="model in filtered" :key="model.modelId" class="studio-card" @click="open(model)">
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar is-http">AI</span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="model.modelName">
                      {{ model.modelName }}
                      <ElTag v-if="model.isDefault" class="management-tag" type="warning" effect="dark" size="small" style="margin-left: 6px">
                        默认
                      </ElTag>
                    </div>
                    <div class="studio-card-meta">
                      <span>{{ model.providerDesc }}</span>
                      <span>·</span>
                      <span>{{ dotTitle(model) }}</span>
                      <template v-if="canFilterTenant">
                        <span>·</span>
                        <span>{{ tenantNameOf(model.tenantId) }}</span>
                      </template>
                    </div>
                    <div class="studio-card-tags">
                      <ElTag
                        v-if="model.supportsImageInput || model.capabilitiesJson?.supportsImageInput"
                        class="management-tag"
                        type="primary"
                        effect="plain"
                        size="small"
                        title="支持图片识别（视觉输入）"
                      >
                        视觉
                      </ElTag>
                    </div>
                  </div>
                </div>
                <span class="studio-dot" :class="dotClass(model)" :title="dotTitle(model)" />
              </div>

              <p class="studio-card-desc" style="margin-top: 12px">
                {{ model.description || '尚未填写模型用途说明' }}
              </p>
              <div class="studio-card-code" style="margin-top: 6px">{{ model.modelCode }}</div>
              <div class="studio-card-code" style="margin-top: 4px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap" :title="model.modelIdentifier">
                {{ model.modelIdentifier || '未配置上游模型标识' }}
              </div>
              <div class="studio-card-code" style="margin-top: 2px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap" :title="model.baseUrl">
                {{ model.baseUrl || '未配置接口地址' }}
              </div>
            </div>

            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats">
                <span>{{ dotTitle(model) }}</span>
                <span>·</span>
                <span>引用 {{ model.usageCount }}</span>
              </span>
              <div class="studio-card-actions">
                <button
                  v-if="canSetDefault(model)"
                  type="button"
                  class="studio-pub-chip"
                  :disabled="busy"
                  @click="makeDefault(model)"
                >
                  设为默认
                </button>
                <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(model) : open(model)">
                  {{ canEdit ? '编辑' : '查看' }}
                </ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleStatus(model)">
                        {{ model.status === 'ENABLED' ? '停用模型' : '启用模型' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="Boolean(deleteBlockReason(model))" @click="removeModel(model)">
                        <span :title="deleteBlockReason(model)" style="color: #dc2626">删除模型</span>
                      </ElDropdownItem>
                    </ElDropdownMenu>
                  </template>
                </ElDropdown>
              </div>
            </footer>
          </article>
        </div>
      </div>
    </template>
  </ManagementShell>
</template>

<style scoped>
.studio-card-tags { display: flex; align-items: center; gap: 6px; margin-top: 6px; }
</style>