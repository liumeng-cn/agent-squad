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
} from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  deleteMcpServer,
  disableMcpServer,
  enableMcpServer,
  listMcpServers,
} from '../api/agentConfigApi'
import type { ConfigStatus, McpServer } from '../model/agentConfig'
import {
  formatTime,
  mcpTransportLabels,
  readinessLabels,
  versionLabel,
} from '../model/agentConfigLabels'
import { confirmManagement } from '../components/confirmManagement'
import { useTenantFilter } from '../composables/useTenantFilter'
import { useCatalogViewMode } from '../composables/useCatalogViewMode'
import ConfigCatalogTable from '../components/agent-config/ConfigCatalogTable.vue'
import ConfigVersionHistoryDialog from '../components/agent-config/ConfigVersionHistoryDialog.vue'
import ViewModeSwitch from '../components/agent-config/ViewModeSwitch.vue'
import ManagementShell from '../components/ManagementShell.vue'

/**
 * MCP 服务目录：胶囊筛选，支持列表与卡片双模式并记忆选择。
 */
const router = useRouter()
const route = useRoute()
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:mcp:query'))
const canEdit = computed(() => access.can('management:mcp:edit'))
const canPublish = computed(() => access.can('management:mcp:publish'))

const servers = ref<McpServer[]>([])
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const notice = ref('')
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

function dotClass(server: McpServer) {
  if (server.status !== 'ENABLED') return 'is-disabled'
  return server.latestReadiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(server: McpServer) {
  if (server.status !== 'ENABLED') return '已停用'
  return readinessLabels[server.latestReadiness]
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    servers.value = await listMcpServers({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function toggleStatus(server: McpServer) {
  const disabling = server.status === 'ENABLED'
  const message = disabling
    ? `停用“${server.serverName}”？停用后不可再被工具关联；被启用工具或生效发布引用时无法停用。`
    : `启用“${server.serverName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    if (disabling) {
      await disableMcpServer(server.mcpServerId, server.revision)
    } else {
      await enableMcpServer(server.mcpServerId, server.revision)
    }
    notice.value = `“${server.serverName}”已${disabling ? '停用' : '启用'}。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

async function removeServer(server: McpServer) {
  const message = `删除“${server.serverName}”？删除后将从列表隐藏，已定格的历史快照不受影响；仍被引用时无法删除。`
  if (!(await confirmManagement(message, { danger: true, confirmText: '删除' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    await deleteMcpServer(server.mcpServerId, server.revision)
    notice.value = `“${server.serverName}”已删除。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

const versionHistory = ref<{ id: string; name: string } | null>(null)

function openVersionHistory(server: McpServer) {
  versionHistory.value = { id: server.mcpServerId, name: server.serverName }
}

/** 已发布或已被关联的资源不允许删除，避免点击后才被后端拒绝。 */
function deleteBlockReason(server: McpServer) {
  if (server.usageCount > 0) return '已被工具或发布快照关联，不能删除'
  return ''
}

function openEdit(server: McpServer) {
  void router.push({ path: `/management/mcp-servers/${server.mcpServerId}`, query: { mode: 'edit' } })
}

function open(server: McpServer) {
  void router.push(`/management/mcp-servers/${server.mcpServerId}`)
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
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <ElAlert v-if="notice" class="management-notice" role="status" type="success" :title="notice" show-icon :closable="false" />

      <ConfigCatalogTable
        v-if="viewMode === 'list'"
        :rows="filtered"
        :loading="loading"
        empty-text="暂无符合条件的 MCP 服务"
      >
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="服务名称" min-width="180">
          <template #default="{ row }: { row: McpServer }">
            <div class="management-cell-main">
              <span class="management-cell-title">{{ row.serverName }}</span>
            </div>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="服务编码" min-width="180" show-overflow-tooltip>
          <template #default="{ row }: { row: McpServer }">
            <span class="catalog-code-link" title="查看只读配置详情" @click.stop="open(row)">{{ row.serverCode }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="传输类型" min-width="110">
          <template #default="{ row }: { row: McpServer }">
            {{ row.transportType ? mcpTransportLabels[row.transportType] : '未配置传输' }}
          </template>
        </ElTableColumn>
        <ElTableColumn prop="endpoint" label="连接地址" min-width="220" show-overflow-tooltip />
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="配置版本" min-width="110">
          <template #default="{ row }: { row: McpServer }">
            <span
              class="catalog-version-link"
              :title="`查看「${row.serverName}」的历史版本列表`"
              @click.stop="openVersionHistory(row)"
            >{{ versionLabel(row.latestVersionNo) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="状态" min-width="110">
          <template #default="{ row }: { row: McpServer }">{{ dotTitle(row) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="usageCount" label="引用" min-width="90" />
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: McpServer }">
            <span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {McpServer} -->
        <ElTableColumn label="操作" min-width="180" fixed="right">
          <template #default="{ row }: { row: McpServer }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(row) : open(row)">
                {{ canEdit ? '配置' : '查看' }}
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
                @click="removeServer(row)"
              >
                删除
              </ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>

      <div v-else v-loading="loading">
        <div v-if="!filtered.length" class="management-card">
          <ElEmpty description="暂无符合条件的 MCP 服务" :image-size="68" />
        </div>

        <div v-else class="studio-gallery">
          <article v-for="server in filtered" :key="server.mcpServerId" class="studio-card" @click="open(server)">
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar is-mcp">MCP</span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="server.serverName">{{ server.serverName }}</div>
                    <div class="studio-card-meta">
                      <span>{{ server.transportType ? mcpTransportLabels[server.transportType] : '未配置传输' }}</span>
                      <span>·</span>
                      <span class="catalog-version-link" title="查看历史版本列表" @click.stop="openVersionHistory(server)">{{ versionLabel(server.latestVersionNo) }}</span>
                      <template v-if="canFilterTenant">
                        <span>·</span>
                        <span>{{ tenantNameOf(server.tenantId) }}</span>
                      </template>
                    </div>
                  </div>
                </div>
                <span class="studio-dot" :class="dotClass(server)" :title="dotTitle(server)" />
              </div>

              <p class="studio-card-desc" style="margin-top: 12px">
                {{ server.description || server.endpoint || '尚未填写服务说明或连接地址' }}
              </p>
              <div class="studio-card-code" style="margin-top: 6px">{{ server.serverCode }}</div>
            </div>

            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats">
                <span>{{ dotTitle(server) }}</span>
                <span>·</span>
                <span>引用 {{ server.usageCount }}</span>
              </span>
              <div class="studio-card-actions">
                <ElButton link type="primary" native-type="button" @click="canEdit ? openEdit(server) : open(server)">
                  {{ canEdit ? '配置' : '查看' }}
                </ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleStatus(server)">
                        {{ server.status === 'ENABLED' ? '停用服务' : '启用服务' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="Boolean(deleteBlockReason(server))" @click="removeServer(server)">
                        <span :title="deleteBlockReason(server)" style="color: #dc2626">删除服务</span>
                      </ElDropdownItem>
                    </ElDropdownMenu>
                  </template>
                </ElDropdown>
              </div>
            </footer>
          </article>
        </div>
      </div>

      <ConfigVersionHistoryDialog
        v-if="versionHistory"
        kind="MCP"
        :entity-id="versionHistory.id"
        :entity-name="versionHistory.name"
        @close="versionHistory = null"
      />
    </template>
  </ManagementShell>
</template>
