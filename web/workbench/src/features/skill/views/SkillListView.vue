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
  ElOption,
  ElSelect,
  ElTableColumn,
} from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  deleteSkill, disableSkill, enableSkill, getSkillDocument, installSkill,
  listSkills, listSkillVersions, saveSkill,
} from '../api/skillApi'
import type { Skill, SkillSave, SkillVersion } from '../model/skill'
import { readinessLabels, formatTime, versionLabel } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import { useCatalogViewMode } from '../../../layouts/management/composables/useCatalogViewMode'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ViewModeSwitch from '../../../layouts/management/components/ViewModeSwitch.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/** 技能包目录：安装 zip 包、维护展示信息、版本历史与文档预览。 */
const access = useManagementStore()
const { viewMode } = useCatalogViewMode()
const { selectedTenantId, canFilterTenant, tenantOptions, tenantNameOf, loadTenants } = useTenantFilter()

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
    const matchText = !q || [item.title, item.skillCode, item.description, item.tags, item.entryFile]
      .some(v => (v || '').toLowerCase().includes(q))
    return matchEnabled && matchText
  })
})

function dotClass(item: Skill) {
  if (!item.enabled) return 'is-disabled'
  return item.latestReadiness === 'READY' ? 'is-ready' : 'is-incomplete'
}

function dotTitle(item: Skill) {
  if (!item.enabled) return '已停用'
  return readinessLabels[item.latestReadiness]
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

// 安装技能包
const fileInput = ref<HTMLInputElement | null>(null)
const installing = ref(false)
const installTags = ref('')
const installTenantId = ref('')
const installDialog = ref(false)

function openInstallDialog() {
  installTenantId.value = selectedTenantId.value || ''
  installDialog.value = true
}

function pickFile() { fileInput.value?.click() }
function onFileChosen(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  void doInstall(file)
  input.value = ''
}
async function doInstall(file: File) {
  if (!file.name.toLowerCase().endsWith('.zip')) {
    managementTips.error('技能包仅支持 zip 格式')
    return
  }
  installing.value = true
  try {
    await installSkill(file, installTags.value.trim() || undefined, installTenantId.value || undefined)
    managementTips.success(`技能包“${file.name}”已安装。`)
    installDialog.value = false
    installTags.value = ''
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    installing.value = false
  }
}

// 编辑弹窗
const editing = ref<Skill | null>(null)
const dialogOpen = ref(false)
const saving = ref(false)
const form = ref<SkillSave>({ title: '', description: '', tags: '', enabled: true })
const dirty = computed(() => Boolean(form.value.title))

function openEdit(item: Skill) {
  editing.value = item
  form.value = {
    revision: item.revision, title: item.title, description: item.description, tags: item.tags, enabled: item.enabled,
  }
  dialogOpen.value = true
}
async function save() {
  if (!editing.value || !form.value.title.trim()) { managementTips.error('请填写技能标题'); return }
  saving.value = true
  try {
    await saveSkill(editing.value.skillId, form.value)
    managementTips.success(`“${form.value.title}”已保存。`)
    dialogOpen.value = false
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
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
  if (!(await confirmManagement(`删除“${item.title}”？技能包文件与版本历史将不再可用。`, { danger: true, confirmText: '删除' }))) return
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

// 版本历史与文档预览
const versionsOpen = ref(false)
const versions = ref<SkillVersion[]>([])
const versionsTitle = ref('')
const documentOpen = ref(false)
const documentTitle = ref('')
const documentText = ref('')

async function openVersions(item: Skill) {
  versionsTitle.value = item.title
  try {
    versions.value = await listSkillVersions(item.skillId)
    versionsOpen.value = true
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  }
}
async function openDocument(item: Skill) {
  documentTitle.value = `${item.title} · ${item.entryFile || 'SKILL.md'}`
  try {
    documentText.value = await getSkillDocument(item.skillCode, undefined, item.tenantId)
    documentOpen.value = true
  } catch (reason) {
    managementTips.error(errorMessage(reason))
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
          <ElSelect v-if="canFilterTenant" v-model="selectedTenantId" clearable placeholder="全部企业" style="width: 168px" @change="load">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
          <ElInput v-model="keyword" clearable class="studio-search" placeholder="搜索技能名称、标识或标签" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" @click="openInstallDialog">+ 安装技能包</ElButton>
          <ViewModeSwitch v-model="viewMode" />
        </div>
      </div>

      <ConfigCatalogTable v-if="viewMode === 'list'" :rows="filtered" :loading="loading" empty-text="暂无符合条件的技能">
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="技能名称" min-width="190">
          <template #default="{ row }: { row: Skill }">
            <div class="management-cell-main">
              <span class="catalog-code-link" title="预览技能文档" @click.stop="openDocument(row)">{{ row.title }}</span>
            </div>
          </template>
        </ElTableColumn>
        <ElTableColumn prop="skillCode" label="标识" min-width="180" show-overflow-tooltip />
        <!-- @vue-generic {Skill} -->
        <ElTableColumn v-if="canFilterTenant" label="所属公司" min-width="150" show-overflow-tooltip>
          <template #default="{ row }: { row: Skill }">{{ tenantNameOf(row.tenantId) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="版本" min-width="110">
          <template #default="{ row }: { row: Skill }">
            <span class="catalog-code-link" @click.stop="openVersions(row)">{{ versionLabel(row.latestVersionNo) }}</span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="包" min-width="120">
          <template #default="{ row }: { row: Skill }">{{ row.fileCount }} 文件 · {{ Math.round(row.packageSize / 1024) }} KB</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="状态" min-width="110">
          <template #default="{ row }: { row: Skill }">{{ dotTitle(row) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="更新时间" min-width="175">
          <template #default="{ row }: { row: Skill }"><span class="management-cell-nowrap">{{ formatTime(row.lastUpdateTime) }}</span></template>
        </ElTableColumn>
        <!-- @vue-generic {Skill} -->
        <ElTableColumn label="操作" min-width="260" fixed="right">
          <template #default="{ row }: { row: Skill }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="openDocument(row)">文档</ElButton>
              <ElButton link type="primary" native-type="button" @click="openVersions(row)">版本</ElButton>
              <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(row)">编辑</ElButton>
              <ElButton v-if="canPublish" link type="primary" native-type="button" :disabled="busy" @click="toggleEnabled(row)">
                {{ row.enabled ? '停用' : '启用' }}
              </ElButton>
              <ElButton v-if="canPublish" link type="danger" native-type="button" :disabled="busy" @click="remove(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>

      <div v-else v-loading="loading">
        <div v-if="!filtered.length" class="management-card"><ElEmpty description="暂无符合条件的技能" :image-size="68" /></div>
        <div v-else class="studio-gallery">
          <article v-for="item in filtered" :key="item.skillId" class="studio-card">
            <div>
              <div class="studio-card-top">
                <div class="studio-card-identity">
                  <span class="studio-avatar is-builtin">SK</span>
                  <div class="studio-card-titles">
                    <div class="studio-card-name" :title="item.title">{{ item.title }}</div>
                    <div class="studio-card-meta">
                      <span>{{ versionLabel(item.latestVersionNo) }}</span><span>·</span><span>{{ dotTitle(item) }}</span>
                      <template v-if="canFilterTenant"><span>·</span><span>{{ tenantNameOf(item.tenantId) }}</span></template>
                    </div>
                  </div>
                </div>
                <span class="studio-dot" :class="dotClass(item)" :title="dotTitle(item)" />
              </div>
              <p class="studio-card-desc" style="margin-top: 12px">{{ item.description || '尚未填写技能说明' }}</p>
              <div class="studio-card-code" style="margin-top: 6px">{{ item.skillCode }}</div>
              <div class="studio-card-code" style="margin-top: 4px">{{ item.entryFile || '未声明入口文件' }} · {{ item.fileCount }} 文件</div>
            </div>
            <footer class="studio-card-foot" @click.stop>
              <span class="studio-card-stats"><span>{{ dotTitle(item) }}</span><span>·</span><span>{{ Math.round(item.packageSize / 1024) }} KB</span></span>
              <div class="studio-card-actions">
                <ElButton link type="primary" native-type="button" @click="openDocument(item)">文档</ElButton>
                <ElButton link type="primary" native-type="button" @click="openVersions(item)">版本</ElButton>
                <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(item)">编辑</ElButton>
                <ElDropdown v-if="canPublish" trigger="click">
                  <button type="button" class="studio-more-btn" :disabled="busy" aria-label="更多操作">···</button>
                  <template #dropdown>
                    <ElDropdownMenu>
                      <ElDropdownItem @click="toggleEnabled(item)">
                        {{ item.enabled ? '停用技能' : '启用技能' }}
                      </ElDropdownItem>
                      <ElDropdownItem divided :disabled="busy" @click="remove(item)">
                        <span style="color: var(--ds-danger)">删除技能</span>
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

    <input ref="fileInput" type="file" accept=".zip" class="management-sr-only" @change="onFileChosen" />

    <ManagementDialog v-if="installDialog" title="安装技能包" :busy="installing" :dirty="false" @close="installDialog = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem v-if="canFilterTenant" label="所属公司">
          <ElSelect v-model="installTenantId" clearable placeholder="默认归属当前公司" style="width: 100%">
            <ElOption v-for="option in tenantOptions" :key="option.tenantId" :label="option.tenantName" :value="option.tenantId" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="标签"><ElInput v-model="installTags" placeholder="逗号分隔，可选" /></ElFormItem>
        <p class="management-field-hint">选择 zip 格式的技能包，服务端解析入口文件与包内文件清单后写入统一文件存储并生成新版本。</p>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="installing" class="management-primary" @click="pickFile">选择 zip 并安装</ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="dialogOpen" title="编辑技能" :busy="saving" :dirty="dirty" @close="dialogOpen = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="标题" required><ElInput v-model="form.title" maxlength="255" /></ElFormItem>
        <ElFormItem label="描述"><ElInput v-model="form.description" type="textarea" :rows="3" maxlength="1000" /></ElFormItem>
        <ElFormItem label="标签"><ElInput v-model="form.tags" placeholder="逗号分隔" /></ElFormItem>
        <p class="management-field-hint">技能标识与包内容由安装流程决定，此处仅维护展示信息与启停状态。</p>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="saving" class="management-primary" @click="save">保存</ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="versionsOpen" :title="`版本历史 · ${versionsTitle}`" :busy="false" :dirty="false" @close="versionsOpen = false">
      <ConfigCatalogTable :rows="versions" :loading="false" empty-text="暂无版本">
        <!-- @vue-generic {SkillVersion} -->
        <ElTableColumn label="版本" min-width="90">
          <template #default="{ row }: { row: SkillVersion }">{{ versionLabel(row.versionNo) }}</template>
        </ElTableColumn>
        <ElTableColumn prop="title" label="标题" min-width="160" show-overflow-tooltip />
        <ElTableColumn prop="entryFile" label="入口文件" min-width="150" show-overflow-tooltip />
        <!-- @vue-generic {SkillVersion} -->
        <ElTableColumn label="就绪" min-width="90">
          <template #default="{ row }: { row: SkillVersion }">{{ readinessLabels[row.readiness] }}</template>
        </ElTableColumn>
        <!-- @vue-generic {SkillVersion} -->
        <ElTableColumn label="创建时间" min-width="170">
          <template #default="{ row }: { row: SkillVersion }">{{ formatTime(row.createTime) }}</template>
        </ElTableColumn>
      </ConfigCatalogTable>
    </ManagementDialog>

    <ManagementDialog v-if="documentOpen" :title="documentTitle" :busy="false" :dirty="false" wide @close="documentOpen = false">
      <pre class="management-pre">{{ documentText || '暂无技能文档' }}</pre>
    </ManagementDialog>
  </ManagementShell>
</template>
