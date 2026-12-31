<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { ElButton, ElInput, ElOption, ElSelect, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import { deleteTool, disableTool, enableTool, listTools } from '../api/agentConfigApi'
import type { Tool, ToolType } from '../model/agentConfig'
import { formatTime, readinessLabels, toolTypeLabels } from '../model/agentConfigLabels'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 工具目录（纯表格列表）：系统内部工具由平台托管不在此展示。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const visibleToolTypes: ToolType[] = ['HTTP', 'MCP']

const canQuery = computed(() => access.can('management:tool:query'))
const canEdit = computed(() => access.can('management:tool:edit'))
const canPublish = computed(() => access.can('management:tool:publish'))

const tools = ref<Tool[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const typeFilter = ref<'' | ToolType>('')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return tools.value.filter(item => {
    const matchType = !typeFilter.value || item.toolType === typeFilter.value
    const matchText =
      !q ||
      [item.toolName, item.displayAlias, item.toolCode, item.exposedName, item.description].some(v =>
        (v || '').toLowerCase().includes(q),
      )
    return matchType && matchText
  })
})

function statusLabel(tool: Tool) {
  if (tool.status !== 'ENABLED') return '已停用'
  return readinessLabels[tool.latestReadiness]
}

function canRowEdit(tool: Tool) {
  return canEdit.value && !isReadOnlyGlobal(tool.tenantId)
}

function canRowPublish(tool: Tool) {
  return canPublish.value && !isReadOnlyGlobal(tool.tenantId)
}

async function load() {
  loading.value = true
  try {
    tools.value = (await listTools({ tenantId: selectedTenantId.value || undefined }))
      .filter(item => item.toolType !== 'BUILTIN')
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function toggleStatus(tool: Tool) {
  const disabling = tool.status === 'ENABLED'
  const message = disabling
    ? `停用“${tool.toolName}”？停用后不可再被 Agent 关联；被启用 Agent 或生效发布引用时无法停用。`
    : `启用“${tool.toolName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) return
  busy.value = true
  try {
    if (disabling) {
      await disableTool(tool.toolId, tool.revision)
    } else {
      await enableTool(tool.toolId, tool.revision)
    }
    managementTips.success(`“${tool.toolName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function removeTool(tool: Tool) {
  const message = `删除“${tool.toolName}”？删除后将从列表隐藏，已定格的历史快照不受影响；仍被引用时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteTool(tool.toolId, tool.revision)
    managementTips.success(`“${tool.toolName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function deleteBlockReason(tool: Tool) {
  return tool.usageCount > 0 ? '已被 Agent 关联，不能删除' : ''
}

function openDetail(tool: Tool) {
  void router.push({
    path: `/management/tools/${tool.toolId}`,
    query: canRowEdit(tool) ? { mode: 'edit' } : undefined,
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
        <p class="management-empty-desc">当前角色尚未授予工具查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="工具类型筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': typeFilter === '' }" @click="typeFilter = ''">
            全部 {{ tools.length }}
          </button>
          <button
            v-for="item in visibleToolTypes"
            :key="item"
            type="button"
            class="studio-pill"
            :class="{ 'is-active': typeFilter === item }"
            @click="typeFilter = item"
          >
            {{ toolTypeLabels[item] }}
          </button>
        </div>

        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索工具名称、别称或编码" />
          <ElButton
            v-if="canEdit"
            type="primary"
            native-type="button"
            class="management-primary"
            @click="router.push('/management/tools/new')"
          >
            + 新增工具
          </ElButton>
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的工具">
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="工具名称" min-width="180">
          <template #default="{ row }: { row: Tool }">
            <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.toolName }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="toolCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: Tool }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="类型" min-width="95">
          <template #default="{ row }: { row: Tool }">{{ toolTypeLabels[row.toolType] }}</template>
        </ElTableColumn>
        <ElTableColumn prop="exposedName" label="模型工具名" min-width="160" show-overflow-tooltip />
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="状态" min-width="105">
          <template #default="{ row }: { row: Tool }">{{ statusLabel(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="75" />
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: Tool }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Tool} -->
        <ElTableColumn label="操作" min-width="180" fixed="right">
          <template #default="{ row }: { row: Tool }">
            <div class="management-actions catalog-actions" @click.stop>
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
                @click="removeTool(row)"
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
