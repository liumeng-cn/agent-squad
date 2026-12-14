<script setup lang="ts">
import {
  vLoading,
  ElAlert,
  ElButton,
  ElFormItem,
  ElInput,
  ElOption,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTag,
} from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../stores/management'
import {
  createTenant,
  disableTenant,
  enableTenant,
  fetchTenants,
  updateTenant,
} from '../api/tenantApi'
import type { TenantItem, TenantSaveInput } from '../api/tenantApi'
import { confirmManagement } from '../components/confirmManagement'
import ManagementDialog from '../components/ManagementDialog.vue'
import ManagementShell from '../components/ManagementShell.vue'
import TenantConfigDrawer from '../components/TenantConfigDrawer.vue'

/**
 * 企业管理页：企业列表查询、新增/编辑与启停；默认企业不可停用。
 * 能力配置入口直接挂载在行操作上，不依赖菜单表。
 */
const DEFAULT_TENANT_ID = '100001'

const access = useManagementStore()
const canQuery = computed(() => access.can('management:tenant:query'))
const canCreate = computed(() => access.can('management:tenant:create'))
const canUpdate = computed(() => access.can('management:tenant:update'))
const canStatus = computed(() => access.can('management:tenant:status'))

const tenants = ref<TenantItem[]>([])
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const keyword = ref('')
const statusFilter = ref<'' | 'ACTIVE' | 'DISABLED'>('')

const editorOpen = ref(false)
const editing = ref<TenantItem | null>(null)
const draft = reactive<TenantSaveInput>({ tenantCode: '', tenantName: '' })
let initialDraft = ''
const dirty = computed(() => JSON.stringify(draft) !== initialDraft)
const saving = ref(false)
const editorError = ref('')
const codeReadonly = computed(() => editing.value?.tenantId === DEFAULT_TENANT_ID)

const configOpen = ref(false)
const configTenant = ref<TenantItem | null>(null)

function openConfig(tenant: TenantItem) {
  configTenant.value = tenant
  configOpen.value = true
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    tenants.value = await fetchTenants({
      keyword: keyword.value.trim() || undefined,
      status: statusFilter.value || undefined,
    })
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

function search() {
  void load()
}

function openCreate() {
  editing.value = null
  draft.tenantCode = ''
  draft.tenantName = ''
  initialDraft = JSON.stringify(draft)
  editorError.value = ''
  editorOpen.value = true
}

function openEdit(tenant: TenantItem) {
  editing.value = tenant
  draft.tenantCode = tenant.tenantCode
  draft.tenantName = tenant.tenantName
  initialDraft = JSON.stringify(draft)
  editorError.value = ''
  editorOpen.value = true
}

async function save() {
  if (!draft.tenantName.trim() || !/^[a-z][a-z0-9-]{1,63}$/.test(draft.tenantCode)) {
    editorError.value = '请填写企业名称及合法编码（小写字母开头，可含数字与连字符）'
    return
  }
  saving.value = true
  editorError.value = ''
  try {
    if (editing.value) {
      await updateTenant(editing.value.tenantId, { ...draft })
      notice.value = `企业“${draft.tenantName}”已保存。`
    } else {
      await createTenant({ ...draft })
      notice.value = `企业“${draft.tenantName}”已创建。`
    }
    editorOpen.value = false
    await load()
  } catch (reason) {
    editorError.value = errorMessage(reason)
  } finally {
    saving.value = false
  }
}

async function toggleStatus(tenant: TenantItem) {
  const disabling = tenant.status === 'ACTIVE'
  const message = disabling
    ? `停用“${tenant.tenantName}”？停用后该企业不可再被分配给用户。`
    : `启用“${tenant.tenantName}”？`
  if (!(await confirmManagement(message, { danger: disabling, confirmText: disabling ? '停用' : '启用' }))) {
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    if (disabling) {
      await disableTenant(tenant.tenantId)
    } else {
      await enableTenant(tenant.tenantId)
    }
    notice.value = `企业“${tenant.tenantName}”已${disabling ? '停用' : '启用'}。`
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    busy.value = false
  }
}

function date(value: string) {
  return value
    ? new Date(value).toLocaleString('zh-CN', { hour12: false })
    : '—'
}

onMounted(() => {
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
        <p class="management-empty-desc">当前角色尚未授予企业查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="企业筛选">
          <ElInput
            v-model="keyword"
            clearable
            maxlength="100"
            class="studio-search"
            placeholder="搜索企业编码或名称"
            @keyup.enter="search"
            @clear="search"
          />
          <ElSelect v-model="statusFilter" style="width: 130px" @change="search">
            <ElOption label="全部状态" value="" />
            <ElOption label="启用" value="ACTIVE" />
            <ElOption label="停用" value="DISABLED" />
          </ElSelect>
          <ElButton native-type="button" :disabled="loading || busy" @click="search">查询</ElButton>
        </div>

        <div class="studio-toolbar-right">
          <ElButton
            v-if="canCreate"
            type="primary"
            native-type="button"
            class="management-primary"
            :disabled="busy || loading"
            @click="openCreate"
          >
            + 新增企业
          </ElButton>
        </div>
      </div>

      <ElAlert v-if="error" class="management-error" role="alert" type="error" :title="error" show-icon :closable="false" />
      <ElAlert v-if="notice" class="management-notice" role="status" type="success" :title="notice" show-icon :closable="false" />

      <section class="management-card management-table-card studio-table-card" :aria-busy="loading || busy">
        <div class="management-table-wrap">
          <ElTable
            v-loading="loading || busy"
            :data="tenants"
            :stripe="false"
            class="management-business-table"
            style="width: 100%"
            empty-text="暂无符合条件的企业"
          >
            <ElTableColumn type="index" label="序号" width="72" align="center" />
            <!-- @vue-generic {TenantItem} -->
            <ElTableColumn label="企业名称" min-width="180">
              <template #default="{ row }: { row: TenantItem }">
                <div class="management-cell-main">
                  <span class="management-cell-title">
                    {{ row.tenantName }}
                    <span v-if="row.tenantId === DEFAULT_TENANT_ID">默认</span>
                  </span>
                </div>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="tenantCode" label="企业编码" min-width="160" show-overflow-tooltip />
            <ElTableColumn prop="tenantId" label="企业ID" min-width="140" show-overflow-tooltip />
            <!-- @vue-generic {TenantItem} -->
            <ElTableColumn label="成员数" min-width="90">
              <template #default="{ row }: { row: TenantItem }">
                <div>{{ row.userCount }}</div>
              </template>
            </ElTableColumn>
            <!-- @vue-generic {TenantItem} -->
            <ElTableColumn label="状态" min-width="100">
              <template #default="{ row }: { row: TenantItem }">
                <ElTag class="management-tag" :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small">
                  {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
                </ElTag>
              </template>
            </ElTableColumn>
            <!-- @vue-generic {TenantItem} -->
            <ElTableColumn label="更新时间" min-width="175">
              <template #default="{ row }: { row: TenantItem }">
                <div class="management-cell-nowrap">{{ date(row.lastUpdateTime) }}</div>
              </template>
            </ElTableColumn>
            <!-- @vue-generic {TenantItem} -->
            <ElTableColumn label="操作" min-width="210" fixed="right">
              <template #default="{ row }: { row: TenantItem }">
                <div class="management-actions">
                  <ElButton
                    v-if="canUpdate"
                    link
                    type="primary"
                    native-type="button"
                    :disabled="busy"
                    @click="openConfig(row)"
                  >
                    能力配置
                  </ElButton>
                  <ElButton
                    v-if="canUpdate"
                    link
                    type="primary"
                    native-type="button"
                    :disabled="busy"
                    @click="openEdit(row)"
                  >
                    编辑
                  </ElButton>
                  <ElButton
                    v-if="canStatus"
                    link
                    type="primary"
                    native-type="button"
                    :disabled="busy || (row.status === 'ACTIVE' && row.tenantId === DEFAULT_TENANT_ID)"
                    :title="row.status === 'ACTIVE' && row.tenantId === DEFAULT_TENANT_ID ? '默认企业不可停用' : undefined"
                    @click="toggleStatus(row)"
                  >
                    {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
                  </ElButton>
                </div>
              </template>
            </ElTableColumn>
          </ElTable>
        </div>
      </section>
    </template>

    <ManagementDialog
      v-if="editorOpen"
      :title="editing ? '编辑企业' : '新增企业'"
      :busy="saving"
      :dirty="dirty"
      @close="editorOpen = false"
    >
      <div class="management-form-row">
        <ElFormItem label="企业名称">
          <ElInput v-model="draft.tenantName" maxlength="120" :disabled="saving" />
        </ElFormItem>
        <ElFormItem label="企业编码">
          <ElInput
            v-model="draft.tenantCode"
            maxlength="64"
            :readonly="codeReadonly"
            :disabled="saving"
            placeholder="小写字母开头，可含数字与连字符"
          />
        </ElFormItem>
      </div>
      <p v-if="codeReadonly" class="management-help">默认企业编码不可修改。</p>
      <ElAlert
        v-if="editorError"
        class="management-error"
        role="alert"
        type="error"
        :closable="false"
        show-icon
      >{{ editorError }}</ElAlert>
      <template #actions>
        <ElButton
          type="primary"
          native-type="button"
          class="management-primary"
          :disabled="saving"
          @click="save"
        >{{ saving ? '保存中…' : '保存' }}</ElButton>
      </template>
    </ManagementDialog>

    <TenantConfigDrawer
      v-model="configOpen"
      :tenant="configTenant"
      @saved="notice = `企业“${configTenant?.tenantName ?? ''}”能力配置已保存。`"
    />
  </ManagementShell>
</template>