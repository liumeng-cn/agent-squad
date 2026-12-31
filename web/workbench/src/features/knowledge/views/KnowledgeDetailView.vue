<script setup lang="ts">
import {
  ElButton, ElEmpty, ElForm, ElFormItem, ElInput, ElInputNumber, ElOption, ElSelect, ElSwitch, ElTableColumn, ElTag,
} from 'element-plus'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  createKnowledge, createKnowledgeDoc, deleteKnowledgeDoc, disableKnowledgeDoc, enableKnowledgeDoc,
  importKnowledgeFile, importKnowledgeUrl, resolveKnowledgeSource,
  createKnowledgeSourceTask, listKnowledgeSourceTasks, getKnowledgeSourceTaskDetail,
  retryKnowledgeSourceTask, syncKnowledgeSource,
  getKnowledge, listKnowledgeDocs,
  saveKnowledge, saveKnowledgeDocMeta,
} from '../api/knowledgeApi'
import { listAgentModelOptions } from '../../agent-studio/api/agentConfigApi'
import type { ModelOption } from '../../agent-studio/model/agentConfig'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeSourceResolve, KnowledgeSourceTask,
  KnowledgeSourceItem, KnowledgeSourceTaskDetail, KnowledgeSourceScopeType, KnowledgeSourceAuthMode,
  KnowledgeSave,
} from '../model/knowledge'
import {
  docTypeLabels, indexStatusLabels,
  sourceScopeLabels, sourceTaskTypeLabels, sourceTaskStatusLabels, sourceTaskStageLabels, sourceItemStatusLabels,
} from '../model/knowledge'
import { configStatusLabels, readinessLabels, formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { isGlobalTenant, isGlobalTenant as checkGlobal, useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/** 知识库详情：支持新建态、基础配置、文档目录树、来源同步任务与召回测试。 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()
const { canFilterTenant, tenantNameOf, isReadOnlyGlobal, loadTenants } = useTenantFilter()
const isCreate = computed(() => route.name === 'management-knowledge-new' || route.params.id === 'new')
const knowledgeId = computed(() => (isCreate.value ? '' : String(route.params.id ?? '')))
const canQuery = computed(() => access.can('management:knowledge:query'))
const hasEditPerm = computed(() => access.can('management:knowledge:edit'))
const hasPublishPerm = computed(() => access.can('management:knowledge:publish'))

const knowledge = ref<Knowledge | null>(null)
const embeddingModels = ref<ModelOption[]>([])
const kbSaving = ref(false)
const kbForm = ref<KnowledgeSave>({
  knowledgeName: '', description: '', coverUrl: '', tags: '',
  embeddingModelId: '', maxResults: 5, minScore: 0,
})
const canEdit = computed(() => hasEditPerm.value && (isCreate.value || !isReadOnlyGlobal(knowledge.value?.tenantId)))
const canPublish = computed(() => hasPublishPerm.value && !isReadOnlyGlobal(knowledge.value?.tenantId))
const docs = ref<KnowledgeDoc[]>([])
const loading = ref(false)
const busy = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const resolvedSource = ref<KnowledgeSourceResolve | null>(null)
const activeTab = ref<'docs' | 'tasks' | 'config'>('docs')
const sourceTasks = ref<KnowledgeSourceTask[]>([])
const sourceTaskStatusFilter = ref('')
const sourceTaskKeyword = ref('')
const sourceTasksLoading = ref(false)
const sourceDialogOpen = ref(false)
const sourceResolving = ref(false)
const sourceSubmitting = ref(false)
const sourceUrlInput = ref('')
const sourceScopeInput = ref<KnowledgeSourceScopeType>('SINGLE')
const sourceMaxDepthInput = ref('2')
const sourceAuthInput = ref<KnowledgeSourceAuthMode>('BOT')
const sourceUserTokenInput = ref('')
const sourceAiEnrichInput = ref(false)
const sourceDetailOpen = ref(false)
const sourceDetailLoading = ref(false)
const sourceTaskDetail = ref<KnowledgeSourceTaskDetail | null>(null)

const docTree = computed<KnowledgeDoc[]>(() => {
  const nodeMap = new Map<string, KnowledgeDoc>()
  for (const item of docs.value) {
    nodeMap.set(item.docId, { ...item, children: [] })
  }
  const roots: KnowledgeDoc[] = []
  for (const node of nodeMap.values()) {
    if (node.parentId && nodeMap.has(node.parentId)) {
      nodeMap.get(node.parentId)!.children!.push(node)
    } else {
      roots.push(node)
    }
  }
  return roots
})

const filteredSourceTasks = computed(() => {
  const kw = sourceTaskKeyword.value.trim().toLowerCase()
  return sourceTasks.value.filter(item => {
    if (sourceTaskStatusFilter.value && item.status !== sourceTaskStatusFilter.value) {
      return false
    }
    if (kw && !(item.sourceName || '').toLowerCase().includes(kw) && !item.taskId.includes(kw)) {
      return false
    }
    return true
  })
})

function sourceTaskTagType(status: string): 'success' | 'warning' | 'danger' | 'primary' | 'info' {
  if (status === 'SUCCESS') return 'success'
  if (status === 'PARTIAL_SUCCESS') return 'warning'
  if (status === 'FAILED') return 'danger'
  if (status === 'RUNNING') return 'primary'
  return 'info'
}

function sourceItemTagType(status: string): 'success' | 'warning' | 'danger' | 'info' {
  if (status === 'INDEXED') return 'success'
  if (status === 'SKIPPED') return 'info'
  if (status === 'FAILED' || status === 'ACCESS_LOST') return 'danger'
  return 'warning'
}

function syncKbForm(item: Knowledge) {
  kbForm.value = {
    revision: item.revision,
    tenantId: item.tenantId,
    knowledgeName: item.knowledgeName,
    description: item.description,
    coverUrl: item.coverUrl,
    tags: item.tags,
    embeddingModelId: item.embeddingModelId,
    maxResults: item.maxResults,
    minScore: Number(item.minScore ?? 0),
  }
}

async function saveKbConfig() {
  if (!kbForm.value.knowledgeName.trim()) {
    managementTips.error('请填写知识库名称')
    return
  }
  kbSaving.value = true
  try {
    if (isCreate.value) {
      const created = await createKnowledge({ ...kbForm.value, knowledgeName: kbForm.value.knowledgeName.trim() })
      managementTips.success(`知识库「${created.knowledgeName}」已创建。`)
      await router.replace(`/management/knowledges/${created.knowledgeId}`)
      knowledge.value = created
      syncKbForm(created)
      await load()
    } else if (knowledge.value) {
      const updated = await saveKnowledge(knowledge.value.knowledgeId, {
        ...kbForm.value,
        revision: knowledge.value.revision,
        knowledgeName: kbForm.value.knowledgeName.trim(),
      })
      knowledge.value = updated
      syncKbForm(updated)
      managementTips.success('基础配置已保存。')
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    kbSaving.value = false
  }
}

async function load() {
  await loadTenants()
  if (isCreate.value) {
    const ownerTenant = canFilterTenant.value ? '0' : undefined
    embeddingModels.value = await listAgentModelOptions(ownerTenant, 'EMBEDDING').catch(() => [])
    return
  }
  if (!knowledgeId.value || !canQuery.value) return
  loading.value = true
  try {
    const data = await getKnowledge(knowledgeId.value)
    knowledge.value = data
    syncKbForm(data)
    embeddingModels.value = await listAgentModelOptions(data.tenantId, 'EMBEDDING').catch(() => [])
    docs.value = await listKnowledgeDocs(knowledgeId.value)
    sourceTasks.value = await listKnowledgeSourceTasks(knowledgeId.value)
    if (sourceTasks.value.some(item => item.status === 'PENDING' || item.status === 'RUNNING')) {
      startSourcePolling()
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function refreshDocs() {
  if (!knowledgeId.value || !canQuery.value) return
  loading.value = true
  try {
    knowledge.value = await getKnowledge(knowledgeId.value)
    docs.value = await listKnowledgeDocs(knowledgeId.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function switchTab(tab: 'docs' | 'tasks' | 'config') {
  activeTab.value = tab
  if (tab === 'docs') {
    await refreshDocs()
  } else if (tab === 'tasks') {
    await refreshSourceTasks()
  }
}

function openDocDetail(docId: string) {
  void router.push(`/management/knowledges/${knowledgeId.value}/docs/${docId}`)
}

function openCreateDocPage() {
  void router.push(`/management/knowledges/${knowledgeId.value}/docs/new`)
}

function openEditDoc(item: KnowledgeDoc) {
  if (item.docType === 'FOLDER') {
    openEditFolder(item)
    return
  }
  void router.push({
    path: `/management/knowledges/${knowledgeId.value}/docs/${item.docId}`,
    query: { mode: 'edit' },
  })
}

let sourcePollTimer: ReturnType<typeof setInterval> | null = null
function stopSourcePolling() {
  if (sourcePollTimer) { clearInterval(sourcePollTimer); sourcePollTimer = null }
}
function startSourcePolling() {
  stopSourcePolling()
  sourcePollTimer = setInterval(async () => {
    await refreshSourceTasks(true)
    const hasRunning = sourceTasks.value.some(item => item.status === 'PENDING' || item.status === 'RUNNING')
    if (!hasRunning) {
      stopSourcePolling()
      await refreshDocs()
    }
  }, 3000)
}
onUnmounted(stopSourcePolling)

function openFilePicker() {
  fileInput.value?.click()
}

async function importFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  importing.value = true
  try {
    await importKnowledgeFile(knowledgeId.value, file)
    managementTips.success('文件已导入，索引任务已提交。')
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    importing.value = false
  }
}

async function importUrl() {
  const url = window.prompt('请输入网页地址（http 或 https）')?.trim()
  if (!url) return
  if (/feishu\.cn|larkoffice\.com/i.test(url)) {
    openFeishuDialog(url)
    return
  }
  importing.value = true
  try {
    await importKnowledgeUrl(knowledgeId.value, url)
    managementTips.success('网页已导入，索引任务已提交。')
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    importing.value = false
  }
}

function openFeishuDialog(initialUrl = '') {
  sourceUrlInput.value = initialUrl
  sourceScopeInput.value = 'SINGLE'
  sourceMaxDepthInput.value = '2'
  sourceAuthInput.value = 'BOT'
  sourceUserTokenInput.value = ''
  sourceAiEnrichInput.value = false
  resolvedSource.value = null
  sourceDialogOpen.value = true
}

async function resolveFeishuSource() {
  if (!sourceUrlInput.value.trim()) {
    managementTips.error('请先粘贴飞书 Wiki 或云文档链接')
    return
  }
  sourceResolving.value = true
  try {
    resolvedSource.value = await resolveKnowledgeSource(
      sourceUrlInput.value.trim(),
      sourceAuthInput.value,
      sourceScopeInput.value,
      sourceUserTokenInput.value.trim(),
    )
    if (resolvedSource.value.availableScopes.length
      && !resolvedSource.value.availableScopes.includes(sourceScopeInput.value)) {
      sourceScopeInput.value = resolvedSource.value.availableScopes[0]
    }
    managementTips.success(`校验通过：已读取“${resolvedSource.value.title || resolvedSource.value.objToken}”`)
  } catch (reason) {
    resolvedSource.value = null
    managementTips.error(errorMessage(reason))
  } finally {
    sourceResolving.value = false
  }
}

async function submitFeishuTask() {
  if (!resolvedSource.value) {
    managementTips.error('请先点击“校验链接”确认读取权限')
    return
  }
  sourceSubmitting.value = true
  try {
    const parsedDepth = Math.max(1, Number(sourceMaxDepthInput.value) || 2)
    await createKnowledgeSourceTask({
      knowledgeId: knowledgeId.value,
      url: sourceUrlInput.value.trim(),
      sourceName: resolvedSource.value.title,
      scopeType: sourceScopeInput.value,
      maxDepth: parsedDepth,
      authMode: sourceAuthInput.value,
      userAccessToken: sourceAuthInput.value === 'USER' ? sourceUserTokenInput.value.trim() : undefined,
      autoPublish: true,
      aiEnrich: sourceAiEnrichInput.value,
    })
    managementTips.success('飞书来源导入任务已创建，后台正在同步。')
    sourceDialogOpen.value = false
    activeTab.value = 'tasks'
    await load()
    startSourcePolling()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    sourceSubmitting.value = false
  }
}

async function refreshSourceTasks(silent = false) {
  if (!silent) sourceTasksLoading.value = true
  try {
    sourceTasks.value = await listKnowledgeSourceTasks(knowledgeId.value)
  } catch (reason) {
    if (!silent) managementTips.error(errorMessage(reason))
  } finally {
    if (!silent) sourceTasksLoading.value = false
  }
}

async function openSourceTaskDetail(item: KnowledgeSourceTask) {
  sourceDetailOpen.value = true
  sourceDetailLoading.value = true
  sourceTaskDetail.value = null
  try {
    sourceTaskDetail.value = await getKnowledgeSourceTaskDetail(item.taskId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    sourceDetailLoading.value = false
  }
}

async function retrySourceTask(item: KnowledgeSourceTask) {
  busy.value = true
  try {
    await retryKnowledgeSourceTask(item.taskId)
    managementTips.success('已创建失败项重试任务。')
    await refreshSourceTasks()
    startSourcePolling()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function triggerSourceSync(item: KnowledgeSourceTask) {
  busy.value = true
  try {
    await syncKnowledgeSource(item.sourceId)
    managementTips.success('已触发增量同步任务。')
    await refreshSourceTasks()
    startSourcePolling()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

// 目录节点新建 / 编辑弹窗
const dialogOpen = ref(false)
const saving = ref(false)
const editing = ref<KnowledgeDoc | null>(null)
const form = ref<KnowledgeDocSave>(emptyFolderForm())
const initialDocSnapshot = ref('')
const dirty = computed(() => JSON.stringify(form.value) !== initialDocSnapshot.value)

function emptyFolderForm(): KnowledgeDocSave {
  return { knowledgeId: knowledgeId.value, parentId: '', name: '', docType: 'FOLDER', sourceUrl: '', content: '' }
}
function openCreateFolder() {
  editing.value = null
  form.value = emptyFolderForm()
  initialDocSnapshot.value = JSON.stringify(form.value)
  dialogOpen.value = true
}
function openEditFolder(item: KnowledgeDoc) {
  editing.value = item
  form.value = {
    revision: item.revision,
    knowledgeId: item.knowledgeId,
    parentId: item.parentId,
    name: item.name,
    docType: item.docType,
    sourceUrl: item.sourceUrl,
    content: '',
  }
  initialDocSnapshot.value = JSON.stringify(form.value)
  dialogOpen.value = true
}

const availableParentFolders = computed(() => {
  const excluded = new Set<string>()
  if (editing.value) {
    const collect = (parentId: string) => {
      excluded.add(parentId)
      for (const item of docs.value) {
        if (item.parentId === parentId && !excluded.has(item.docId)) {
          collect(item.docId)
        }
      }
    }
    collect(editing.value.docId)
  }
  return docs.value.filter(doc => doc.docType === 'FOLDER' && !excluded.has(doc.docId))
})

async function saveDoc() {
  if (!form.value.name.trim()) { managementTips.error('请填写目录名称'); return }
  saving.value = true
  try {
    const body: KnowledgeDocSave = { ...form.value, name: form.value.name.trim() }
    if (!editing.value) {
      delete body.revision
      await createKnowledgeDoc(body)
    } else {
      await saveKnowledgeDocMeta(editing.value.docId, body)
    }
    managementTips.success(`“${body.name}”已保存。`)
    dialogOpen.value = false
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

async function toggleDoc(item: KnowledgeDoc) {
  const disabling = item.enabled
  if (!(await confirmManagement(`${disabling ? '取消' : '设置'}“${item.name}”参与检索？`, { danger: disabling }))) return
  busy.value = true
  try {
    const action = disabling ? disableKnowledgeDoc : enableKnowledgeDoc
    await action(item.docId, item.revision)
    managementTips.success(`“${item.name}”已${disabling ? '取消参与检索' : '参与检索'}。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

async function removeDoc(item: KnowledgeDoc) {
  if (!(await confirmManagement(`删除“${item.name}”？其切片将一并隐藏。`, { danger: true, confirmText: '删除' }))) return
  busy.value = true
  try {
    await deleteKnowledgeDoc(item.docId, item.revision)
    managementTips.success(`“${item.name}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

onMounted(() => { void load() })
</script>

<template>
  <ManagementShell current="知识库详情">
    <section v-if="!canQuery" class="management-card">
      <div class="management-empty"><p class="management-empty-title">暂无查询权限</p></div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills">
          <ElButton link type="primary" native-type="button" @click="router.push('/management/knowledges')">← 返回知识库</ElButton>
          <span class="management-page-title">{{ isCreate ? '新建知识库' : (knowledge?.knowledgeName || '知识库详情') }}</span>
          <ElTag v-if="!isCreate && knowledge && checkGlobal(knowledge.tenantId)" class="management-tag" type="warning" size="small" effect="plain">
            {{ tenantNameOf(knowledge.tenantId) }}
          </ElTag>
          <ElTag v-if="!isCreate && knowledge" class="management-tag" size="small" effect="plain">
            {{ configStatusLabels[knowledge.status] }} · {{ readinessLabels[knowledge.readiness] }}
          </ElTag>
          <ElTag v-if="!isCreate && knowledge && isReadOnlyGlobal(knowledge.tenantId)" class="management-tag" type="warning" size="small">只读</ElTag>
        </div>
        <div v-if="!isCreate" class="studio-toolbar-right">
          <input ref="fileInput" type="file" accept=".txt,.md,.html,.htm,.docx" hidden @change="importFile" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" :loading="importing" @click="openFilePicker">上传文档</ElButton>
          <ElButton v-if="canEdit" native-type="button" :disabled="importing" @click="openFeishuDialog()">导入飞书</ElButton>
          <ElButton v-if="canEdit" native-type="button" :disabled="importing" @click="importUrl">导入网页</ElButton>
          <ElButton v-if="canEdit" native-type="button" class="management-secondary" @click="openCreateDocPage">手动录入</ElButton>
          <ElButton v-if="canEdit" native-type="button" @click="openCreateFolder">+ 目录</ElButton>
        </div>
      </div>

      <section v-if="isCreate" class="management-card">
        <div class="management-card-body">
          <ElForm label-position="top" class="management-form" style="max-width: 680px">
            <ElFormItem label="知识库名称" required>
              <ElInput v-model="kbForm.knowledgeName" maxlength="120" placeholder="例如：产品手册知识库" />
            </ElFormItem>
            <ElFormItem label="描述">
              <ElInput v-model="kbForm.description" type="textarea" :rows="3" maxlength="500" />
            </ElFormItem>
            <ElFormItem label="标签（逗号分隔）">
              <ElInput v-model="kbForm.tags" placeholder="例如：产品,手册" />
            </ElFormItem>
            <ElFormItem label="向量模型（仅展示 EMBEDDING 用途）">
              <ElSelect v-model="kbForm.embeddingModelId" clearable placeholder="暂不绑定" style="width: 100%">
                <ElOption
                  v-for="item in embeddingModels"
                  :key="item.modelId"
                  :label="`${item.modelName}${isGlobalTenant(item.tenantId) ? '（全局共享）' : ''}`"
                  :value="item.modelId"
                />
              </ElSelect>
            </ElFormItem>
            <div class="management-form-grid">
              <ElFormItem label="召回条数">
                <ElInputNumber v-model="kbForm.maxResults" :min="1" :max="50" controls-position="right" style="width: 100%" />
              </ElFormItem>
              <ElFormItem label="最低分数">
                <ElInputNumber v-model="kbForm.minScore" :min="0" :max="1" :step="0.05" :precision="2" controls-position="right" style="width: 100%" />
              </ElFormItem>
            </div>
            <ElButton type="primary" native-type="button" class="management-primary" :loading="kbSaving" @click="saveKbConfig">
              创建知识库
            </ElButton>
          </ElForm>
        </div>
      </section>

      <template v-else>
      <section v-if="knowledge" class="management-card">
        <div class="management-card-body">
          <div class="management-card-desc">{{ knowledge.description || '尚未填写知识库说明' }}</div>
          <div class="studio-card-code">
            编码 {{ knowledge.knowledgeCode }} · 召回 {{ knowledge.maxResults }} 条 · 阈值 {{ knowledge.minScore }} ·
            {{ knowledge.docCount }} 文档 · {{ knowledge.segmentCount }} 切片
          </div>
        </div>
      </section>

      <div class="knowledge-tabs">
        <button type="button" class="knowledge-tab" :class="{ 'is-active': activeTab === 'docs' }" @click="switchTab('docs')">
          文档与切片（{{ docs.length }}）
        </button>
        <button type="button" class="knowledge-tab" :class="{ 'is-active': activeTab === 'tasks' }" @click="switchTab('tasks')">
          同步任务列表（{{ sourceTasks.length }}）
        </button>
        <button type="button" class="knowledge-tab" :class="{ 'is-active': activeTab === 'config' }" @click="switchTab('config')">
          基础配置
        </button>
      </div>

      <section v-if="activeTab === 'config'" class="management-card">
        <div class="management-card-body">
          <ElForm label-position="top" :disabled="!canEdit" class="management-form" style="max-width: 680px">
            <ElFormItem label="知识库编码（系统生成）">
              <ElInput :model-value="knowledge?.knowledgeCode || ''" disabled />
            </ElFormItem>
            <ElFormItem label="知识库名称" required>
              <ElInput v-model="kbForm.knowledgeName" maxlength="120" />
            </ElFormItem>
            <ElFormItem label="描述">
              <ElInput v-model="kbForm.description" type="textarea" :rows="3" maxlength="500" />
            </ElFormItem>
            <ElFormItem label="标签（逗号分隔）">
              <ElInput v-model="kbForm.tags" />
            </ElFormItem>
            <ElFormItem label="向量模型（仅展示 EMBEDDING 用途）">
              <ElSelect v-model="kbForm.embeddingModelId" clearable placeholder="暂不绑定" style="width: 100%">
                <ElOption
                  v-for="item in embeddingModels"
                  :key="item.modelId"
                  :label="`${item.modelName}${isGlobalTenant(item.tenantId) ? '（全局共享）' : ''}`"
                  :value="item.modelId"
                />
              </ElSelect>
            </ElFormItem>
            <div class="management-form-grid">
              <ElFormItem label="召回条数">
                <ElInputNumber v-model="kbForm.maxResults" :min="1" :max="50" controls-position="right" style="width: 100%" />
              </ElFormItem>
              <ElFormItem label="最低分数">
                <ElInputNumber v-model="kbForm.minScore" :min="0" :max="1" :step="0.05" :precision="2" controls-position="right" style="width: 100%" />
              </ElFormItem>
            </div>
            <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" :loading="kbSaving" @click="saveKbConfig">
              保存基础配置
            </ElButton>
          </ElForm>
        </div>
      </section>

      <section v-else-if="activeTab === 'tasks'" class="management-card">
        <div class="management-card-header">
          <div class="management-card-heading">
            <div class="management-card-title">知识来源同步任务</div>
            <div class="management-card-desc">集中管理飞书单页与页面树异步采集任务，支持按状态筛选、查看子项账本、重试失败项和增量同步</div>
          </div>
          <div class="management-card-actions">
            <ElInput v-model="sourceTaskKeyword" placeholder="搜索来源名称或任务ID" clearable size="small" style="width: 200px" />
            <ElSelect v-model="sourceTaskStatusFilter" placeholder="全部状态" clearable size="small" style="width: 120px">
              <ElOption label="待处理" value="PENDING" />
              <ElOption label="运行中" value="RUNNING" />
              <ElOption label="部分成功" value="PARTIAL_SUCCESS" />
              <ElOption label="成功" value="SUCCESS" />
              <ElOption label="失败" value="FAILED" />
            </ElSelect>
            <ElButton size="small" native-type="button" :loading="sourceTasksLoading" @click="refreshSourceTasks()">刷新</ElButton>
            <ElButton v-if="canEdit" size="small" type="primary" native-type="button" class="management-primary" @click="openFeishuDialog()">+ 新建飞书任务</ElButton>
          </div>
        </div>
        <ConfigCatalogTable :rows="filteredSourceTasks" :loading="sourceTasksLoading" empty-text="暂无来源同步任务，点击「导入飞书」创建第一个同步任务">
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="来源名称" min-width="200">
            <template #default="{ row }: { row: KnowledgeSourceTask }">
              <span class="catalog-code-link" @click="openSourceTaskDetail(row)">{{ row.sourceName || row.sourceId }}</span>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="采集范围" min-width="130">
            <template #default="{ row }: { row: KnowledgeSourceTask }">{{ sourceScopeLabels[row.scopeType] || row.scopeType }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="任务类型" min-width="100">
            <template #default="{ row }: { row: KnowledgeSourceTask }">{{ sourceTaskTypeLabels[row.taskType] || row.taskType }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="状态" min-width="100">
            <template #default="{ row }: { row: KnowledgeSourceTask }">
              <ElTag class="management-tag" size="small" effect="plain" :type="sourceTaskTagType(row.status)">
                {{ sourceTaskStatusLabels[row.status] || row.status }}
              </ElTag>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="当前阶段" min-width="100">
            <template #default="{ row }: { row: KnowledgeSourceTask }">{{ sourceTaskStageLabels[row.stage] || row.stage }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="处理进度" min-width="140">
            <template #default="{ row }: { row: KnowledgeSourceTask }">
              <span>成功 {{ row.successCount }} / {{ row.totalCount }}</span>
              <span v-if="row.failedCount > 0" class="management-field-error"> · 失败 {{ row.failedCount }}</span>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="创建时间" min-width="160">
            <template #default="{ row }: { row: KnowledgeSourceTask }">{{ formatTime(row.createTime) }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceTask} -->
          <ElTableColumn label="操作" min-width="200" fixed="right">
            <template #default="{ row }: { row: KnowledgeSourceTask }">
              <div class="management-actions catalog-actions" @click.stop>
                <ElButton link type="primary" native-type="button" @click="openSourceTaskDetail(row)">详情</ElButton>
                <ElButton v-if="canEdit && row.failedCount > 0" link type="primary" native-type="button" :disabled="busy" @click="retrySourceTask(row)">重试失败项</ElButton>
                <ElButton v-if="canEdit" link type="primary" native-type="button" :disabled="busy" @click="triggerSourceSync(row)">增量同步</ElButton>
              </div>
            </template>
          </ElTableColumn>
        </ConfigCatalogTable>
      </section>

      <ConfigCatalogTable v-else :rows="docTree" :loading="loading" row-key="docId" :default-expand-all="true" empty-text="暂无文档节点">
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="目录与文档" min-width="260">
          <template #default="{ row }: { row: KnowledgeDoc }">
            <span class="catalog-code-link" @click="openDocDetail(row.docId)">
              {{ row.name }}
            </span>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="类型" min-width="90">
          <template #default="{ row }: { row: KnowledgeDoc }">{{ docTypeLabels[row.docType] }}</template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="索引状态" min-width="110">
          <template #default="{ row }: { row: KnowledgeDoc }">
            <ElTag class="management-tag" size="small" effect="plain" :type="row.embedStatus === 'SUCCESS' ? 'success' : row.embedStatus === 'FAILED' ? 'danger' : 'info'">
              {{ indexStatusLabels[row.embedStatus] }}
            </ElTag>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="参与检索" min-width="95">
          <template #default="{ row }: { row: KnowledgeDoc }">
            <ElTag class="management-tag" size="small" :type="row.enabled ? 'success' : 'info'" effect="plain">
              {{ row.enabled ? '是' : '否' }}
            </ElTag>
          </template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="更新时间" min-width="160">
          <template #default="{ row }: { row: KnowledgeDoc }">{{ formatTime(row.lastUpdateTime || row.createTime) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="操作" min-width="240" fixed="right">
          <template #default="{ row }: { row: KnowledgeDoc }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="openDocDetail(row.docId)">查看</ElButton>
              <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEditDoc(row)">编辑</ElButton>
              <ElButton v-if="canPublish" link type="primary" native-type="button" :disabled="busy" @click="toggleDoc(row)">
                {{ row.enabled ? '取消检索' : '参与检索' }}
              </ElButton>
              <ElButton v-if="canPublish" link type="danger" native-type="button" :disabled="busy" @click="removeDoc(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>
      </template>
    </template>

    <ManagementDialog
      v-if="dialogOpen"
      :title="editing ? '编辑目录' : '新建目录'"
      :busy="saving"
      :dirty="dirty"
      @close="dialogOpen = false"
    >
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="目录名称" required><ElInput v-model="form.name" maxlength="255" /></ElFormItem>
        <ElFormItem label="上级目录">
          <ElSelect v-model="form.parentId" clearable placeholder="根节点" style="width: 100%">
            <ElOption v-for="item in availableParentFolders" :key="item.docId" :label="item.name" :value="item.docId" />
          </ElSelect>
        </ElFormItem>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="saving" class="management-primary" @click="saveDoc">保存</ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="sourceDialogOpen" title="导入飞书文档" :busy="sourceSubmitting || sourceResolving" :dirty="Boolean(sourceUrlInput)" @close="sourceDialogOpen = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="飞书链接" required>
          <div class="knowledge-retrieve-form">
            <ElInput v-model="sourceUrlInput" placeholder="粘贴飞书 Wiki 或新版云文档链接" />
            <ElButton native-type="button" :loading="sourceResolving" @click="resolveFeishuSource">校验链接</ElButton>
          </div>
        </ElFormItem>
        <div class="management-form-grid">
          <ElFormItem label="授权模式">
            <ElSelect v-model="sourceAuthInput" style="width: 100%">
              <ElOption label="企业应用身份（推荐）" value="BOT" />
              <ElOption label="用户授权令牌" value="USER" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="采集范围">
            <ElSelect v-model="sourceScopeInput" style="width: 100%">
              <ElOption
                v-for="scope in (resolvedSource?.availableScopes?.length ? resolvedSource.availableScopes : ['SINGLE', 'SUBTREE', 'SUBTREE_DEPTH'])"
                :key="scope"
                :label="sourceScopeLabels[scope as KnowledgeSourceScopeType] || scope"
                :value="scope"
              />
            </ElSelect>
          </ElFormItem>
        </div>
        <ElFormItem v-if="sourceScopeInput === 'SUBTREE_DEPTH'" label="最大展开深度">
          <ElInput v-model="sourceMaxDepthInput" placeholder="默认 2 层" />
        </ElFormItem>
        <ElFormItem v-if="sourceAuthInput === 'USER'" label="用户访问令牌（user_access_token）">
          <ElInput v-model="sourceUserTokenInput" type="password" show-password placeholder="仅个人私有文档需要填写" />
        </ElFormItem>
        <ElFormItem label="AI 知识加工">
          <ElSwitch v-model="sourceAiEnrichInput" active-text="开启" inactive-text="关闭" inline-prompt />
          <span class="management-field-hint" style="margin-left: 10px">开启后自动调用企业默认对话模型生成文档摘要与核心要点。</span>
        </ElFormItem>
        <div v-if="resolvedSource" class="management-field">
          <div class="management-field-label">预检结果</div>
          <div class="management-field-value">{{ resolvedSource.title || resolvedSource.objToken }}</div>
          <div class="management-field-hint">
            类型 {{ resolvedSource.objType || 'docx' }}
            <span v-if="resolvedSource.spaceId"> · 空间 {{ resolvedSource.spaceId }}</span>
          </div>
        </div>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="sourceSubmitting" :disabled="!resolvedSource" class="management-primary" @click="submitFeishuTask">创建导入任务</ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="sourceDetailOpen" title="来源任务详情" :busy="sourceDetailLoading" :dirty="false" @close="sourceDetailOpen = false">
      <div v-if="sourceTaskDetail" class="management-form">
        <div class="management-field">
          <div class="management-field-label">{{ sourceTaskDetail.source.sourceName }}</div>
          <div class="management-field-value">
            <ElTag class="management-tag" size="small" effect="plain" :type="sourceTaskTagType(sourceTaskDetail.task.status)">
              {{ sourceTaskStatusLabels[sourceTaskDetail.task.status] }}
            </ElTag>
            · {{ sourceTaskStageLabels[sourceTaskDetail.task.stage] }}
            · 成功 {{ sourceTaskDetail.task.successCount }}/{{ sourceTaskDetail.task.totalCount }}
            <span v-if="sourceTaskDetail.task.failedCount"> · 失败 {{ sourceTaskDetail.task.failedCount }}</span>
          </div>
          <div class="management-field-hint">
            开始 {{ formatTime(sourceTaskDetail.task.startedAt) }} · 结束 {{ formatTime(sourceTaskDetail.task.finishedAt) }}
          </div>
          <div v-if="sourceTaskDetail.task.errorMessage" class="management-field-error">{{ sourceTaskDetail.task.errorMessage }}</div>
        </div>
        <ConfigCatalogTable v-if="sourceTaskDetail.items.length" :rows="sourceTaskDetail.items" :loading="false" empty-text="暂未发现子对象">
          <!-- @vue-generic {KnowledgeSourceItem} -->
          <ElTableColumn label="页面标题" min-width="180">
            <template #default="{ row }: { row: KnowledgeSourceItem }">{{ row.title || row.sourceObjectId }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceItem} -->
          <ElTableColumn label="类型" min-width="80">
            <template #default="{ row }: { row: KnowledgeSourceItem }">{{ row.sourceObjectType }}</template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceItem} -->
          <ElTableColumn label="状态" min-width="100">
            <template #default="{ row }: { row: KnowledgeSourceItem }">
              <ElTag class="management-tag" size="small" effect="plain" :type="sourceItemTagType(row.localStatus)">
                {{ sourceItemStatusLabels[row.localStatus] || row.localStatus }}
              </ElTag>
            </template>
          </ElTableColumn>
          <!-- @vue-generic {KnowledgeSourceItem} -->
          <ElTableColumn label="失败原因" min-width="180">
            <template #default="{ row }: { row: KnowledgeSourceItem }">
              <span v-if="row.lastError" class="management-field-error">{{ row.lastError }}</span>
              <span v-else class="management-muted">—</span>
            </template>
          </ElTableColumn>
        </ConfigCatalogTable>
        <ElEmpty v-else description="暂未发现子对象" :image-size="54" />
      </div>
    </ManagementDialog>
  </ManagementShell>
</template>

<style scoped>
/* 色值取 design-system 令牌，圆角与间距沿用 management.css 体系 */
.knowledge-tabs { display: flex; gap: 8px; border-bottom: 1px solid var(--mp-border); padding-bottom: 10px; }
.knowledge-tab { border: 1px solid var(--mp-border); background: var(--ds-surface, #fff); color: var(--ds-text-body); border-radius: 8px; padding: 7px 14px; font-size: 13px; font-weight: 500; cursor: pointer; }
.knowledge-tab.is-active { border-color: var(--ds-brand, #1677ff); color: var(--ds-brand, #1677ff); background: var(--ds-brand-subtle, #eff6ff); font-weight: 600; }
.knowledge-retrieve-form { display: flex; gap: 8px; }
</style>
