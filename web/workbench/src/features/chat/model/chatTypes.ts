import type { FilePolicy, UiFeature } from '../../../shared/model/filePolicy'

export type ChatStatus = 'RUNNING' | 'COMPLETED' | 'FAILED' | 'WAITING' | 'INTERRUPTED'
export type ActivityKind = 'MODEL' | 'TOOL' | 'CONTEXT' | 'PROGRESS'

export interface ChatActivity {
  id: string
  kind: ActivityKind
  title: string
  status: ChatStatus
  startedAt: number
  finishedAt?: number
}

/** 用户消息携带的附件摘要，与后端 ChatAttachmentVO 保持一致。 */
export interface ChatAttachment {
  fileId: string
  fileName: string
  mimeType?: string | null
  sizeBytes?: number | null
  previewUrl: string
  downloadUrl: string
}

export interface ChatMessage {
  turnId?: string
  inputStatus?: InputStatus
  id: string
  role: 'user' | 'assistant'
  content: string
  status: ChatStatus
  startedAt: number
  finishedAt?: number
  thinkingBlocks?: { modelCallId: string; content: string }[]
  activities: ChatActivity[]
  attachments?: ChatAttachment[]
  error?: string
  /** 本地乐观消息标记：提交尚未被服务端确认，仅用于即时反馈 */
  sending?: boolean
}

/** 原生会话公开状态，和 Java/OpenAPI 枚举保持一致。 */
export type ExecutionStatus = 'IDLE' | 'QUEUED' | ChatStatus
export type InputStatus = 'ACCEPTED' | 'APPLIED' | 'UNAPPLIED'
export type InputDisposition = 'NEW_TURN' | 'STEERING' | 'LEASE_HELD'
/** 分布式 Turn 租约状态，与 Java 枚举及 OpenAPI 保持一致。 */
export type TurnLeaseStatus = 'ACTIVE' | 'RELEASED' | 'EXPIRED' | 'TAKEN_OVER'
export interface ChatReceipt {
  convId: string
  sessionId: string
  interactionId: string
  turnId: string
  inputId: string
  disposition: InputDisposition
  holderInstanceId?: string
  activeTurnId?: string
  suggestSteer?: boolean
}
export interface ConversationInput {
  messageIds: string[]
  id: string
  turnId: string
  content: string
  status: InputStatus
}
export interface SessionMessage {
  id: string
  turnId: string
  role: 'USER' | 'ASSISTANT'
  finishedAt?: number | null
  content: string
  status: ExecutionStatus
  startedAt: number
  activities: { id: string; title: string; status: ExecutionStatus; startedAt: number; finishedAt?: number | null }[]
  thinkingBlocks: { modelCallId: string; content: string }[]
  attachments?: ChatAttachment[]
}
export interface ChatSession {
  interactions?: ChatInteraction[]
  answeredRequestIds?: string[]
  acceptedInputIds?: string[]
  summary?: import('./conv').ConvSummary
  sessionId: string
  cursor: number
  inputCursor: number
  turnId?: string
  runId?: string
  status: ExecutionStatus
  messages: SessionMessage[]
  inputs: ConversationInput[]
}
export interface ChatInteraction {
  requestId: string
  turnId: string
  question: string
  options: string[]
}
/** SSE 帧：首帧 snapshot 为全量快照，其后 delta 只带自上一游标以来的变化。 */
export type ChatFrame = { type: 'snapshot'; data: ChatSession } | { type: 'delta'; data: ChatDelta }
/** 对话增量：messages 为变化的消息整条对象，按 id 合并；interactions 仅在变化时携带全量。 */
export interface ChatDelta {
  cursor: number
  inputCursor: number
  turnId?: string
  runId?: string
  status: ExecutionStatus
  messages: SessionMessage[]
  inputs: ConversationInput[]
  interactions?: ChatInteraction[]
  acceptedInputIds?: string[]
  answeredRequestIds?: string[]
}
export interface ChatAnswer {
  convId: string
  turnId: string
  requestId: string
  answer: string
}
export interface SubmitChatInput {
  convId: string
  interactionId: string
  observedTurnId?: string
  message: string
  /** 本次消息携带的已上传文件业务ID，允许仅发图片不输文字 */
  fileIds?: string[]
}

// 工作台初始化契约，与后端 WorkspaceBootstrapVO 及其子视图保持一致
export interface WorkspaceActiveModel {
  modelId?: string | null
  modelName?: string | null
  supportsImageInput?: boolean
}

export interface WorkspaceFileUpload {
  /** 是否开启文件上传 */
  enabled?: boolean
  /** 允许上传的 MIME 类型列表 */
  accept?: string[]
  /** 企业文件上传策略 */
  policy?: FilePolicy | null
}

export interface WorkspaceBootstrap {
  tenantId?: string
  enterpriseType?: string
  uiFeatures?: UiFeature | null
  activeModel?: WorkspaceActiveModel | null
  fileUpload?: WorkspaceFileUpload | null
}

export const inputStatusDescriptions: Record<InputStatus, string> = {
  ACCEPTED: '已收到，等待应用', APPLIED: '已应用', UNAPPLIED: '尚未应用，执行已结束',
}
