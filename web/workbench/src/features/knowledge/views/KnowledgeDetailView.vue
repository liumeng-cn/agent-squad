<script setup lang="ts">
import {
  ElButton, ElEmpty, ElForm, ElFormItem, ElInput, ElOption, ElSelect, ElSwitch, ElTableColumn, ElTag,
} from 'element-plus'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  createKnowledgeDoc, deleteKnowledgeDoc, disableKnowledgeDoc, enableKnowledgeDoc,
  importKnowledgeFile, importKnowledgeUrl, resolveKnowledgeSource,
  createKnowledgeSourceTask, listKnowledgeSourceTasks, getKnowledgeSourceTaskDetail,
  retryKnowledgeSourceTask, syncKnowledgeSource,
  getKnowledge, getKnowledgeDoc, getKnowledgeIndexStatus, listKnowledgeDocs, listKnowledgeSegments,
  createKnowledgeDocVersion, listKnowledgeDocVersions, publishKnowledgeDocVersion,
  saveKnowledgeDoc, saveKnowledgeSegment, submitKnowledgeIndex,
  testKnowledgeRetrieve,
} from '../api/knowledgeApi'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeDocType, KnowledgeDocVersion, KnowledgeIndexTask,
  KnowledgeSegment, KnowledgeRetrieveHit, KnowledgeSourceResolve, KnowledgeSourceTask, KnowledgeSourceItem,
  KnowledgeSourceTaskDetail, KnowledgeSourceScopeType, KnowledgeSourceAuthMode,
} from '../model/knowledge'
import {
  docTypeLabels, indexStageLabels, indexStatusLabels, KNOWLEDGE_DOC_TYPES, taskStatusLabels,
  sourceScopeLabels, sourceTaskTypeLabels, sourceTaskStatusLabels, sourceTaskStageLabels, sourceItemStatusLabels,
} from '../model/knowledge'
import { configStatusLabels, readinessLabels, formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import ConfigCatalogTable from '../../../layouts/management/components/ConfigCatalogTable.vue'
import ManagementDialog from '../../../layouts/management/components/ManagementDialog.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/** 知识库详情：文档节点树、索引任务进度与切片人工修正。 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()
const knowledgeId = computed(() => String(route.params.id ?? ''))
const canQuery = computed(() => access.can('management:knowledge:query'))
const canEdit = computed(() => access.can('management:knowledge:edit'))
const canPublish = computed(() => access.can('management:knowledge:publish'))

const knowledge = ref<Knowledge | null>(null)
const docs = ref<KnowledgeDoc[]>([])
const segments = ref<KnowledgeSegment[]>([])
const task = ref<KnowledgeIndexTask | null>(null)
const activeDocId = ref('')
const activeDocDetail = ref<KnowledgeDoc | null>(null)
const docDetailDialogOpen = ref(false)
const docDetailLoading = ref(false)
const docViewTab = ref<'overview' | 'segments' | 'versions'>('overview')
const loading = ref(false)
const busy = ref(false)
const retrieveKeyword = ref('')
const retrieveHits = ref<KnowledgeRetrieveHit[]>([])
const retrieving = ref(false)
const versions = ref<KnowledgeDocVersion[]>([])
const versionBusy = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const resolvedSource = ref<KnowledgeSourceResolve | null>(null)
const activeTab = ref<'docs' | 'tasks'>('docs')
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

const activeDoc = computed(() => activeDocDetail.value ?? docs.value.find(item => item.docId === activeDocId.value) ?? null)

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

const activeBreadcrumb = computed(() => {
  const cfg = activeDoc.value?.ingestionConfig
  return cfg && typeof cfg.breadcrumbPath === 'string' ? cfg.breadcrumbPath : ''
})

const activeAiSummary = computed(() => {
  const cfg = activeDoc.value?.ingestionConfig
  return cfg && typeof cfg.aiSummary === 'string' ? cfg.aiSummary : ''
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

async function load() {
  if (!knowledgeId.value || !canQuery.value) return
  loading.value = true
  try {
    knowledge.value = await getKnowledge(knowledgeId.value)
    docs.value = await listKnowledgeDocs(knowledgeId.value)
    sourceTasks.value = await listKnowledgeSourceTasks(knowledgeId.value)
    if (activeDocId.value) await selectDoc(activeDocId.value)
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

async function switchTab(tab: 'docs' | 'tasks') {
  activeTab.value = tab
  if (tab === 'docs') {
    await refreshDocs()
  } else {
    await refreshSourceTasks()
  }
}

async function switchDocViewTab(tab: 'overview' | 'segments' | 'versions') {
  docViewTab.value = tab
  if (!activeDocId.value) return
  if (tab === 'overview') {
    try {
      activeDocDetail.value = await getKnowledgeDoc(activeDocId.value)
    } catch (reason) {
      managementTips.error(errorMessage(reason))
    }
  } else if (tab === 'segments') {
    try {
      segments.value = await listKnowledgeSegments(activeDocId.value)
    } catch (reason) {
      managementTips.error(errorMessage(reason))
    }
  } else {
    await refreshTask(true)
    await loadVersions(activeDocId.value)
  }
}

async function selectDoc(docId: string) {
  activeDocId.value = docId
  activeDocDetail.value = null
  docViewTab.value = 'overview'
  docDetailDialogOpen.value = true
  docDetailLoading.value = true
  segments.value = []
  task.value = null
  try {
    activeDocDetail.value = await getKnowledgeDoc(docId)
    segments.value = await listKnowledgeSegments(docId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    docDetailLoading.value = false
  }
  await refreshTask(true)
  await loadVersions(docId)
}

async function refreshTask(silent = false) {
  if (!activeDocId.value) return
  try {
    task.value = await getKnowledgeIndexStatus(activeDocId.value)
  } catch (reason) {
    if (!silent) managementTips.error(errorMessage(reason))
  }
}

let pollTimer: ReturnType<typeof setInterval> | null = null
let sourcePollTimer: ReturnType<typeof setInterval> | null = null
function stopPolling() {
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null }
  if (sourcePollTimer) { clearInterval(sourcePollTimer); sourcePollTimer = null }
}
function startSourcePolling() {
  if (sourcePollTimer) { clearInterval(sourcePollTimer); sourcePollTimer = null }
  sourcePollTimer = setInterval(async () => {
    await refreshSourceTasks(true)
    const hasRunning = sourceTasks.value.some(item => item.status === 'PENDING' || item.status === 'RUNNING')
    if (!hasRunning && sourcePollTimer) {
      clearInterval(sourcePollTimer)
      sourcePollTimer = null
    }
  }, 3000)
}
function startPolling() {
  stopPolling()
  pollTimer = setInterval(async () => {
    await refreshTask(true)
    if (!task.value || ['SUCCESS', 'FAILED', 'CANCELLED'].includes(task.value.status)) stopPolling()
  }, 3000)
}
onUnmounted(stopPolling)

async function submitIndex(rebuild: boolean) {
  if (!activeDocId.value) return
  busy.value = true
  try {
    task.value = await submitKnowledgeIndex(activeDocId.value, rebuild)
    managementTips.success(rebuild ? '已提交重建索引任务。' : '已提交索引任务。')
    startPolling()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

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

async function loadVersions(docId: string) {
  try {
    versions.value = await listKnowledgeDocVersions(docId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  }
}

async function createVersion() {
  if (!activeDocId.value) return
  versionBusy.value = true
  try {
    await createKnowledgeDocVersion(activeDocId.value)
    managementTips.success('已生成新的文档草稿版本。')
    await loadVersions(activeDocId.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    versionBusy.value = false
  }
}

async function publishVersion(version: KnowledgeDocVersion) {
  versionBusy.value = true
  try {
    await publishKnowledgeDocVersion(version.docVersionId)
    managementTips.success(`版本 ${version.versionNo} 已发布。`)
    await loadVersions(version.docId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    versionBusy.value = false
  }
}

async function runRetrieveTest() {
  if (!retrieveKeyword.value.trim()) {
    managementTips.error('请输入测试问题')
    return
  }
  retrieving.value = true
  try {
    retrieveHits.value = await testKnowledgeRetrieve(knowledgeId.value, retrieveKeyword.value.trim(), 5)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    retrieving.value = false
  }
}

// 文档节点编辑
const dialogOpen = ref(false)
const saving = ref(false)
const editing = ref<KnowledgeDoc | null>(null)
const form = ref<KnowledgeDocSave>(emptyDocForm())
const dirty = computed(() => Boolean(form.value.name))

function emptyDocForm(): KnowledgeDocSave {
  return { knowledgeId: knowledgeId.value, parentId: '', name: '', docType: 'TEXT', sourceUrl: '', content: '' }
}
function openCreate(docType: KnowledgeDocType = 'TEXT') {
  editing.value = null
  form.value = { ...emptyDocForm(), docType }
  dialogOpen.value = true
}
function openEdit(item: KnowledgeDoc) {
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
  dialogOpen.value = true
}
async function saveDoc() {
  if (!form.value.name.trim()) { managementTips.error('请填写节点名称'); return }
  saving.value = true
  try {
    const body: KnowledgeDocSave = { ...form.value }
    if (!editing.value) delete body.revision
    if (editing.value) await saveKnowledgeDoc(editing.value.docId, body)
    else await createKnowledgeDoc(body)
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
    if (activeDocId.value === item.docId) { activeDocId.value = ''; segments.value = []; task.value = null }
    managementTips.success(`“${item.name}”已删除。`)
    await load()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

// 切片修正
const segmentDialog = ref(false)
const segmentSaving = ref(false)
const segmentEditing = ref<KnowledgeSegment | null>(null)
const segmentContent = ref('')
function openSegment(item: KnowledgeSegment) {
  segmentEditing.value = item
  segmentContent.value = item.content
  segmentDialog.value = true
}
async function saveSegment() {
  if (!segmentEditing.value || !segmentContent.value.trim()) { managementTips.error('切片正文不能为空'); return }
  segmentSaving.value = true
  try {
    await saveKnowledgeSegment(segmentEditing.value.segmentId, segmentEditing.value.revision, segmentContent.value)
    managementTips.success('切片正文已修正，等待下一次索引。')
    segmentDialog.value = false
    await selectDoc(activeDocId.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    segmentSaving.value = false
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
          <span v-if="knowledge" class="management-page-title">{{ knowledge.knowledgeName }}</span>
          <ElTag v-if="knowledge" class="management-tag" size="small" effect="plain">
            {{ configStatusLabels[knowledge.status] }} · {{ readinessLabels[knowledge.readiness] }}
          </ElTag>
        </div>
        <div class="studio-toolbar-right">
          <input ref="fileInput" type="file" accept=".txt,.md,.html,.htm,.docx" hidden @change="importFile" />
          <ElButton v-if="canEdit" type="primary" native-type="button" class="management-primary" :loading="importing" @click="openFilePicker">上传文档</ElButton>
          <ElButton v-if="canEdit" native-type="button" :disabled="importing" @click="openFeishuDialog()">导入飞书</ElButton>
          <ElButton v-if="canEdit" native-type="button" :disabled="importing" @click="importUrl">导入网页</ElButton>
          <ElButton v-if="canEdit" native-type="button" class="management-secondary" @click="openCreate('TEXT')">手动录入</ElButton>
          <ElButton v-if="canEdit" native-type="button" @click="openCreate('FOLDER')">+ 目录</ElButton>
        </div>
      </div>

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
      </div>

      <section v-if="activeTab === 'tasks'" class="management-card">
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
            <span class="catalog-code-link" :class="{ 'is-active': activeDocId === row.docId }" @click="selectDoc(row.docId)">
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
        <ElTableColumn label="更新时间" min-width="160">
          <template #default="{ row }: { row: KnowledgeDoc }">{{ formatTime(row.lastUpdateTime || row.createTime) }}</template>
        </ElTableColumn>
        <!-- @vue-generic {KnowledgeDoc} -->
        <ElTableColumn label="操作" min-width="240" fixed="right">
          <template #default="{ row }: { row: KnowledgeDoc }">
            <div class="management-actions catalog-actions" @click.stop>
              <ElButton link type="primary" native-type="button" @click="selectDoc(row.docId)">查看</ElButton>
              <ElButton link type="primary" native-type="button" :disabled="!canEdit" @click="openEdit(row)">编辑</ElButton>
              <ElButton v-if="canPublish" link type="primary" native-type="button" :disabled="busy" @click="toggleDoc(row)">
                {{ row.enabled ? '取消检索' : '参与检索' }}
              </ElButton>
              <ElButton v-if="canPublish" link type="danger" native-type="button" :disabled="busy" @click="removeDoc(row)">删除</ElButton>
            </div>
          </template>
        </ElTableColumn>
      </ConfigCatalogTable>
    </template>

    <ManagementDialog
      v-if="docDetailDialogOpen && activeDoc"
      :title="activeDoc.name"
      :busy="docDetailLoading || busy"
      :dirty="false"
      :wide="true"
      @close="docDetailDialogOpen = false"
    >
      <div class="knowledge-dialog-bar">
        <div class="knowledge-subtabs" style="margin-bottom: 0; border-bottom: none; padding-bottom: 0">
          <button type="button" class="knowledge-subtab" :class="{ 'is-active': docViewTab === 'overview' }" @click="switchDocViewTab('overview')">
            全文概览
          </button>
          <button type="button" class="knowledge-subtab" :class="{ 'is-active': docViewTab === 'segments' }" @click="switchDocViewTab('segments')">
            切片明细（{{ segments.length }}）
          </button>
          <button type="button" class="knowledge-subtab" :class="{ 'is-active': docViewTab === 'versions' }" @click="switchDocViewTab('versions')">
            索引与召回
          </button>
        </div>
        <div class="management-card-actions">
          <ElButton v-if="canPublish" size="small" native-type="button" :disabled="busy" @click="submitIndex(false)">提交索引</ElButton>
          <ElButton v-if="canPublish" size="small" native-type="button" :disabled="busy" @click="submitIndex(true)">重建</ElButton>
          <ElButton size="small" native-type="button" @click="switchDocViewTab(docViewTab)">刷新</ElButton>
        </div>
      </div>

      <template v-if="docViewTab === 'overview'">
        <div v-if="activeBreadcrumb" class="management-field-hint" style="margin-bottom: 10px">路径：{{ activeBreadcrumb }}</div>
        <div v-if="activeAiSummary" class="knowledge-summary-box">
          <div class="knowledge-subhead">AI 文档摘要</div>
          <p>{{ activeAiSummary }}</p>
        </div>
        <div class="knowledge-overview-meta">
          <span>类型：{{ docTypeLabels[activeDoc.docType] }}</span>
          <span>索引：{{ indexStatusLabels[activeDoc.embedStatus] }}</span>
          <span>切片：{{ segments.length }}</span>
          <a v-if="activeDoc.sourceUrl" :href="activeDoc.sourceUrl" target="_blank" rel="noopener noreferrer" class="catalog-code-link">打开原文链接</a>
        </div>
        <div v-if="activeDoc.content" class="knowledge-fulltext">{{ activeDoc.content }}</div>
        <ElEmpty v-else :description="activeDoc.docType === 'FOLDER' ? '目录节点无正文内容，可展开查看下级文档' : '当前文档暂无正文内容'" :image-size="60" />
        <div v-if="segments.length" class="knowledge-overview-foot">
          <ElButton link type="primary" native-type="button" @click="switchDocViewTab('segments')">查看全部 {{ segments.length }} 个切片 →</ElButton>
        </div>
      </template>

      <template v-else-if="docViewTab === 'segments'">
        <div v-if="segments.length" class="knowledge-segments">
          <div v-for="item in segments" :key="item.segmentId" class="knowledge-segment">
            <div class="knowledge-segment-head">
              <span>#{{ item.positionNo }} {{ item.name || '切片' }}</span>
              <ElTag class="management-tag" size="small" effect="plain">{{ indexStatusLabels[item.status] }}</ElTag>
            </div>
            <div class="knowledge-segment-content">{{ item.content }}</div>
            <div class="knowledge-segment-foot">
              <span class="management-muted">{{ formatTime(item.createTime) }}</span>
              <ElButton v-if="canEdit" link type="primary" native-type="button" @click="openSegment(item)">修正正文</ElButton>
            </div>
          </div>
        </div>
        <ElEmpty v-else description="暂无切片" :image-size="68" />
      </template>

      <template v-else>
        <div v-if="task" class="management-field">
          <div class="management-field-label">索引任务</div>
          <div class="management-field-value">
            {{ taskStatusLabels[task.status] }}
            <span v-if="task.stage"> · {{ indexStageLabels[task.stage] }}</span>
            <span v-if="task.retryCount"> · 重试 {{ task.retryCount }}</span>
            <span v-if="task.segmentCount"> · {{ task.segmentCount }} 切片</span>
          </div>
          <div v-if="task.errorMessage" class="management-field-error">{{ task.errorMessage }}</div>
          <div class="management-field-hint">开始 {{ formatTime(task.startedAt) }} · 结束 {{ formatTime(task.finishedAt) }}</div>
        </div>
        <div v-else class="management-empty is-compact">
          <p class="management-empty-desc">当前文档暂无索引任务。</p>
        </div>

        <div class="knowledge-version-panel">
          <div class="knowledge-subhead">文档版本
            <ElButton v-if="canEdit" link type="primary" native-type="button" :disabled="versionBusy" @click="createVersion">生成草稿</ElButton>
          </div>
          <div v-if="versions.length" class="knowledge-version-list">
            <div v-for="version in versions" :key="version.docVersionId" class="knowledge-version-row">
              <span>v{{ version.versionNo }} · {{ version.status }}</span>
              <ElButton v-if="canPublish && ['DRAFT', 'READY'].includes(version.status)" link type="primary" native-type="button" :disabled="versionBusy" @click="publishVersion(version)">发布</ElButton>
            </div>
          </div>
          <span v-else class="management-field-hint">暂无版本记录，生成草稿后可发布。</span>
        </div>

        <div class="knowledge-retrieve-test">
          <div class="knowledge-subhead">召回测试</div>
          <div class="knowledge-retrieve-form">
            <ElInput v-model="retrieveKeyword" placeholder="输入业务问题测试知识召回" @keyup.enter="runRetrieveTest" />
            <ElButton type="primary" :loading="retrieving" @click="runRetrieveTest">测试</ElButton>
          </div>
          <div v-if="retrieveHits.length" class="knowledge-retrieve-results">
            <div v-for="hit in retrieveHits" :key="hit.segmentId" class="knowledge-retrieve-hit">
              <div class="knowledge-retrieve-hit-head"><strong>{{ hit.name }}</strong><span>{{ hit.score.toFixed(4) }}</span></div>
              <p>{{ hit.content }}</p>
            </div>
          </div>
          <ElEmpty v-else description="输入问题查看召回证据" :image-size="54" />
        </div>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="dialogOpen" :title="editing ? '编辑文档节点' : '新建文档节点'" :busy="saving" :dirty="dirty" @close="dialogOpen = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="名称" required><ElInput v-model="form.name" maxlength="255" /></ElFormItem>
        <div class="management-form-grid">
          <ElFormItem label="类型">
            <ElSelect v-model="form.docType" style="width: 100%" :disabled="Boolean(editing)">
              <ElOption v-for="option in KNOWLEDGE_DOC_TYPES" :key="option.value" :label="option.label" :value="option.value" />
            </ElSelect>
          </ElFormItem>
          <ElFormItem label="上级目录">
            <ElSelect v-model="form.parentId" clearable placeholder="根节点" style="width: 100%">
              <ElOption v-for="item in docs.filter(doc => doc.docType === 'FOLDER')" :key="item.docId" :label="item.name" :value="item.docId" />
            </ElSelect>
          </ElFormItem>
        </div>
        <ElFormItem v-if="form.docType === 'URL'" label="来源地址"><ElInput v-model="form.sourceUrl" placeholder="https://" /></ElFormItem>
        <ElFormItem v-else-if="!editing" label="正文">
          <ElInput v-model="form.content" type="textarea" :rows="6" placeholder="仅文本节点需要填写；文件节点由上传接口补齐" />
        </ElFormItem>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="saving" class="management-primary" @click="saveDoc">保存</ElButton>
      </template>
    </ManagementDialog>

    <ManagementDialog v-if="segmentDialog" title="修正切片正文" :busy="segmentSaving" :dirty="Boolean(segmentContent)" @close="segmentDialog = false">
      <ElForm label-position="top" class="management-form">
        <ElFormItem label="正文"><ElInput v-model="segmentContent" type="textarea" :rows="12" /></ElFormItem>
        <p class="management-field-hint">保存后重新计算摘要并把切片回退为待索引。</p>
      </ElForm>
      <template #actions>
        <ElButton type="primary" native-type="button" :loading="segmentSaving" class="management-primary" @click="saveSegment">保存</ElButton>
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
.knowledge-dialog-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 14px; padding-bottom: 10px; border-bottom: 1px solid var(--mp-border); }
.knowledge-subtabs { display: flex; gap: 6px; margin-bottom: 14px; border-bottom: 1px solid var(--mp-border); padding-bottom: 8px; }
.knowledge-subtab { border: 1px solid transparent; background: transparent; color: var(--ds-text-muted); border-radius: 6px; padding: 5px 10px; font-size: 12px; font-weight: 500; cursor: pointer; }
.knowledge-subtab.is-active { border-color: var(--mp-border); background: var(--ds-surface-subtle, #f6f8fa); color: var(--ds-text, #101828); font-weight: 600; }
.knowledge-summary-box { margin-bottom: 12px; padding: 10px 12px; border: 1px solid var(--mp-border); border-radius: 8px; background: var(--ds-surface-subtle, #f8fafc); }
.knowledge-summary-box p { margin: 4px 0 0; font-size: 12.5px; line-height: 1.6; color: var(--ds-text-body); }
.knowledge-overview-meta { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; font-size: 12px; color: var(--ds-text-muted); }
.knowledge-fulltext { max-height: 460px; overflow: auto; padding: 12px 14px; border: 1px solid var(--mp-border); border-radius: 8px; white-space: pre-wrap; font-size: 13px; line-height: 1.7; color: var(--ds-text-body); background: var(--ds-surface, #fff); }
.knowledge-overview-foot { margin-top: 10px; text-align: right; }
.knowledge-detail-grid { display: grid; grid-template-columns: minmax(0, 1.6fr) minmax(320px, 1fr); gap: 16px; align-items: start; }
.knowledge-side { min-width: 0; }
.knowledge-indent { margin-right: 6px; color: var(--ds-text-muted); }
.knowledge-subhead { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; font-size: 13px; font-weight: 600; }
.knowledge-version-panel, .knowledge-retrieve-test { margin-bottom: 16px; padding-bottom: 14px; border-bottom: 1px solid var(--mp-border); }
.knowledge-version-list { display: grid; gap: 6px; }
.knowledge-version-row { display: flex; align-items: center; justify-content: space-between; padding: 6px 8px; border: 1px solid var(--mp-border); border-radius: 6px; font-size: 12px; }
.knowledge-retrieve-form { display: flex; gap: 8px; }
.knowledge-retrieve-results { display: grid; gap: 8px; margin-top: 10px; }
.knowledge-retrieve-hit { padding: 9px 10px; border: 1px solid var(--mp-border); border-radius: 6px; }
.knowledge-retrieve-hit-head { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; }
.knowledge-retrieve-hit p { margin: 6px 0 0; max-height: 90px; overflow: auto; white-space: pre-wrap; font-size: 12px; line-height: 1.5; color: var(--ds-text-body); }
.knowledge-segments { display: grid; gap: 12px; }
.knowledge-segment { border: 1px solid var(--mp-border); border-radius: var(--ds-radius-md); padding: 12px 14px; }
.knowledge-segment-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; font-size: 13px; font-weight: 600; }
.knowledge-segment-content { margin-top: 8px; max-height: 120px; overflow: auto; white-space: pre-wrap; font-size: 12px; line-height: 1.6; color: var(--ds-text-body); }
.knowledge-segment-foot { display: flex; align-items: center; justify-content: space-between; margin-top: 8px; }
@media (max-width: 1100px) { .knowledge-detail-grid { grid-template-columns: minmax(0, 1fr); } }
</style>
