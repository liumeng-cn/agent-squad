<script setup lang="ts">
import {
  vLoading,
  ElButton,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElEmpty,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElOption,
  ElSelect,
  ElTableColumn,
} from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  createVectorStore, deleteVectorStore, disableVectorStore, enableVectorStore,
  listVectorStores, saveVectorStore,
} from '../api/businessApi'
import type { VectorStore, VectorStoreProvider, VectorStoreSave } from '../model/business'
import { VECTOR_STORE_PROVIDER_OPTIONS } from '../model/business'
import { readinessLabels, formatTime } from '../model/agentConfigLabels'
import { managementTips } from '../composables/useManagementTips'
import { confirmManagement } from '../components/confirmManagement'
import { useTenantFilter } from '../composables/useTenantFilter'
import { useCatalogViewMode } from '../composables/useCatalogViewMode'
import ConfigCatalogTable from '../components/agent-config/ConfigCatalogTable.vue'
import ManagementDialog from '../components/ManagementDialog.vue'
import ViewModeSwitch from '../components/agent-config/ViewModeSwitch.vue'
import ManagementShell from '../components/ManagementShell.vue'

/** 向量库目录：连接配置、就绪状态与启停管理，沿用配置目录的列表/卡片双模式。 */
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:vector-store:query'))
const canEdit = computed(() => access.can('management:vector-store:edit'))
const canPublish = computed(() => access.can('management:vector-store:publish'))

const rows = ref<VectorStore[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const statusFilter = ref('')
const providerFilter = ref('' as '' | VectorStoreProvider)

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return rows.value.filter(item => {
    const matchStatus = !statusFilter.value || item.status === statusFilter.value
    const matchProvider = !providerFilter.value || item.provider === providerFilter.value
    const matchText = !q || [item.storeName, item.storeCode, item.host, item.databaseName, item.tableName, item.providerDesc]
      .some(v => (v || '').toLowerCase().includes(q))
    return matchStatus && matchProvider && matchText
  })
})

function dotClass(item: VectorStore) {
  if (item.status !== 'ENABLED') return 'is-disabled'
  return item.readiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(item: VectorStore) {
  if (item.status !== 'ENABLED') return '已停用'
  return readinessLabels[item.readiness]
}

async function load() {
  loading.value = true
  try {
    rows.value = await listVectorStores({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

// 编辑弹窗
const editing = ref<VectorStore | null>(null)
const dialogOpen = ref(false)
const saving = ref(false)
const configText = ref('{}')
const form = ref<VectorStoreSave>(emptyForm())

function emptyForm(): VectorStoreSave {
  return {
    storeName: '', provider: 'PGVECTOR', host: '', port: 5432, username: '', password: '',
    databaseName: '', tableName: '', dimension: 1536, configJson: {},
  }
}

const dirty = computed(() => Boolean(form.value.storeName) || configText.value !== '{}')

function openCreate() {
  editing.value = null
  form.value = emptyForm()
  configText.value = '{}'
  dialogOpen.value = true
}

function openEdit(item: VectorStore) {
  editing.value = item
  form.value = {
    revision: item.revision,
    tenantId: item.tenantId,
    storeName: item.storeName,
    provider: item.provider,
    host: item.host,
    port: item.port,
    username: '',
    password: '',
    databaseName: item.databaseName,
    tableName: item.tableName,
    dimension: item.dimension,
    configJson: item.configJson ?? {},
  }
  configText.value = JSON.stringify(item.configJson ?? {}, null, 2)
  dialogOpen.value = true
}

function parseConfig(): Record<string, unknown> | null {
  try {
    const parsed = JSON.parse(configText.value || '{}') as unknown
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      managementTips.error('扩展配置必须是 JSON 对象')
      return null
    }
    return parsed as Record<string, unknown>
  } catch {
    managementTips.error('扩展配置不是合法的 JSON')
    return null
  }
}

async function save() {
  const config = parseConfig()
  if (!config) return
  if (!form.value.storeName.trim()) {
    managementTips.error('请填写向量库名称')
    return
  }
  saving.value = true
  try {
    const body: VectorStoreSave = { ...form.value, configJson: config }
    if (!editing.value) delete body.revision
    if (editing.value) {
      await saveVectorStore(editing.value.vectorStoreId, body)
      managementTips.success(`“${body.storeName}”已保存。`)
    } else {
      await createVectorStore(body)
      managementTips.success(`“${body.storeName}”已创建。`)
    }
    dialogOpen.value = false
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

async function toggleStatus(item: VectorStore) {
  const disabling = item.status === 'ENABLED'
  if (!(await confirmManagement(
    `${disabling ? '停用' : '启用'}“${item.storeName}”？停用后不可再被知识库关联。`,
    { danger: disabling, confirmText: disabling ? '停用' : '启用' },
  ))) return
  busy.value = true
  try {
    const action = disabling ? disableVectorStore : enableVectorStore
    await action(item.vectorStoreId, item.revision)
    managementTips.success(`“${item.storeName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function remove(item: VectorStore) {
  if (!(await confirmManagement(`删除“${item.storeName}”？仍被知识库关联时无法删除。`, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteVectorStore(item.vectorStoreId, item.revision)
    managementTips.success(`“${item.storeName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  void loadTenants()
  if (canQuery.value) void load()
})
</script>

<template>
  <ManagementShell>
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty">
        <p class="management-empty-title">暂无查询权限</p>
        <p class="management-empty-desc">当前角色尚未授予向量库查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === '' }" @click="statusFilter = ''">
            全部 {{ rows.length }}
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'">启用</button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'">停用</button>
        </div>
        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部企业" style="width: 168px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索名称、地址或库表" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" @click="openCreate">+ 新建向量库</ElButton>
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <div class="studio-pills" role="group" aria-label="供应商筛选">
        <button type="button" class="studio-pill" :class="{ 'is-active': providerFilter === '' }" @click="providerFilter = ''">全部供应商</button>
        <button
          v-for="option in VECTOR_STORE_PROVIDER_OPTIONS"
          :key="option.value"
          type="button"
          class="studio-pill"
          :class="{ 'is-active': providerFilter === option.value }"
          @click="providerFilter = option.value"
        >{{ option.label }}</button>
      </div>

      <ConfigCatalogTable v-if="viewMode === 'list'" :rows="filtered" :loading="loading" empty-text="暂无符合条件的向量库">
        <!-- @vue-generic {VectorStore} -->
        <ElTableColumn label="向量库名称" min-width="180">
          <template #default="{ row }: { row: VectorStore }">
            <div class="management-cell-main"><span class="management-cell-title">{{ row.storeName }}</span></div>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="storeCode" label="编码" min-width="170" show-overflow-tooltip />
        <ElTableColumn prop="providerDesc" label="供应商" min-width="150" show-overflow-tooltip />
        <ElTableColumn prop="host" label="地址" min-width="190" show-overflow-tooltip />
        <ElTableColumn prop="databaseName" label="库 / 表" min-width="160" show-overflow-tooltip />
        <!-- @vue-generic {VectorStore} -->
        <ElTableColumn label="状态" min-width="110">
          <template #default="{ row }: { row: VectorStore }">{{ dotTitle(row) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {VectorStore} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: VectorStore }"><span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span></template>
        </ElTableColumn>
        <!-- @vue-generic {VectorStore} -->
        <ElTableColumn label="操作" min-width="200" fixed="right">
          <template #default="{ row }: { row: VectorStore }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(row)">编辑</ElButton>
              <ElButton v-if="canPublish" link type="primary" native-type="button" :disabled="busy" @click="toggleStatus(row)">
                {{ row.status === 'ENABLED' ? '停用' : '启用' }}
              </ElButton>
              <ElButton v-if="canPublish" link type="danger" native-type="button" :disabled="busy" @click="remove(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>

      <div v-else v-loading="loading">
        <div v-if="!filtered.length" class="management-card"><ElEmpty description="暂无符合条件的向量库" :image-size="68" /></div>
        <div v-else class="studio-gallery">
          <article v-for="item in filtered" :key="item.vectorStoreId" class="studio-card">
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar is-http">DB</span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="item.storeName">{{ item.storeName }}</div>
                    <div class="studio-card-meta">
                      <span>{{ item.providerDesc }}</span><span>·</span><span>{{ dotTitle(item) }}</span>
                      <template v-if="canFilterTenant"><span>·</span><span>{{ tenantNameOf(item.tenantId) }}</span></template>
                    </div>
                  </div>
                </div>
                <span class="studio-dot" :class="dotClass(item)" :title="dotTitle(item)" />
              </div>
              <p class="studio-card-desc" style="margin-top: 12px">{{ item.host || '未配置服务地址' }}:{{ item.port ?? '—' }}</p>
              <div class="studio-card-code" style="margin-top: 6px">{{ item.storeCode }}</div>
              <div class="studio-card-code" style="margin-top: 4px">{{ item.databaseName || '未配置数据库' }} / {{ item.tableName || '未配置表名' }}</div>
            </div>
            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats"><span>{{ readinessLabels[item.readiness] }}</span><span>·</span><span>{{ item.dimension || '—' }} 维</span></span>
              <div class="studio-card-actions">
                <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(item)">编辑</ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleStatus(item)">
                        {{ item.status === 'ENABLED' ? '停用向量库' : '启用向量库' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="busy" @click="remove(item)">
                        <span style="color: var(--ds-danger)">删除向量库</span>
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

    <ManagementDialog v-if="dialogOpen" :title="editing ? '编辑向量库' : '新建向量库'" :busy="saving" :dirty="dirty" @close="dialogOpen = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="名称" required><ElInput v-model="form.storeName" maxlength="120" placeholder="例如：主向量库" /></ElFormItem>
        <ElFormItem label="供应商" required>
          <ElSelect v-model="form.provider" style="width: 100%">
            <ElOption v-for="option in VECTOR_STORE_PROVIDER_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </ElSelect>
        </ElFormItem>
        <div class="management-form-grid">
          <ElFormItem label="服务地址"><ElInput v-model="form.host" placeholder="127.0.0.1" /></ElFormItem>
          <ElFormItem label="端口"><ElInputNumber v-model="form.port" :min="1" :max="65535" controls-position="right" style="width: 100%" /></ElFormItem>
        </div>
        <div class="management-form-grid">
          <ElFormItem label="用户名"><ElInput v-model="form.username" placeholder="留空表示不配置" /></ElFormItem>
          <ElFormItem label="密码"><ElInput v-model="form.password" type="password" show-password :placeholder="editing?.hasPassword ? '留空沿用已存密码' : '可选'" /></ElFormItem>
        </div>
        <div class="management-form-grid">
          <ElFormItem label="数据库名"><ElInput v-model="form.databaseName" /></ElFormItem>
          <ElFormItem label="表名 / 集合名"><ElInput v-model="form.tableName" /></ElFormItem>
        </div>
        <ElFormItem label="向量维数"><ElInputNumber v-model="form.dimension" :min="1" controls-position="right" style="width: 100%" /></ElFormItem>
        <ElFormItem label="扩展配置（JSON 对象）">
          <ElInput v-model="configText" type="textarea" :rows="4" placeholder="{}" />
        </ElFormItem>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="saving" class="management-primary" @click="save">保存</ElButton>
      </template>
    </ManagementDialog>
  </ManagementShell>
</template>
