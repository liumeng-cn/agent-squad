<script setup lang="ts">
import {
  ElButton, ElEmpty, ElForm, ElFormItem, ElInput, ElOption, ElSelect, ElTag,
} from 'element-plus'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../../shared/http/http'
import { useManagementStore } from '../../iam/stores/management'
import {
  createKnowledgeDoc, createKnowledgeDocVersion, getKnowledge, getKnowledgeDoc, getKnowledgeIndexStatus,
  listKnowledgeDocs, listKnowledgeDocVersions, listKnowledgeSegments, publishKnowledgeDocVersion,
  saveKnowledgeDocContent, saveKnowledgeDocMeta, saveKnowledgeSegment, submitKnowledgeIndex,
  testKnowledgeRetrieve,
} from '../api/knowledgeApi'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeDocVersion, KnowledgeIndexTask,
  KnowledgeRetrieveHit, KnowledgeSegment,
} from '../model/knowledge'
import {
  docTypeLabels, indexStageLabels, indexStatusLabels, taskStatusLabels,
} from '../model/knowledge'
import { formatTime } from '../../agent-studio/model/agentConfigLabels'
import { managementTips } from '../../../layouts/management/composables/useManagementTips'
import { confirmManagement } from '../../../layouts/management/components/confirmManagement'
import { useTenantFilter } from '../../../layouts/management/composables/useTenantFilter'
import MarkdownEditor from '../../../shared/components/MarkdownEditor.vue'
import MarkdownTextViewer from '../../../shared/components/MarkdownTextViewer.vue'
import ManagementShell from '../../../layouts/management/ManagementShell.vue'

/**
 * 知识库文档独立详情 / 新建 / 编辑页
 *
 * 默认以只读模式展示文档正文（Markdown / 纯文本切换），编辑与切片修正均在页内完成，避免弹窗拥挤与误改。
 */
const route = useRoute()
const router = useRouter()
const access = useManagementStore()
const { isReadOnlyGlobal, loadTenants } = useTenantFilter()

const knowledgeId = computed(() => String(route.params.id ?? ''))
const isCreate = computed(() => route.name === 'management-knowledge-doc-new')
const docId = computed(() => (isCreate.value ? '' : String(route.params.docId ?? '')))

const canQuery = computed(() => access.can('management:knowledge:query'))
const hasEditPerm = computed(() => access.can('management:knowledge:edit'))
const hasPublishPerm = computed(() => access.can('management:knowledge:publish'))

const knowledge = ref<Knowledge | null>(null)
const allDocs = ref<KnowledgeDoc[]>([])
const doc = ref<KnowledgeDoc | null>(null)
const segments = ref<KnowledgeSegment[]>([])
const task = ref<KnowledgeIndexTask | null>(null)
const versions = ref<KnowledgeDocVersion[]>([])

const canEdit = computed(() => hasEditPerm.value && (isCreate.value || !isReadOnlyGlobal(knowledge.value?.tenantId)))
const canPublish = computed(() => hasPublishPerm.value && !isReadOnlyGlobal(knowledge.value?.tenantId))
const isEditMode = computed(() => !isCreate.value && canEdit.value && route.query.mode === 'edit')

const pageTitle = computed(() => {
  if (isCreate.value) return '新建文档'
  if (isEditMode.value) return `编辑 · ${doc.value?.name || '文档'}`
  return doc.value?.name || '文档详情'
})

const loading = ref(false)
const busy = ref(false)
const saving = ref(false)
const docViewTab = ref<'overview' | 'segments' | 'versions'>('overview')
const segmentDisplayMode = ref<'markdown' | 'text'>('markdown')

// 新建表单
const createForm = ref<KnowledgeDocSave>({
  knowledgeId: '',
  parentId: '',
  name: '',
  docType: 'TEXT',
  sourceUrl: '',
  content: '',
})

// 编辑表单
const editName = ref('')
const editParentId = ref('')
const editSourceUrl = ref('')
const editContent = ref('')
const initialEditSnapshot = ref('')

const editDirty = computed(() => {
  if (!isEditMode.value || !doc.value) return false
  return currentEditSnapshot() !== initialEditSnapshot.value
})

function currentEditSnapshot() {
  return JSON.stringify({
    name: editName.value,
    parentId: editParentId.value,
    sourceUrl: editSourceUrl.value,
    content: editContent.value,
  })
}

function syncEditForm(item: KnowledgeDoc) {
  editName.value = item.name
  editParentId.value = item.parentId || ''
  editSourceUrl.value = item.sourceUrl || ''
  editContent.value = item.content || ''
  initialEditSnapshot.value = currentEditSnapshot()
}

// 切片内联修正
const editingSegmentId = ref('')
const editingSegmentContent = ref('')
const segmentSaving = ref(false)

// 索引 / 版本 / 召回
const versionBusy = ref(false)
const retrieveKeyword = ref('')
const retrieveHits = ref<KnowledgeRetrieveHit[]>([])
const retrieving = ref(false)

const breadcrumbPath = computed(() => {
  const cfg = doc.value?.ingestionConfig
  return cfg && typeof cfg.breadcrumbPath === 'string' ? cfg.breadcrumbPath : ''
})

const aiSummary = computed(() => {
  const cfg = doc.value?.ingestionConfig
  return cfg && typeof cfg.aiSummary === 'string' ? cfg.aiSummary : ''
})

const availableParentFolders = computed(() => {
  const excluded = new Set<string>()
  if (!isCreate.value && doc.value) {
    const collect = (parentId: string) => {
      excluded.add(parentId)
      for (const item of allDocs.value) {
        if (item.parentId === parentId && !excluded.has(item.docId)) {
          collect(item.docId)
        }
      }
    }
    collect(doc.value.docId)
  }
  return allDocs.value.filter(item => item.docType === 'FOLDER' && !excluded.has(item.docId))
})

let pollTimer: ReturnType<typeof setInterval> | null = null
function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}
function startPolling() {
  stopPolling()
  pollTimer = setInterval(async () => {
    await refreshTask(true)
    if (!task.value || ['SUCCESS', 'FAILED', 'CANCELLED'].includes(task.value.status)) {
      stopPolling()
      await refreshDocOnly()
      if (docId.value) {
        segments.value = await listKnowledgeSegments(docId.value).catch(() => segments.value)
      }
    }
  }, 3000)
}
onUnmounted(stopPolling)

async function loadPage() {
  stopPolling()
  editingSegmentId.value = ''
  editingSegmentContent.value = ''
  if (!knowledgeId.value) return
  if (!isCreate.value && !canQuery.value) return

  loading.value = true
  try {
    await loadTenants()
    const [kbData, docList] = await Promise.all([
      getKnowledge(knowledgeId.value),
      listKnowledgeDocs(knowledgeId.value),
    ])
    knowledge.value = kbData
    allDocs.value = docList

    if (isCreate.value) {
      doc.value = null
      segments.value = []
      task.value = null
      versions.value = []
      createForm.value = {
        knowledgeId: knowledgeId.value,
        parentId: '',
        name: '',
        docType: 'TEXT',
        sourceUrl: '',
        content: '',
      }
      return
    }

    if (!docId.value) return
    const detail = await getKnowledgeDoc(docId.value)
    doc.value = detail
    syncEditForm(detail)
    segments.value = await listKnowledgeSegments(docId.value)
    await refreshTask(true)
    await loadVersions(docId.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    loading.value = false
  }
}

async function refreshDocOnly() {
  if (!docId.value) return
  try {
    const detail = await getKnowledgeDoc(docId.value)
    doc.value = detail
    if (!isEditMode.value) {
      syncEditForm(detail)
    }
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  }
}

async function switchDocViewTab(tab: 'overview' | 'segments' | 'versions') {
  docViewTab.value = tab
  if (!docId.value) return
  if (tab === 'overview') {
    await refreshDocOnly()
  } else if (tab === 'segments') {
    try {
      segments.value = await listKnowledgeSegments(docId.value)
    } catch (reason) {
      managementTips.error(errorMessage(reason))
    }
  } else {
    await refreshTask(true)
    await loadVersions(docId.value)
  }
}

async function refreshTask(silent = false) {
  if (!docId.value) return
  try {
    task.value = await getKnowledgeIndexStatus(docId.value)
  } catch (reason) {
    if (!silent) managementTips.error(errorMessage(reason))
  }
}

async function loadVersions(targetDocId: string) {
  try {
    versions.value = await listKnowledgeDocVersions(targetDocId)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  }
}

function backToKnowledge() {
  void router.push(`/management/knowledges/${knowledgeId.value}`)
}

function enterEditMode() {
  if (!canEdit.value || !doc.value || doc.value.docType === 'FOLDER') return
  syncEditForm(doc.value)
  void router.replace({ query: { mode: 'edit' } })
}

async function cancelEdit() {
  if (editDirty.value && !(await confirmManagement('放弃尚未保存的修改？'))) return
  if (doc.value) syncEditForm(doc.value)
  void router.replace({ query: {} })
}

async function saveCreate() {
  if (!createForm.value.name.trim()) {
    managementTips.error('请填写文档名称')
    return
  }
  saving.value = true
  try {
    const created = await createKnowledgeDoc({
      knowledgeId: knowledgeId.value,
      parentId: createForm.value.parentId || '',
      name: createForm.value.name.trim(),
      docType: 'TEXT',
      sourceUrl: '',
      content: createForm.value.content ?? '',
    })
    managementTips.success(`“${created.name}”已创建。`)
    await router.replace(`/management/knowledges/${knowledgeId.value}/docs/${created.docId}`)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

async function saveEdit() {
  if (!doc.value) return
  const nextName = editName.value.trim()
  if (!nextName) {
    managementTips.error('请填写文档名称')
    return
  }

  const metaChanged = nextName !== doc.value.name
    || (editParentId.value || '') !== (doc.value.parentId || '')
    || (editSourceUrl.value || '') !== (doc.value.sourceUrl || '')
  const contentChanged = doc.value.docType !== 'FOLDER'
    && editContent.value !== (doc.value.content || '')

  if (!metaChanged && !contentChanged) {
    void router.replace({ query: {} })
    return
  }

  saving.value = true
  try {
    let current = doc.value
    if (metaChanged) {
      current = await saveKnowledgeDocMeta(current.docId, {
        revision: current.revision,
        knowledgeId: current.knowledgeId,
        parentId: editParentId.value || '',
        name: nextName,
        docType: current.docType,
        sourceUrl: editSourceUrl.value || '',
      })
    }
    if (contentChanged) {
      current = await saveKnowledgeDocContent(current.docId, {
        revision: current.revision,
        knowledgeId: current.knowledgeId,
        parentId: current.parentId || '',
        name: current.name,
        docType: current.docType,
        sourceUrl: current.sourceUrl || '',
        content: editContent.value,
      })
    }
    doc.value = current
    syncEditForm(current)
    managementTips.success(contentChanged ? '文档已保存。如需更新向量检索，请点击「重建」。' : '文档信息已保存。')
    await router.replace({ query: {} })
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    saving.value = false
  }
}

async function submitIndex(rebuild: boolean) {
  if (!docId.value) return
  busy.value = true
  try {
    task.value = await submitKnowledgeIndex(docId.value, rebuild)
    managementTips.success(rebuild ? '已提交重建索引任务。' : '已提交索引任务。')
    startPolling()
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    busy.value = false
  }
}

function startEditSegment(item: KnowledgeSegment) {
  editingSegmentId.value = item.segmentId
  editingSegmentContent.value = item.content
}

function cancelEditSegment() {
  editingSegmentId.value = ''
  editingSegmentContent.value = ''
}

async function saveSegmentInline(item: KnowledgeSegment) {
  if (!editingSegmentContent.value.trim()) {
    managementTips.error('切片正文不能为空')
    return
  }
  segmentSaving.value = true
  try {
    await saveKnowledgeSegment(item.segmentId, item.revision, editingSegmentContent.value)
    managementTips.success('切片正文已修正，等待下一次索引。')
    editingSegmentId.value = ''
    editingSegmentContent.value = ''
    segments.value = await listKnowledgeSegments(docId.value)
  } catch (reason) {
    managementTips.error(errorMessage(reason))
  } finally {
    segmentSaving.value = false
  }
}

async function createVersion() {
  if (!docId.value) return
  versionBusy.value = true
  try {
    await createKnowledgeDocVersion(docId.value)
    managementTips.success('已生成新的文档草稿版本。')
    await loadVersions(docId.value)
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

watch(
  () => [route.name, route.params.id, route.params.docId],
  () => { void loadPage() },
)

watch(
  () => route.query.mode,
  (mode) => {
    if (mode === 'edit' && doc.value && canEdit.value) {
      syncEditForm(doc.value)
    }
  },
)

onMounted(() => { void loadPage() })
</script>

<template>
  <ManagementShell :current="pageTitle">
    <section v-if="!isCreate && !canQuery" class="management-card">
      <div class="management-empty"><p class="management-empty-title">暂无查询权限</p></div>
    </section>

    <template v-else>
      <div class="studio-toolbar">
        <div class="studio-pills">
          <ElButton link type="primary" native-type="button" @click="backToKnowledge">← 返回知识库</ElButton>
          <span class="management-page-title">{{ isCreate ? '新建文档' : (doc?.name || '文档详情') }}</span>
          <ElTag v-if="!isCreate && doc" class="management-tag" size="small" effect="plain">
            {{ docTypeLabels[doc.docType] }}
          </ElTag>
          <ElTag
            v-if="!isCreate && doc"
            class="management-tag"
            size="small"
            effect="plain"
            :type="doc.embedStatus === 'SUCCESS' ? 'success' : doc.embedStatus === 'FAILED' ? 'danger' : 'info'"
          >
            {{ indexStatusLabels[doc.embedStatus] }}
          </ElTag>
          <ElTag v-if="!isCreate && knowledge && isReadOnlyGlobal(knowledge.tenantId)" class="management-tag" type="warning" size="small">
            只读
          </ElTag>
        </div>

        <div class="studio-toolbar-right">
          <template v-if="isCreate">
            <ElButton native-type="button" :disabled="saving" @click="backToKnowledge">取消</ElButton>
            <ElButton type="primary" native-type="button" class="management-primary" :loading="saving" @click="saveCreate">创建文档</ElButton>
          </template>
          <template v-else-if="isEditMode">
            <ElButton native-type="button" :disabled="saving" @click="cancelEdit">取消编辑</ElButton>
            <ElButton type="primary" native-type="button" class="management-primary" :loading="saving" @click="saveEdit">保存修改</ElButton>
          </template>
          <template v-else-if="doc">
            <ElButton
              v-if="canEdit && doc.docType !== 'FOLDER'"
              type="primary"
              native-type="button"
              class="management-primary"
              @click="enterEditMode"
            >
              编辑
            </ElButton>
            <ElButton v-if="canPublish" native-type="button" :disabled="busy" @click="submitIndex(false)">提交索引</ElButton>
            <ElButton v-if="canPublish" native-type="button" :disabled="busy" @click="submitIndex(true)">重建</ElButton>
            <ElButton native-type="button" :loading="loading" @click="switchDocViewTab(docViewTab)">刷新</ElButton>
          </template>
        </div>
      </div>

      <!-- 新建文档 -->
      <section v-if="isCreate" class="management-card">
        <div class="management-card-body">
          <ElForm label-position="top" class="management-form">
            <div class="management-form-grid">
              <ElFormItem label="文档名称" required>
                <ElInput v-model="createForm.name" maxlength="255" placeholder="例如：车辆入库操作手册" />
              </ElFormItem>
              <ElFormItem label="上级目录">
                <ElSelect v-model="createForm.parentId" clearable placeholder="根节点" style="width: 100%">
                  <ElOption v-for="item in availableParentFolders" :key="item.docId" :label="item.name" :value="item.docId" />
                </ElSelect>
              </ElFormItem>
            </div>
            <ElFormItem label="文档正文">
              <MarkdownEditor
                :model-value="createForm.content ?? ''"
                :min-height="560"
                default-mode="split"
                placeholder="支持 Markdown 语法编写文档正文…"
                @update:model-value="val => { createForm.content = val }"
              />
            </ElFormItem>
          </ElForm>
        </div>
      </section>

      <!-- 编辑态 -->
      <section v-else-if="isEditMode && doc" class="management-card">
        <div class="management-card-body">
          <ElForm label-position="top" class="management-form">
            <div class="doc-edit-meta-grid">
              <ElFormItem label="文档名称" required>
                <ElInput v-model="editName" maxlength="255" />
              </ElFormItem>
              <ElFormItem label="上级目录">
                <ElSelect v-model="editParentId" clearable placeholder="根节点" style="width: 100%">
                  <ElOption v-for="item in availableParentFolders" :key="item.docId" :label="item.name" :value="item.docId" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem v-if="doc?.docType === 'URL'" label="来源地址">
                <ElInput v-model="editSourceUrl" placeholder="https://" />
              </ElFormItem>
            </div>
            <ElFormItem v-if="doc?.docType !== 'FOLDER'" label="文档正文">
              <MarkdownEditor
                v-model="editContent"
                :min-height="580"
                default-mode="split"
                placeholder="在此使用 Markdown 编辑文档正文内容…"
              />
            </ElFormItem>
          </ElForm>
        </div>
      </section>

      <!-- 只读详情态 -->
      <template v-else-if="doc">
        <div class="knowledge-tabs">
          <button type="button" class="knowledge-tab" :class="{ 'is-active': docViewTab === 'overview' }" @click="switchDocViewTab('overview')">
            全文概览
          </button>
          <button type="button" class="knowledge-tab" :class="{ 'is-active': docViewTab === 'segments' }" @click="switchDocViewTab('segments')">
            切片明细（{{ segments.length }}）
          </button>
          <button type="button" class="knowledge-tab" :class="{ 'is-active': docViewTab === 'versions' }" @click="switchDocViewTab('versions')">
            索引与召回
          </button>
        </div>

        <section v-if="docViewTab === 'overview'" class="management-card">
          <div class="management-card-body">
            <div v-if="breadcrumbPath" class="management-field-hint" style="margin-bottom: 10px">路径：{{ breadcrumbPath }}</div>
            <div v-if="aiSummary" class="knowledge-summary-box">
              <div class="knowledge-subhead">AI 文档摘要</div>
              <p>{{ aiSummary }}</p>
            </div>
            <div class="knowledge-overview-meta">
              <span>类型：{{ docTypeLabels[doc.docType] }}</span>
              <span>索引：{{ indexStatusLabels[doc.embedStatus] }}</span>
              <span>切片：{{ segments.length }}</span>
              <span>更新时间：{{ formatTime(doc.lastUpdateTime || doc.createTime) }}</span>
              <a v-if="doc.sourceUrl" :href="doc.sourceUrl" target="_blank" rel="noopener noreferrer" class="catalog-code-link">打开原文链接</a>
            </div>
            <MarkdownTextViewer
              v-if="doc.content"
              :content="doc.content"
              default-mode="markdown"
              max-height="none"
            />
            <ElEmpty
              v-else
              :description="doc.docType === 'FOLDER' ? '目录节点无正文内容，可返回列表展开查看下级文档' : '当前文档暂无正文内容'"
              :image-size="68"
            />
            <div v-if="segments.length" class="knowledge-overview-foot">
              <ElButton link type="primary" native-type="button" @click="switchDocViewTab('segments')">查看全部 {{ segments.length }} 个切片 →</ElButton>
            </div>
          </div>
        </section>

        <section v-else-if="docViewTab === 'segments'" class="management-card">
          <div class="management-card-body">
            <div v-if="segments.length" class="knowledge-segments">
              <div class="knowledge-subhead" style="margin-bottom: 4px">
                <span>共 {{ segments.length }} 条切片</span>
                <div class="knowledge-mode-toggle">
                  <ElButton size="small" :type="segmentDisplayMode === 'markdown' ? 'primary' : 'default'" native-type="button" @click="segmentDisplayMode = 'markdown'">Markdown</ElButton>
                  <ElButton size="small" :type="segmentDisplayMode === 'text' ? 'primary' : 'default'" native-type="button" @click="segmentDisplayMode = 'text'">纯文本</ElButton>
                </div>
              </div>
              <div v-for="item in segments" :key="item.segmentId" class="knowledge-segment">
                <div class="knowledge-segment-head">
                  <span>#{{ item.positionNo }} {{ item.name || '切片' }}</span>
                  <ElTag class="management-tag" size="small" effect="plain">{{ indexStatusLabels[item.status] }}</ElTag>
                </div>
                <div v-if="editingSegmentId === item.segmentId" style="margin-top: 10px">
                  <MarkdownEditor
                    v-model="editingSegmentContent"
                    :min-height="280"
                    default-mode="split"
                    placeholder="在此修正切片正文…"
                  />
                  <div class="knowledge-segment-edit-actions">
                    <span class="management-field-hint">保存后重新计算摘要并把切片回退为待索引。</span>
                    <div class="management-actions">
                      <ElButton size="small" native-type="button" :disabled="segmentSaving" @click="cancelEditSegment">取消</ElButton>
                      <ElButton size="small" type="primary" native-type="button" :loading="segmentSaving" @click="saveSegmentInline(item)">保存</ElButton>
                    </div>
                  </div>
                </div>
                <template v-else>
                  <div style="margin-top: 8px">
                    <MarkdownTextViewer :content="item.content" :default-mode="segmentDisplayMode" max-height="260px" :compact="true" />
                  </div>
                  <div class="knowledge-segment-foot">
                    <span class="management-muted">{{ formatTime(item.createTime) }}</span>
                    <ElButton v-if="canEdit" link type="primary" native-type="button" @click="startEditSegment(item)">修正正文</ElButton>
                  </div>
                </template>
              </div>
            </div>
            <ElEmpty v-else description="暂无切片" :image-size="68" />
          </div>
        </section>

        <section v-else class="management-card">
          <div class="management-card-body">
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
              <div class="knowledge-subhead">
                文档版本
                <ElButton v-if="canEdit" link type="primary" native-type="button" :disabled="versionBusy" @click="createVersion">生成草稿</ElButton>
              </div>
              <div v-if="versions.length" class="knowledge-version-list">
                <div v-for="version in versions" :key="version.docVersionId" class="knowledge-version-row">
                  <span>v{{ version.versionNo }} · {{ version.status }}</span>
                  <ElButton
                    v-if="canPublish && ['DRAFT', 'READY'].includes(version.status)"
                    link
                    type="primary"
                    native-type="button"
                    :disabled="versionBusy"
                    @click="publishVersion(version)"
                  >
                    发布
                  </ElButton>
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
                  <div style="margin-top: 6px">
                    <MarkdownTextViewer :content="hit.content" default-mode="markdown" max-height="220px" :compact="true" />
                  </div>
                </div>
              </div>
              <ElEmpty v-else description="输入问题查看召回证据" :image-size="54" />
            </div>
          </div>
        </section>
      </template>

      <section v-else-if="!loading" class="management-card">
        <ElEmpty description="未找到对应文档" :image-size="72" />
      </section>
    </template>
  </ManagementShell>
</template>

<style scoped>
.doc-edit-meta-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 12px 16px;
}
.knowledge-tabs { display: flex; gap: 8px; border-bottom: 1px solid var(--mp-border); padding-bottom: 10px; }
.knowledge-tab { border: 1px solid var(--mp-border); background: var(--ds-surface, #fff); color: var(--ds-text-body); border-radius: 8px; padding: 7px 14px; font-size: 13px; font-weight: 500; cursor: pointer; }
.knowledge-tab.is-active { border-color: var(--ds-brand, #1677ff); color: var(--ds-brand, #1677ff); background: var(--ds-brand-subtle, #eff6ff); font-weight: 600; }
.knowledge-summary-box { margin-bottom: 12px; padding: 10px 12px; border: 1px solid var(--mp-border); border-radius: 8px; background: var(--ds-surface-subtle, #f8fafc); }
.knowledge-summary-box p { margin: 4px 0 0; font-size: 12.5px; line-height: 1.6; color: var(--ds-text-body); }
.knowledge-overview-meta { display: flex; flex-wrap: wrap; gap: 14px; margin-bottom: 12px; font-size: 12.5px; color: var(--ds-text-muted); }
.knowledge-overview-foot { margin-top: 10px; text-align: right; }
.knowledge-subhead { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; font-size: 13px; font-weight: 600; }
.knowledge-mode-toggle { display: inline-flex; align-items: center; gap: 6px; }
.knowledge-version-panel, .knowledge-retrieve-test { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--mp-border); }
.knowledge-version-list { display: grid; gap: 6px; }
.knowledge-version-row { display: flex; align-items: center; justify-content: space-between; padding: 6px 8px; border: 1px solid var(--mp-border); border-radius: 6px; font-size: 12px; }
.knowledge-retrieve-form { display: flex; gap: 8px; }
.knowledge-retrieve-results { display: grid; gap: 8px; margin-top: 10px; }
.knowledge-retrieve-hit { padding: 9px 10px; border: 1px solid var(--mp-border); border-radius: 6px; }
.knowledge-retrieve-hit-head { display: flex; justify-content: space-between; gap: 8px; font-size: 12px; }
.knowledge-segments { display: grid; gap: 12px; }
.knowledge-segment { border: 1px solid var(--mp-border); border-radius: var(--ds-radius-md); padding: 12px 14px; }
.knowledge-segment-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; font-size: 13px; font-weight: 600; }
.knowledge-segment-foot { display: flex; align-items: center; justify-content: space-between; margin-top: 8px; }
.knowledge-segment-edit-actions { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-top: 10px; flex-wrap: wrap; }
</style>
