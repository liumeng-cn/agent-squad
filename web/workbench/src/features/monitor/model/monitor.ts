/**
 * 模型调用监控业务域前端传输模型。
 */
export type ModelCallType = 'CHAT' | 'EMBEDDING' | 'IMAGE' | 'OCR'
export type ModelCallScene =
  | 'AGENT_CHAT' | 'DATA_ANALYSIS' | 'KNOWLEDGE_INDEX' | 'KNOWLEDGE_RETRIEVE'
  | 'SKILL_INVOKE' | 'MODEL_PROBE' | 'IMAGE_GENERATE' | 'IMAGE_OCR' | 'UNKNOWN'

export const callTypeLabels: Record<ModelCallType, string> = {
  CHAT: '对话', EMBEDDING: '向量', IMAGE: '文生图', OCR: '图像识别',
}
export const sceneLabels: Record<ModelCallScene, string> = {
  AGENT_CHAT: 'Agent 对话', DATA_ANALYSIS: '智能问数', KNOWLEDGE_INDEX: '知识库向量化',
  KNOWLEDGE_RETRIEVE: '知识库检索召回', SKILL_INVOKE: '技能调用', MODEL_PROBE: '模型连通性探测',
  IMAGE_GENERATE: '文生图', IMAGE_OCR: '图像识别', UNKNOWN: '未标注',
}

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
