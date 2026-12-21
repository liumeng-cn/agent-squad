import type { ConfigReadiness, ConfigStatus } from './agentConfig'

/**
 * 业务配套模块的前端传输模型：知识库、向量库、技能与模型调用监控。
 * 字段与 v2-server 同名 VO / DTO 及 api/openapi.json 保持一致。
 */

export type VectorStoreProvider = 'PGVECTOR' | 'MILVUS' | 'QDRANT' | 'WEAVIATE' | 'ELASTICSEARCH'
export type KnowledgeDocType = 'FILE' | 'FOLDER' | 'URL' | 'TEXT'
export type KnowledgeIndexStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'
export type KnowledgeIndexStage = 'PARSE' | 'CHUNK' | 'EMBED' | 'PERSIST'
export type KnowledgeIndexTaskStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'CANCELLED'
export type ModelCallType = 'CHAT' | 'EMBEDDING' | 'IMAGE' | 'OCR'
export type ModelCallScene =
  | 'AGENT_CHAT' | 'DATA_ANALYSIS' | 'KNOWLEDGE_INDEX' | 'KNOWLEDGE_RETRIEVE'
  | 'SKILL_INVOKE' | 'MODEL_PROBE' | 'IMAGE_GENERATE' | 'IMAGE_OCR' | 'UNKNOWN'

export interface ChoiceOption<T extends string> { value: T; label: string }

export const VECTOR_STORE_PROVIDER_OPTIONS: ChoiceOption<VectorStoreProvider>[] = [
  { value: 'PGVECTOR', label: 'PostgreSQL PGVector' },
  { value: 'MILVUS', label: 'Milvus' },
  { value: 'QDRANT', label: 'Qdrant' },
  { value: 'WEAVIATE', label: 'Weaviate' },
  { value: 'ELASTICSEARCH', label: 'Elasticsearch' },
]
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
export const callTypeLabels: Record<ModelCallType, string> = {
  CHAT: '对话', EMBEDDING: '向量', IMAGE: '文生图', OCR: '图像识别',
}
export const sceneLabels: Record<ModelCallScene, string> = {
  AGENT_CHAT: 'Agent 对话', DATA_ANALYSIS: '智能问数', KNOWLEDGE_INDEX: '知识库向量化',
  KNOWLEDGE_RETRIEVE: '知识库检索召回', SKILL_INVOKE: '技能调用', MODEL_PROBE: '模型连通性探测',
  IMAGE_GENERATE: '文生图', IMAGE_OCR: '图像识别', UNKNOWN: '未标注',
}

export interface TenantScopedQuery { tenantId?: string }
export interface RevisionRequest { revision: number }

// 向量库
export interface VectorStore {
  vectorStoreId: string
  tenantId: string
  storeCode: string
  storeName: string
  provider: VectorStoreProvider
  providerDesc: string
  host: string
  port: number | null
  usernameMasked: string
  hasPassword: boolean
  databaseName: string
  tableName: string
  dimension: number | null
  configJson: Record<string, unknown> | null
  status: ConfigStatus
  readiness: ConfigReadiness
  revision: number
  createTime: string
  lastUpdateTime: string
}
export interface VectorStoreSave {
  revision?: number
  tenantId?: string
  storeName: string
  provider: VectorStoreProvider
  host?: string
  port?: number | null
  username?: string
  password?: string
  databaseName?: string
  tableName?: string
  dimension?: number | null
  configJson?: Record<string, unknown>
}

// 知识库
export interface Knowledge {
  knowledgeId: string
  tenantId: string
  knowledgeCode: string
  knowledgeName: string
  description: string
  coverUrl: string
  tags: string
  vectorStoreId: string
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
  vectorStoreId?: string
  embeddingModelId?: string
  maxResults?: number
  minScore?: number
}

// 知识库文档与切片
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

// 技能
export interface Skill {
  skillId: string
  tenantId: string
  skillCode: string
  title: string
  description: string
  license: string
  tags: string
  entryFile: string
  packageSize: number
  fileCount: number
  packageFilename: string
  localPath: string
  latestVersionId: string
  latestVersionNo: number | null
  latestReadiness: ConfigReadiness
  enabled: boolean
  revision: number
  createTime: string
  lastUpdateTime: string
}
export interface SkillSave {
  revision?: number
  title: string
  description?: string
  tags?: string
  enabled?: boolean
}
export interface SkillVersion {
  skillVersionId: string
  skillId: string
  versionNo: number
  title: string
  description: string
  entryFile: string
  packageSize: number
  fileCount: number
  readiness: ConfigReadiness
  createTime: string
}

// 模型调用监控
export interface ModelCallMetricCard { label: string; value: string; hint: string; tone: string }
export interface ModelCallTrendPoint { date: string; callCount: number; tokenCount: number }
export interface ModelCallDistributionItem { name: string; callCount: number; tokenCount: number }
export interface ModelCallUsageItem {
  modelId: string
  modelName: string
  provider: string
  callCount: number
  tokenCount: number
  errorCount: number
  avgDuration: number
}
export interface ModelCallRecentItem {
  modelName: string
  provider: string
  callType: string
  scene: string
  status: string
  totalToken: number
  duration: number
  createTime: number
}
export interface ModelCallOverview {
  windowDays: number
  metrics: ModelCallMetricCard[]
  trend: ModelCallTrendPoint[]
  providerDistribution: ModelCallDistributionItem[]
  callTypeDistribution: ModelCallDistributionItem[]
  sceneDistribution: ModelCallDistributionItem[]
  topModels: ModelCallUsageItem[]
  recentCalls: ModelCallRecentItem[]
}
