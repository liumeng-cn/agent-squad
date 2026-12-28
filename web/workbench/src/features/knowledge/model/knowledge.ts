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
