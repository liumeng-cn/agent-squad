<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import {
  ElButton,
  ElInput,
  ElOption,
  ElSelect,
  ElTableColumn,
  ElTag,
} from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  deleteModel,
  disableModel,
  enableModel,
  listModels,
  setDefaultModel,
} from '../api/agentConfigApi'
import type { ConfigStatus, ModelConfigItem, ModelProvider, ModelPurpose } from '../model/agentConfig'
import { MODEL_PROVIDER_OPTIONS } from '../model/agentConfig'
import { formatTime, readinessLabels } from '../model/agentConfigLabels'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 模型目录（纯表格列表）：支持用途、供应商、状态与所属范围筛选。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:model:query'))
const canEdit = computed(() => access.can('management:model:edit'))
const canPublish = computed(() => access.can('management:model:publish'))

const models = ref<ModelConfigItem[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const statusFilter = ref<'' | ConfigStatus>('')
const purposeFilter = ref<'' | ModelPurpose>('')
const providerFilter = ref<'' | ModelProvider>('')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return models.value.filter(item => {
    const matchStatus = !statusFilter.value || item.status === statusFilter.value
    const matchPurpose = !purposeFilter.value || (item.modelPurpose ?? 'CHAT') === purposeFilter.value
    const matchProvider = !providerFilter.value || item.provider === providerFilter.value
    const matchText =
      !q ||
      [item.modelName, item.modelCode, item.description, item.modelIdentifier, item.baseUrl, item.providerDesc].some(v =>
        (v || '').toLowerCase().includes(q),
      )
    return matchStatus && matchPurpose && matchProvider && matchText
  })
})

function statusLabel(model: ModelConfigItem) {
  if (model.status !== 'ENABLED') return '已停用'
  return readinessLabels[model.readiness]
}

function canRowEdit(model: ModelConfigItem) {
  return canEdit.value && !isReadOnlyGlobal(model.tenantId)
}

function canRowPublish(model: ModelConfigItem) {
  return canPublish.value && !isReadOnlyGlobal(model.tenantId)
}

function canSetDefault(model: ModelConfigItem) {
  return canRowPublish(model) && model.status === 'ENABLED' && model.readiness === 'READY' && !model.isDefault
}

async function load() {
  loading.value = true
  try {
    models.value = await listModels({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function makeDefault(model: ModelConfigItem) {
  const message = `将“${model.modelName}”设为默认模型？未显式指定模型的 Agent 将统一使用它。`
  if (!(await confirmManagement(message, { confirmText: '设为默认' }))) return
  busy.value = true
  try {
    await setDefaultModel(model.modelId, model.revision)
    managementTips.success(`“${model.modelName}”已设为默认模型。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function toggleStatus(model: ModelConfigItem) {
  const disabling = model.status === 'ENABLED'
  const message = disabling
    ? `停用“${model.modelName}”？停用后不可再被 Agent 或知识库关联；被启用资源引用或作为默认模型时无法停用。`
    : `启用“${model.modelName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) return
  busy.value = true
  try {
    if (disabling) {
      await disableModel(model.modelId, model.revision)
    } else {
      await enableModel(model.modelId, model.revision)
    }
    managementTips.success(`“${model.modelName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function removeModel(model: ModelConfigItem) {
  const message = `删除“${model.modelName}”？删除后将从列表隐藏；仍被引用或作为默认模型时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteModel(model.modelId, model.revision)
    managementTips.success(`“${model.modelName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function deleteBlockReason(model: ModelConfigItem) {
  if (model.isDefault) return '默认模型不能删除'
  if (model.usageCount > 0) return '已被引用，不能删除'
  return ''
}

function openDetail(model: ModelConfigItem) {
  void router.push({
    path: `/management/models/${model.modelId}`,
    query: canRowEdit(model) ? { mode: 'edit' } : undefined,
  })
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
        <p class="management-empty-desc">当前角色尚未授予模型查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态与用途筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === '' }" @click="statusFilter = ''">
            全部 {{ models.length }}
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'">
            启用
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'">
            停用
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': purposeFilter === 'CHAT' }" @click="purposeFilter = purposeFilter === 'CHAT' ? '' : 'CHAT'">
            对话模型
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': purposeFilter === 'EMBEDDING' }" @click="purposeFilter = purposeFilter === 'EMBEDDING' ? '' : 'EMBEDDING'">
            向量模型
          </button>
        </div>

        <div class="studio-toolbar-right">
          <ElSelect v-model="providerFilter" clearable placeholder="全部供应商" style="width: 150px">
            <ElOption v-for="option in MODEL_PROVIDER_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </ElSelect>
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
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
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的模型">
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="模型名称" min-width="190">
          <template #default="{ row }: { row: ModelConfigItem }">
            <div class="management-cell-main">
              <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.modelName }}</span>
              <ElTag v-if="row.isDefault" class="management-tag" type="warning" effect="dark" size="small">默认</ElTag>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="modelCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="用途" min-width="100">
          <template #default="{ row }: { row: ModelConfigItem }">
            <ElTag size="small" :type="row.modelPurpose === 'EMBEDDING' ? 'success' : 'primary'" effect="plain">
              {{ row.modelPurpose === 'EMBEDDING' ? '向量' : '对话' }}
            </ElTag>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: ModelConfigItem }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="providerDesc" label="供应商" min-width="115" show-overflow-tooltip />
        <ElTableColumn prop="modelIdentifier" label="上游模型标识" min-width="180" show-overflow-tooltip />
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="能力" min-width="80">
          <template #default="{ row }: { row: ModelConfigItem }">
            <ElTag v-if="row.supportsImageInput || row.capabilitiesJson?.supportsImageInput" class="management-tag" type="primary" effect="plain" size="small">视觉</ElTag>
            <span v-else>—</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="状态" min-width="105">
          <template #default="{ row }: { row: ModelConfigItem }">{{ statusLabel(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="70" />
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: ModelConfigItem }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {ModelConfigItem} -->
        <ElTableColumn label="操作" min-width="240" fixed="right">
          <template #default="{ row }: { row: ModelConfigItem }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton v-if="canSetDefault(row)" link type="primary" native-type="button" :disabled="busy" @click="makeDefault(row)">
                设为默认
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
                @click="removeModel(row)"
              >
                删除
              </ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>
    </template>
  </ManagementShell>
</template>
