<script setup lang="ts">
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { ElButton, ElInput, ElOption, ElSelect, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  deleteMcpServer,
  disableMcpServer,
  enableMcpServer,
  listMcpServers,
} from '../api/agentConfigApi'
import type { ConfigStatus, McpServer } from '../model/agentConfig'
import { formatTime, mcpTransportLabels, readinessLabels } from '../model/agentConfigLabels'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * MCP 服务目录（纯表格列表）。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:mcp:query'))
const canEdit = computed(() => access.can('management:mcp:edit'))
const canPublish = computed(() => access.can('management:mcp:publish'))

const servers = ref<McpServer[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const statusFilter = ref<'' | ConfigStatus>('')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return servers.value.filter(item => {
    const matchStatus = !statusFilter.value || item.status === statusFilter.value
    const matchText =
      !q ||
      [item.serverName, item.serverCode, item.description, item.endpoint].some(v =>
        (v || '').toLowerCase().includes(q),
      )
    return matchStatus && matchText
  })
})

function statusLabel(server: McpServer) {
  if (server.status !== 'ENABLED') return '已停用'
  return readinessLabels[server.latestReadiness]
}

function canRowEdit(server: McpServer) {
  return canEdit.value && !isReadOnlyGlobal(server.tenantId)
}

function canRowPublish(server: McpServer) {
  return canPublish.value && !isReadOnlyGlobal(server.tenantId)
}

async function load() {
  loading.value = true
  try {
    servers.value = await listMcpServers({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function toggleStatus(server: McpServer) {
  const disabling = server.status === 'ENABLED'
  const message = disabling
    ? `停用“${server.serverName}”？停用后不可再被工具关联；被启用工具或生效发布引用时无法停用。`
    : `启用“${server.serverName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) return
  busy.value = true
  try {
    if (disabling) {
      await disableMcpServer(server.mcpServerId, server.revision)
    } else {
      await enableMcpServer(server.mcpServerId, server.revision)
    }
    managementTips.success(`“${server.serverName}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function removeServer(server: McpServer) {
  const message = `删除“${server.serverName}”？删除后将从列表隐藏，已定格的历史快照不受影响；仍被引用时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteMcpServer(server.mcpServerId, server.revision)
    managementTips.success(`“${server.serverName}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function deleteBlockReason(server: McpServer) {
  return server.usageCount > 0 ? '已被工具或发布快照关联，不能删除' : ''
}

function openDetail(server: McpServer) {
  void router.push({
    path: `/management/mcp-servers/${server.mcpServerId}`,
    query: canRowEdit(server) ? { mode: 'edit' } : undefined,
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
        <p class="management-empty-desc">当前角色尚未授予 MCP 服务查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === '' }" @click="statusFilter = ''">
            全部 {{ servers.length }}
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'">
            启用
          </button>
          <button type="button" class="studio-pill" :class="{ 'is-active': statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'">
            停用
          </button>
        </div>

        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索 MCP 名称、编码或地址" />
          <ElButton
            v-if="canEdit"
            type="primary"
            native-type="button"
            class="management-primary"
            @click="router.push('/management/mcp-servers/new')"
          >
            + 新增 MCP
          </ElButton>
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的 MCP 服务">
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="服务名称" min-width="190">
          <template #default="{ row }: { row: McpServer }">
            <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.serverName }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="serverCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: McpServer }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="传输类型" min-width="115">
          <template #default="{ row }: { row: McpServer }">
            {{ row.transportType ? mcpTransportLabels[row.transportType] : '未配置传输' }}
          </template>
        </ElTableColumn>
        <ElTableColumn prop="endpoint" label="连接地址" min-width="230" show-overflow-tooltip />
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="状态" min-width="105">
          <template #default="{ row }: { row: McpServer }">{{ statusLabel(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="75" />
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: McpServer }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="操作" min-width="180" fixed="right">
          <template #default="{ row }: { row: McpServer }">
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
                @click="removeServer(row)"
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
