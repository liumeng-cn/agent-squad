<script setup lang="ts">
import { ElButton, ElInput, ElOption, ElSelect, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  deleteKnowledge, disableKnowledge, enableKnowledge, listKnowledges,
} from '../api/knowledgeApi'
import type { Knowledge } from '../model/knowledge'
import { readinessLabels, formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 知识库目录（纯表格列表）：新建与编辑统一进入独立详情页。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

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

function statusLabel(item: Knowledge) {
  if (item.status !== 'ENABLED') return '已停用'
  return readinessLabels[item.readiness]
}

function canRowEdit(item: Knowledge) {
  return canEdit.value && !isReadOnlyGlobal(item.tenantId)
}

function canRowPublish(item: Knowledge) {
  return canPublish.value && !isReadOnlyGlobal(item.tenantId)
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

function openCreate() {
  void router.push('/management/knowledges/new')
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
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索名称、编码或标签" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" @click="openCreate">+ 新建知识库</ElButton>
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的知识库">
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="知识库名称" min-width="190">
          <template #default="{ row }: { row: Knowledge }">
            <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.knowledgeName }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="knowledgeCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: Knowledge }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="description" label="描述" min-width="200" show-overflow-tooltip />
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="规模" min-width="135">
          <template #default="{ row }: { row: Knowledge }">{{ row.docCount }} 文档 · {{ row.segmentCount }} 切片</template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="状态" min-width="105">
          <template #default="{ row }: { row: Knowledge }">{{ statusLabel(row) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: Knowledge }"><span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span></template>
        </ElTableColumn>
        <!-- @vue-generic {Knowledge} -->
        <ElTableColumn label="操作" min-width="180" fixed="right">
          <template #default="{ row }: { row: Knowledge }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="openDetail(row)">
                {{ canRowEdit(row) ? '详情' : '查看' }}
              </ElButton>
              <ElButton v-if="canRowPublish(row)" link type="primary" native-type="button" :disabled="busy" @click="toggleStatus(row)">
                {{ row.status === 'ENABLED' ? '停用' : '启用' }}
              </ElButton>
              <ElButton v-if="canRowPublish(row)" link type="danger" native-type="button" :disabled="busy" @click="remove(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>
    </template>
  </ManagementShell>
</template>
