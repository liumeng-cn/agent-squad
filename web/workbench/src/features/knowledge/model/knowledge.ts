import type { ConfigReadiness, ConfigStatus } from '../../agent-studio/model/agentConfig'
import type { ChoiceOption } from '../../../layouts/management/model/common'

/**
 * 知识库业务域前端传输模型：知识库、文档节点、切片与索引任务。
 */
export type KnowledgeDocType = 'FILE' | 'FOLDER' | 'URL' | 'TEXT'
export type KnowledgeIndexStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'
export type KnowledgeIndexStage = 'PARSE' | 'CHUNK' | 'EMBED' | 'PERSIST'
export type KnowledgeIndexTaskStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'CANCELLED'

export const KNOWLEDGE_DOC_TYPES: ChoiceOption<KnowledgeDocType>[] = [
  { value: 'FOLDER', label: '目录' },
  { value: 'TEXT', label: '文本' },
  { value: 'URL', label: '链接' },
  { value: 'FILE', label: '文件' },
]
export const indexStatusLabels: Record<KnowledgeIndexStatus, string> = {
  PENDING: '待处理', RUNNING: '处理中', SUCCESS: '成功', FAILED: '失败',
}
export const taskStatusLabels: Record<KnowledgeIndexTaskStatus, string> = {
  PENDING: '待处理', RUNNING: '处理中', SUCCESS: '成功', FAILED: '失败', CANCELLED: '已取消',
}
export const indexStageLabels: Record<KnowledgeIndexStage, string> = {
  PARSE: '解析', CHUNK: '分段', EMBED: '向量化', PERSIST: '落库',
}
export const docTypeLabels: Record<KnowledgeDocType, string> = {
  FILE: '文件', FOLDER: '目录', URL: '链接', TEXT: '文本',
}

export interface Knowledge {
  knowledgeId: string
  tenantId: string
  knowledgeCode: string
  knowledgeName: string
  description: string
  coverUrl: string
  tags: string
  embeddingModelId: string
  maxResults: number
  minScore: number
  status: ConfigStatus
  readiness: ConfigReadiness
  revision: number
  docCount: number
  segmentCount: number
  createTime: string
  lastUpdateTime: string
}

export interface KnowledgeSave {
  revision?: number
  tenantId?: string
  knowledgeName: string
  description?: string
  coverUrl?: string
  tags?: string
  embeddingModelId?: string
  maxResults?: number
  minScore?: number
}

export interface KnowledgeDoc {
  docId: string
  knowledgeId: string
  parentId: string
  name: string
  docType: KnowledgeDocType
  extension: string
  storageKey: string
  sourceUrl: string
  content?: string
  sizeBytes: number
  enabled: boolean
  indexingStatus: KnowledgeIndexStatus
  embedStatus: KnowledgeIndexStatus
  embedError: string
  embedStartTime: string | null
  embedEndTime: string | null
  ingestionConfig: Record<string, unknown> | null
  revision: number
  createTime: string
  lastUpdateTime: string
  children?: KnowledgeDoc[]
}

export interface KnowledgeDocSave {
  revision?: number
  knowledgeId: string
  parentId?: string
  name: string
  docType: KnowledgeDocType
  sourceUrl?: string
  content?: string
  ingestionConfig?: Record<string, unknown>
}

export interface KnowledgeSegment {
  segmentId: string
  docId: string
  knowledgeId: string
  indexHash: string
  name: string
  positionNo: number
  content: string
  status: KnowledgeIndexStatus
  enabled: boolean
  revision: number
  createTime: string
}

export interface KnowledgeIndexTask {
  taskId: string
  docId: string
  knowledgeId: string
  status: KnowledgeIndexTaskStatus
  stage: KnowledgeIndexStage
  retryCount: number
  errorMessage: string
  startedAt: string | null
  finishedAt: string | null
  segmentCount: number
}

export interface KnowledgeRetrieveHit {
  segmentId: string
  docId: string
  knowledgeId: string
  name: string
  content: string
  score: number
}

export interface KnowledgeDocVersion {
  docVersionId: string
  docId: string
  versionNo: number
  sourceFingerprint: string
  status: string
  errorMessage: string
  createTime: string
  lastUpdateTime: string
}

export type KnowledgeSourceScopeType = 'SINGLE' | 'SUBTREE' | 'SUBTREE_DEPTH' | 'SPACE'
export type KnowledgeSourceAuthMode = 'BOT' | 'USER'
export type KnowledgeSourceTaskStatus = 'PENDING' | 'RUNNING' | 'PARTIAL_SUCCESS' | 'SUCCESS' | 'FAILED' | 'CANCELLED'
export type KnowledgeSourceTaskStage = 'CONNECT' | 'DISCOVER' | 'FETCH' | 'PARSE' | 'INDEX' | 'DONE'
export type KnowledgeSourceItemStatus = 'DISCOVERED' | 'INDEXED' | 'SKIPPED' | 'FAILED' | 'OUT_OF_SCOPE' | 'ACCESS_LOST'

export const sourceScopeLabels: Record<KnowledgeSourceScopeType, string> = {
  SINGLE: '仅当前页',
  SUBTREE: '当前页及全部子页',
  SUBTREE_DEPTH: '指定深度子树',
  SPACE: '整个知识空间',
}

export const sourceTaskTypeLabels: Record<string, string> = {
  DISCOVER: '发现并导入',
  SYNC: '增量同步',
  REPARSE: '失败重试',
  REINDEX: '重建索引',
}

export const sourceTaskStatusLabels: Record<KnowledgeSourceTaskStatus, string> = {
  PENDING: '待处理',
  RUNNING: '运行中',
  PARTIAL_SUCCESS: '部分成功',
  SUCCESS: '成功',
  FAILED: '失败',
  CANCELLED: '已取消',
}

export const sourceTaskStageLabels: Record<KnowledgeSourceTaskStage, string> = {
  CONNECT: '连接校验',
  DISCOVER: '目录发现',
  FETCH: '读取内容',
  PARSE: '解析转换',
  INDEX: '提交索引',
  DONE: '已完成',
}

export const sourceItemStatusLabels: Record<KnowledgeSourceItemStatus, string> = {
  DISCOVERED: '已发现',
  INDEXED: '已入库',
  SKIPPED: '未变更跳过',
  FAILED: '处理失败',
  OUT_OF_SCOPE: '移出范围',
  ACCESS_LOST: '权限失效',
}

export interface KnowledgeSourceResolve {
  readable: boolean
  authMode: KnowledgeSourceAuthMode
  scopeType: KnowledgeSourceScopeType
  spaceId: string
  nodeToken: string
  objToken: string
  objType: string
  title: string
  sourceUrl: string
  availableScopes: KnowledgeSourceScopeType[]
  permissionHint: string
}

export interface KnowledgeSourceCreate {
  knowledgeId: string
  url: string
  sourceName?: string
  scopeType: KnowledgeSourceScopeType
  maxDepth?: number
  authMode: KnowledgeSourceAuthMode
  userAccessToken?: string
  autoPublish?: boolean
  aiEnrich?: boolean
}

export interface KnowledgeSource {
  sourceId: string
  knowledgeId: string
  sourceType: string
  sourceName: string
  scopeType: KnowledgeSourceScopeType
  authMode: KnowledgeSourceAuthMode
  status: string
  rootLocator: Record<string, unknown>
  createTime: string
  lastUpdateTime: string
}

export interface KnowledgeSourceTask {
  taskId: string
  sourceId: string
  sourceName: string
  scopeType: KnowledgeSourceScopeType
  taskType: string
  status: KnowledgeSourceTaskStatus
  stage: KnowledgeSourceTaskStage
  totalCount: number
  successCount: number
  failedCount: number
  errorMessage: string
  retryCount: number
  startedAt: string | null
  finishedAt: string | null
  createTime: string
  lastUpdateTime: string
}

export interface KnowledgeSourceItem {
  itemId: string
  sourceId: string
  docId: string
  parentItemId: string
  sourceObjectId: string
  sourceObjectType: string
  sourceUrl: string
  title: string
  contentType: string
  localStatus: KnowledgeSourceItemStatus
  lastError: string
  createTime: string
  lastUpdateTime: string
}

export interface KnowledgeSourceTaskDetail {
  task: KnowledgeSourceTask
  source: KnowledgeSource
  items: KnowledgeSourceItem[]
}
