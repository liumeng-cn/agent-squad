<script setup lang="ts">
import { ElButton, ElInput, ElOption, ElSelect, ElTableColumn, ElTag } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import { deleteSkill, disableSkill, enableSkill, listSkills } from '../api/skillApi'
import type { Skill } from '../model/skill'
import { readinessLabels, formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 技能包目录（纯表格列表）：安装、编辑、升级与文档预览统一进入独立详情页。
 */
const router = useRouter()
const access = useManagementStore()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()

const canQuery = computed(() => access.can('management:skill:query'))
const canEdit = computed(() => access.can('management:skill:edit'))
const canPublish = computed(() => access.can('management:skill:publish'))

const rows = ref<Skill[]>([])
const loading = ref(false)
const busy = ref(false)
const keyword = ref('')
const enabledFilter = ref('' as '' | 'true' | 'false')

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return rows.value.filter(item => {
    const matchEnabled = !enabledFilter.value || String(item.enabled) === enabledFilter.value
    const matchText = !q || [item.title, item.skillCode, item.packageName, item.description, item.tags, item.entryFile]
      .some(v => (v || '').toLowerCase().includes(q))
    return matchEnabled && matchText
  })
})

function statusLabel(item: Skill) {
  if (!item.enabled) return '已停用'
  return readinessLabels[item.latestReadiness]
}

function canRowEdit(item: Skill) {
  return canEdit.value && !isReadOnlyGlobal(item.tenantId)
}

function canRowPublish(item: Skill) {
  return canPublish.value && !isReadOnlyGlobal(item.tenantId)
}

async function load() {
  loading.value = true
  try {
    rows.value = await listSkills({ tenantId: selectedTenantId.value || undefined })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function toggleEnabled(item: Skill) {
  const disabling = item.enabled
  if (!(await confirmManagement(`${disabling ? '停用' : '启用'}“${item.title}”？`, { danger: disabling }))) return
  busy.value = true
  try {
    const action = disabling ? disableSkill : enableSkill
    await action(item.skillId, item.revision)
    managementTips.success(`“${item.title}”已${disabling ? '停用' : '启用'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function remove(item: Skill) {
  if (!(await confirmManagement(`删除“${item.title}”？技能包文件将不再可用。`, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteSkill(item.skillId, item.revision)
    managementTips.success(`“${item.title}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function openInstall() {
  void router.push('/management/skills/install')
}

function openDetail(item: Skill) {
  void router.push(`/management/skills/${item.skillId}`)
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
        <p class="management-empty-desc">当前角色尚未授予技能查询功能。</p>
      </div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills" role="group" aria-label="状态筛选">
          <button type="button" class="studio-pill" :class="{ 'is-active': enabledFilter === '' }" @click="enabledFilter = ''">全部 {{ rows.length }}</button>
          <button type="button" class="studio-pill" :class="{ 'is-active': enabledFilter === 'true' }" @click="enabledFilter = 'true'">启用</button>
          <button type="button" class="studio-pill" :class="{ 'is-active': enabledFilter === 'false' }" @click="enabledFilter = 'false'">停用</button>
        </div>
        <div class="studio-toolbar-right">
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部范围" style="width: 152px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索技能名称、编码或标签" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" @click="openInstall">+ 安装技能包</ElButton>
        </div>
      </div>

      <ConfigCatalogTable :rows="filtered" :loading="loading" empty-text="暂无符合条件的技能">
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="技能名称" min-width="190">
          <template #default="{ row }: { row: Skill }">
            <span class="catalog-code-link" @click.stop="openDetail(row)">{{ row.title }}</span>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="skillCode" label="编码" min-width="165" show-overflow-tooltip />
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="包名标识" min-width="160" show-overflow-tooltip>
          <template #default="{ row }: { row: Skill }">{{ row.packageName || row.skillCode }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="所属范围" min-width="120" show-overflow-tooltip>
          <template #default="{ row }: { row: Skill }">
            <ElTag v-if="isGlobalTenant(row.tenantId)" size="small" type="warning" effect="plain">全局共享</ElTag>
            <span v-else>{{ tenantNameOf(row.tenantId) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="包规模" min-width="125">
          <template #default="{ row }: { row: Skill }">{{ row.fileCount }} 文件 · {{ Math.round(row.packageSize / 1024) }} KB</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="状态" min-width="105">
          <template #default="{ row }: { row: Skill }">{{ statusLabel(row) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="更新时间" min-width="165">
          <template #default="{ row }: { row: Skill }"><span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span></template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="操作" min-width="180" fixed="right">
          <template #default="{ row }: { row: Skill }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="openDetail(row)">
                {{ canRowEdit(row) ? '详情' : '查看' }}
              </ElButton>
              <ElButton v-if="canRowPublish(row)" link type="primary" native-type="button" :disabled="busy" @click="toggleEnabled(row)">
                {{ row.enabled ? '停用' : '启用' }}
              </ElButton>
              <ElButton v-if="canRowPublish(row)" link type="danger" native-type="button" :disabled="busy" @click="remove(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>
    </template>
  </ManagementShell>
</template>
