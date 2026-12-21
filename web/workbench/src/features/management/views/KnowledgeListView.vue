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
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  createKnowledge, deleteKnowledge, disableKnowledge, enableKnowledge,
  listKnowledges, listVectorStores, saveKnowledge,
} from '../api/businessApi'
import { listAgentModelOptions } from '../api/agentConfigApi'
import type { ModelOption } from '../model/agentConfig'
import type { Knowledge, KnowledgeSave, VectorStore } from '../model/business'
import { readinessLabels, formatTime } from '../model/agentConfigLabels'
import { managementTips } from '../composables/useManagementTips'
import { confirmManagement } from '../components/confirmManagement'
import { useTenantFilter } from '../composables/useTenantFilter'
import { useCatalogViewMode } from '../composables/useCatalogViewMode'
import ConfigCatalogTable from '../components/agent-config/ConfigCatalogTable.vue'
import ManagementDialog from '../components/ManagementDialog.vue'
import ViewModeSwitch from '../components/agent-config/ViewModeSwitch.vue'
import ManagementShell from '../components/ManagementShell.vue'

/** 知识库目录：召回参数、就绪状态与文档规模，详情页承载文档树与索引任务。 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:knowledge:query'))
const canEdit = computed(() => access.can('management:knowledge:edit'))
const canPublish = computed(() => access.can('management:knowledge:publish'))

const rows = ref<Knowledge[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const statusFilter = ref('')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return rows.value.filter(item => {
    const matchStatus = !statusFilter.value || item.status === statusFilter.value
    const matchText = !q || [item.knowledgeName, item.knowledgeCode, item.description, item.tags]
      .some(v => (v || '').toLowerCase().includes(q))
    return matchStatus && matchText
  })
})

function dotClass(item: Knowledge) {
  if (item.status !== 'ENABLED') return 'is-disabled'
  return item.readiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(item: Knowledge) {
  if (item.status !== 'ENABLED') return '已停用'
  return readinessLabels[item.readiness]
}

async function load() {
  loading.value = true
  try {
    rows.value = await listKnowledges({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

const vectorStores = ref<VectorStore[]>([])
const models = ref<ModelOption[]>([])

async function loadOptions() {
  try { vectorStores.value = await listVectorStores() } catch { vectorStores.value = [] }
  try { models.value = await listAgentModelOptions() } catch { models.value = [] }
}

// 编辑弹窗
const editing = ref<Knowledge | null>(null)
const dialogOpen = ref(false)
const saving = ref(false)
const form = ref<KnowledgeSave>(emptyForm())

function emptyForm(): KnowledgeSave {
  return {
    knowledgeName: '', description: '', coverUrl: '', tags: '',
    vectorStoreId: '', embeddingModelId: '', maxResults: 5, minScore: 0,
  }
}
const dirty = computed(() => Boolean(form.value.knowledgeName))

function openCreate() {
  editing.value = null
  form.value = emptyForm()
  dialogOpen.value = true
}

function openEdit(item: Knowledge) {
  editing.value = item
  form.value = {
    revision: item.revision,
    tenantId: item.tenantId,
    knowledgeName: item.knowledgeName,
    description: item.description,
    coverUrl: item.coverUrl,
    tags: item.tags,
    vectorStoreId: item.vectorStoreId,
    embeddingModelId: item.embeddingModelId,
    maxResults: item.maxResults,
    minScore: Number(item.minScore ?? 0),
  }
  dialogOpen.value = true
}

async function save() {
  if (!form.value.knowledgeName.trim()) {
    managementTips.error('请填写知识库名称')
    return
  }
  saving.value = true
  try {
    const body: KnowledgeSave = { ...form.value }
    if (!editing.value) delete body.revision
    if (editing.value) {
      await saveKnowledge(editing.value.knowledgeId, body)
    } else {
      await createKnowledge(body)
    }
    managementTips.success(`“${body.knowledgeName}”已保存。`)
    dialogOpen.value = false
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

async function toggleStatus(item: Knowledge) {
  const disabling = item.status === 'ENABLED'
  if (!(await confirmManagement(
    `${disabling ? '停用' : '启用'}“${item.knowledgeName}”？停用后不再参与检索召回。`,
    { danger: disabling, confirmText: disabling ? '停用' : '启用' },
  ))) return
  busy.value = true
  try {
    const action = disabling ? disableKnowledge : enableKnowledge
    await action(item.knowledgeId, item.revision)
    managementTips.success(`“${item.knowledgeName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function remove(item: Knowledge) {
  if (!(await confirmManagement(`删除“${item.knowledgeName}”？知识库下的文档与切片将一并隐藏。`, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteKnowledge(item.knowledgeId, item.revision)
    managementTips.success(`“${item.knowledgeName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function openDetail(item: Knowledge) {
  void router.push(`/management/knowledges/${item.knowledgeId}`)
}

onMounted(() => {
  const notice = route.query.notice
  if (typeof notice === 'string' && notice) {
    managementTips.success(notice)
    void router.replace({ path: route.path })
  }
  void loadTenants()
  void loadOptions()
  if (canQuery.value) void load()
})
</script>

<template>
  <ManagementShell>
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty">
        <p class="management-empty-title">暂无查询权限</p>
        <p class="management-empty-desc">当前角色尚未授予知识库查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === '' }" @click="statusFilter = ''">全部 {{ rows.length }}</button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'">启用</button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'">停用</button>
        </div>
        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部企业" style="width: 168px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索名称、编码或标签" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" @click="openCreate">+ 新建知识库</ElButton>
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <ConfigCatalogTable v-if="viewMode === 'list'" :rows="filtered" :loading="loading" empty-text="暂无符合条件的知识库">
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="知识库名称" min-width="190">
          <template #default="{ row }: { row: Knowledge }">
            <div class="management-cell-main">
              <span class="catalog-code-link" title="查看文档与切片" @click.stop="openDetail(row)">{{ row.knowledgeName }}</span>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="knowledgeCode" label="编码" min-width="170" show-overflow-tooltip />
        <ElTableColumn prop="description" label="描述" min-width="200" show-overflow-tooltip />
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="规模" min-width="130">
          <template #default="{ row }: { row: Knowledge }">{{ row.docCount }} 文档 · {{ row.segmentCount }} 切片</template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="状态" min-width="110">
          <template #default="{ row }: { row: Knowledge }">{{ dotTitle(row) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: Knowledge }"><span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span></template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="操作" min-width="260" fixed="right">
          <template #default="{ row }: { row: Knowledge }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="openDetail(row)">文档</ElButton>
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
        <div v-if="!filtered.length" class="management-card"><ElEmpty description="暂无符合条件的知识库" :image-size="68" /></div>
        <div v-else class="studio-gallery">
          <article v-for="item in filtered" :key="item.knowledgeId" class="studio-card" @click="openDetail(item)">
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar is-master">KB</span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="item.knowledgeName">{{ item.knowledgeName }}</div>
                    <div class="studio-card-meta">
                      <span>{{ dotTitle(item) }}</span>
                      <template v-if="canFilterTenant"><span>·</span><span>{{ tenantNameOf(item.tenantId) }}</span></template>
                    </div>
                  </div>
                </div>
                <span class="studio-dot" :class="dotClass(item)" :title="dotTitle(item)" />
              </div>
              <p class="studio-card-desc" style="margin-top: 12px">{{ item.description || '尚未填写知识库说明' }}</p>
              <div class="studio-card-code" style="margin-top: 6px">{{ item.knowledgeCode }}</div>
              <div class="studio-card-code" style="margin-top: 4px">召回 {{ item.maxResults }} 条 · 阈值 {{ item.minScore }}</div>
            </div>
            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats"><span>{{ item.docCount }} 文档</span><span>·</span><span>{{ item.segmentCount }} 切片</span></span>
              <div class="studio-card-actions">
                <ElButton link type="primary" native-type="button" @click="openDetail(item)">文档</ElButton>
                <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(item)">编辑</ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleStatus(item)">
                        {{ item.status === 'ENABLED' ? '停用知识库' : '启用知识库' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="busy" @click="remove(item)">
                        <span style="color: var(--ds-danger)">删除知识库</span>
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

    <ManagementDialog v-if="dialogOpen" :title="editing ? '编辑知识库' : '新建知识库'" :busy="saving" :dirty="dirty" @close="dialogOpen = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="名称" required><ElInput v-model="form.knowledgeName" maxlength="120" placeholder="例如：产品手册知识库" /></ElFormItem>
        <ElFormItem label="描述"><ElInput v-model="form.description" type="textarea" :rows="2" maxlength="500" /></ElFormItem>
        <ElFormItem label="标签"><ElInput v-model="form.tags" placeholder="逗号分隔，例如：产品,手册" /></ElFormItem>
        <div class="management-form-grid">
          <ElFormItem label="向量库">
            <ElSelect v-model="form.vectorStoreId" clearable placeholder="暂不绑定" style="width: 100%">
              <ElOption v-for="item in vectorStores" :key="item.vectorStoreId" :label="item.storeName" :value="item.vectorStoreId" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="向量模型">
            <ElSelect v-model="form.embeddingModelId" clearable placeholder="暂不绑定" style="width: 100%">
              <ElOption v-for="item in models" :key="item.modelId" :label="item.modelName" :value="item.modelId" />
            </ElSelect>
          </ElFormItem>
        </div>
        <p class="management-field-hint">未绑定向量库或向量模型时，知识库为「未就绪」，可先暂存后再补齐。</p>
        <div class="management-form-grid">
          <ElFormItem label="召回条数"><ElInputNumber v-model="form.maxResults" :min="1" :max="50" controls-position="right" style="width: 100%" /></ElFormItem>
          <ElFormItem label="最低分数"><ElInputNumber v-model="form.minScore" :min="0" :max="1" :step="0.05" :precision="2" controls-position="right" style="width: 100%" /></ElFormItem>
        </div>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="saving" class="management-primary" @click="save">保存</ElButton>
      </template>
    </ManagementDialog>
  </ManagementShell>
</template>
