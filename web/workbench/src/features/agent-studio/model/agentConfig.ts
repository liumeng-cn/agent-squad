import type { FilePolicy, UiFeature } from '../../../shared/model/filePolicy'

/**
 * Agent 配置与发布定格的前端传输模型，字段与 api/openapi.json 及 v2-server 保持一致。
 * 规则：每次保存生成新配置版本；仅 Master 可发布并定格完整依赖版本图。
 */
export type ConfigStatus = 'ENABLED' | 'DISABLED'
export type ConfigReadiness = 'READY' | 'INCOMPLETE'
export type AgentPublishState = 'UNPUBLISHED' | 'PUBLISHED' | 'MODIFIED'
export type AgentType = 'MASTER' | 'SUB_AGENT'
export type ToolType = 'BUILTIN' | 'HTTP' | 'MCP'
export type McpTransport = 'STREAMABLE_HTTP' | 'SSE'
export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
export type JsonSchema = Record<string, unknown>

export interface KeyValue { name: string; value: string }
export interface RevisionRequest { revision: number }

/** 列表查询的企业过滤参数，为空表示不限制企业。 */
export interface TenantScopedQuery { tenantId?: string }

// 企业文件上传策略与界面能力，与 v2-server FilePolicyBO / UiFeatureBO 保持一致
export type {
  FileCategory,
  FilePolicy,
  GlobalFileLimit,
  CategoryFilePolicy,
  UiFeature,
} from '../../../shared/model/filePolicy'

export interface PromptSections {
  role: string
  goal: string
  workflow: string
  constraints: string
  outputFormat: string
}

/** 历史配置版本摘要（MCP / Tool / Sub / Master 通用）。 */
export interface VersionSummary {
  versionId: string
  versionNo: number
  readiness: ConfigReadiness
  lastUpdateTime: string
}

/** 下游引用关系，用于停用或删除前保护。 */
export interface ConfigUsage {
  ownerId: string
  ownerCode: string
  ownerName: string
  ownerStatus: ConfigStatus
  versionNo: number
  released: boolean
  active: boolean
}

// 模型
export type ModelProvider = 'LM_STUDIO' | 'OPENAI_COMPATIBLE' | 'DEEPSEEK' | 'DASHSCOPE' | 'OLLAMA' | 'ZHIPU' | 'MOONSHOT'
export type ModelPurpose = 'CHAT' | 'EMBEDDING'
export type PromptMode = 'STRUCTURED' | 'MARKDOWN'

export interface ModelProviderOption { value: ModelProvider; label: string; defaultBaseUrl: string }

/** 与后端 ModelProvider 枚举保持一致的供应商选项与默认接口地址。 */
export const MODEL_PROVIDER_OPTIONS: ModelProviderOption[] = [
  { value: 'LM_STUDIO', label: 'LM Studio', defaultBaseUrl: 'http://127.0.0.1:1234/v1' },
  { value: 'OPENAI_COMPATIBLE', label: 'OpenAI 兼容', defaultBaseUrl: 'https://api.openai.com/v1' },
  { value: 'DEEPSEEK', label: 'DeepSeek', defaultBaseUrl: 'https://api.deepseek.com/v1' },
  { value: 'DASHSCOPE', label: '通义千问 (DashScope)', defaultBaseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1' },
  { value: 'OLLAMA', label: 'Ollama', defaultBaseUrl: 'http://127.0.0.1:11434/v1' },
  { value: 'ZHIPU', label: '智谱 GLM', defaultBaseUrl: 'https://open.bigmodel.cn/api/paas/v4' },
  { value: 'MOONSHOT', label: '月之暗面 (Kimi)', defaultBaseUrl: 'https://api.moonshot.cn/v1' },
]

/** 模型能力声明，与后端 ModelCapabilitiesBO 保持一致。 */
export interface ModelCapabilities {
  supportsImageInput: boolean
}

/** 模型多模态调用参数，与后端 ModelMultimodalParamsBO 保持一致。 */
export interface ModelMultimodalParams {
  /** 单次调用最多图片数 */
  maxImagesPerCall: number
  /** 图片最大宽度像素，超出按比例压缩 */
  maxImageWidth: number
  /** 图片最大高度像素，超出按比例压缩 */
  maxImageHeight: number
  /** 图片压缩质量，取值 0 到 1 */
  imageCompressionQuality: number
  /** 压缩后的首选图片格式，后端仅识别 jpeg / png */
  preferredImageFormat: string
}

export interface ModelSavePayload {
  revision?: number
  tenantId?: number | null
  modelName: string
  modelPurpose?: ModelPurpose
  description: string
  provider: ModelProvider
  baseUrl: string
  modelIdentifier: string
  apiKey?: string | null
  temperature: number | null
  maxTokens: number | null
  timeoutSeconds: number
  enableThinking: boolean
  /** 是否显式声明支持图片输入 */
  supportsImageInput: boolean
  /** 模型能力声明，为空使用平台默认 */
  capabilitiesJson?: ModelCapabilities | null
  /** 多模态调用参数，为空使用平台默认 */
  multimodalParamsJson?: ModelMultimodalParams | null
}
export interface ModelProbePayload {
  modelId?: string | null
  provider: ModelProvider
  baseUrl: string
  modelIdentifier: string
  apiKey?: string | null
  timeoutSeconds: number
}
export interface ModelProbeResult {
  success: boolean
  durationMs: number
  message: string
  replyPreview: string | null
}
export interface ModelConfigItem {
  /** 所属企业（仅跨企业管理视角返回） */
  tenantId?: string
  modelId: string
  modelCode: string
  modelName: string
  modelPurpose?: ModelPurpose
  description: string
  provider: ModelProvider
  providerDesc: string
  baseUrl: string
  modelIdentifier: string
  apiKeyMasked: string | null
  hasApiKey: boolean
  temperature: number | null
  maxTokens: number | null
  timeoutSeconds: number
  enableThinking: boolean
  /** 是否显式声明支持图片输入 */
  supportsImageInput: boolean
  /** 模型能力声明 */
  capabilitiesJson?: ModelCapabilities | null
  /** 多模态调用参数 */
  multimodalParamsJson?: ModelMultimodalParams | null
  isDefault: boolean
  status: ConfigStatus
  readiness: ConfigReadiness
  revision: number
  createTime: string
  lastUpdateTime: string
  usageCount: number
}
export interface ModelOption {
  modelId: string
  tenantId?: string
  modelCode: string
  modelName: string
  modelPurpose?: ModelPurpose
  provider: ModelProvider
  providerDesc: string
  modelIdentifier: string
  isDefault: boolean
  supportsImageInput?: boolean
}
export interface KnowledgeOption {
  knowledgeId: string
  tenantId?: string
  knowledgeCode: string
  knowledgeName: string
  description: string
  revision: number
}
export interface SkillOption {
  skillId: string
  tenantId?: string
  skillCode: string
  packageName?: string
  title: string
  description: string
  revision: number
}

// 企业配置

/** 企业类型软标签预设。 */
export interface EnterpriseTypeOption { value: string; label: string; description: string }

export const ENTERPRISE_TYPE_OPTIONS: EnterpriseTypeOption[] = [
  { value: 'ASSISTANT', label: '助手 ASSISTANT', description: '面向员工的通用智能助手，覆盖问答、写作与流程协助。' },
  { value: 'CUSTOMER_SERVICE', label: '客服 CUSTOMER_SERVICE', description: '面向客服坐席场景，强调话术规范与知识库应答。' },
  { value: 'INTERNAL_OPS', label: '运营 INTERNAL_OPS', description: '面向内部运营场景，强调数据分析与流程执行。' },
]

/** 企业飞书知识库集成配置，与后端 FeishuConfigBO 保持一致。 */
export interface TenantFeishuConfig {
  enabled: boolean
  baseUrl?: string
  appId?: string
  appSecret?: string
  hasAppSecret?: boolean
  appSecretMasked?: string
}

/** 企业配置视图，与后端 TenantConfigVO 保持一致。 */
export interface TenantConfig {
  /** 所属企业业务ID */
  tenantId?: string
  /** 企业类型软标签 */
  enterpriseType: string
  /** 是否开启文件上传能力 */
  fileUploadEnabled: boolean
  /** 文件上传策略 */
  filePolicyJson?: FilePolicy | null
  /** 前端界面能力配置 */
  uiFeatureJson?: UiFeature | null
  /** 企业飞书集成配置（密钥已脱敏） */
  feishuConfigJson?: TenantFeishuConfig | null
  /** 文件保留天数，0 表示不自动清理 */
  fileRetentionDays: number
  /** 编辑乐观锁修订号 */
  revision: number
  createTime?: string
  lastUpdateTime?: string
}

/** 企业配置保存请求，与后端 TenantConfigSaveDTO 保持一致。 */
export interface TenantConfigSave {
  /** 预期修订号，首次保存时为 0 */
  revision: number
  /** 归属企业业务ID，仅平台超管可指定，为空归属当前企业 */
  tenantId?: number | null
  /** 企业类型软标签 */
  enterpriseType: string
  /** 是否开启文件上传能力 */
  fileUploadEnabled: boolean
  /** 文件上传策略，为空使用平台默认策略 */
  filePolicyJson?: FilePolicy | null
  /** 前端界面能力配置，为空使用平台默认 */
  uiFeatureJson?: UiFeature | null
  /** 企业飞书集成配置 */
  feishuConfigJson?: TenantFeishuConfig | null
  /** 文件保留天数，0 表示不自动清理 */
  fileRetentionDays: number
}

// MCP
export interface McpServerSave {
  revision?: number
  serverName: string
  description: string
  transportType: McpTransport
  endpoint: string
  credentialRef: string | null
  headers: KeyValue[]
  timeoutMs: number
}
export interface McpServerProbe {
  transportType: McpTransport
  endpoint: string
  credentialRef: string | null
  headers: KeyValue[]
  timeoutMs: number
}
export interface McpServer {
  /** 所属企业（仅跨企业管理视角返回） */
  tenantId?: string
  mcpServerId: string
  serverCode: string
  serverName: string
  description: string
  status: ConfigStatus
  revision: number
  latestVersionId: string | null
  latestVersionNo: number
  latestReadiness: ConfigReadiness
  transportType: McpTransport | null
  endpoint: string
  usageCount: number
  lastUpdateTime: string
}
export interface McpServerVersion {
  mcpServerVersionId: string
  mcpServerId: string
  versionNo: number
  readiness: ConfigReadiness
  transportType: McpTransport | null
  endpoint: string
  credentialRef: string | null
  headers: KeyValue[]
  timeoutMs: number
  lastUpdateTime: string
}
export interface McpServerDetail {
  server: McpServer
  latestVersion: McpServerVersion | null
  versions: VersionSummary[]
  usages: ConfigUsage[]
}
export interface McpRemoteTool { name: string; title: string | null; description: string; inputSchema: JsonSchema; readOnly: boolean }
export interface McpProbe { durationMs: number; tools: McpRemoteTool[] }
export interface McpServerOption {
  mcpServerId: string
  serverCode: string
  serverName: string
  description: string
  latestVersionId: string
  latestVersionNo: number
  transportType: McpTransport
  endpoint: string
}

// 工具
export interface HttpToolSpec {
  method: HttpMethod
  url: string
  headers: KeyValue[]
  bodyTemplate: string | null
  credentialRef: string | null
  timeoutMs: number
  resultPointer: string | null
}
export interface ToolSave {
  revision?: number
  tenantId?: number | null
  toolName: string
  displayAlias: string
  toolType?: ToolType
  exposedName: string
  description: string
  inputSchema: JsonSchema
  readOnly: boolean
  implementationKey: string | null
  mcpServerId: string | null
  remoteToolName: string | null
  httpSpec: HttpToolSpec | null
}
export interface Tool {
  /** 所属企业（仅跨企业管理视角返回） */
  tenantId?: string
  toolId: string
  toolCode: string
  toolName: string
  displayAlias: string
  toolType: ToolType
  status: ConfigStatus
  revision: number
  latestVersionId: string | null
  latestVersionNo: number
  latestReadiness: ConfigReadiness
  exposedName: string
  description: string
  readOnly: boolean
  usageCount: number
  lastUpdateTime: string
}
export interface ToolVersion {
  toolVersionId: string
  toolId: string
  toolType: ToolType
  versionNo: number
  readiness: ConfigReadiness
  exposedName: string
  description: string
  inputSchema: JsonSchema
  readOnly: boolean
  implementationKey: string | null
  mcpServerId: string | null
  mcpServerName: string | null
  remoteToolName: string | null
  httpSpec: HttpToolSpec | null
  lastUpdateTime: string
}
export interface ToolDetail {
  tool: Tool
  latestVersion: ToolVersion | null
  versions: VersionSummary[]
  usages: ConfigUsage[]
}
export interface ToolTestRunRequest {
  toolType: ToolType
  definition: ToolSave
  arguments: Record<string, unknown>
}
export interface ToolTestRun { success: boolean; durationMs: number; request: string; output: string }
export interface BuiltinToolOption { implementationKey: string; exposedName: string; description: string; inputSchema: JsonSchema; readOnly: boolean }
export interface ToolOption {
  toolId: string
  tenantId?: string
  toolCode: string
  toolName: string
  displayAlias: string
  toolType: ToolType
  latestVersionId: string
  latestVersionNo: number
  exposedName: string
  description: string
  readOnly: boolean
}

// Agent 与 Master 发布定格
export interface AgentDelegationDraft {
  subagentId: string
  delegationName: string
  delegationDescription: string
  displayAlias: string
}
export interface AgentSave {
  revision?: number
  agentName: string
  displayAlias: string
  agentType?: AgentType
  description: string
  promptSections: PromptSections
  maxIters: number | null
  modelId?: string | null
  toolIds: string[]
  skillIds?: string[]
  knowledgeIds?: string[]
  subagents: AgentDelegationDraft[]
}
export interface Agent {
  /** 所属企业（仅跨企业管理视角返回） */
  tenantId?: string
  agentId: string
  agentCode: string
  agentName: string
  displayAlias: string
  agentType: AgentType
  status: ConfigStatus
  revision: number
  latestVersionId: string | null
  latestVersionNo: number
  latestReadiness: ConfigReadiness
  description: string
  currentReleaseId: string | null
  currentReleaseNo: number | null
  currentReleaseAt: string | null
  publishState: AgentPublishState | null
  /** 是否为本公司当前生效配置（仅 Master 有意义） */
  activeForTenant?: boolean
  toolCount: number
  subagentCount: number
  usageCount: number
  lastUpdateTime: string
}
export interface AgentToolBinding {
  toolId: string
  toolCode: string
  toolName: string
  displayAlias: string
  toolType: ToolType
  toolStatus: ConfigStatus
  toolVersionId: string
  versionNo: number
  readiness: ConfigReadiness
  exposedName: string
  description: string
  readOnly: boolean
  mcpServerId: string | null
  mcpServerName: string | null
  usable: boolean
  unusableReason: string | null
}
export interface AgentDelegation {
  subagentId: string
  subagentCode: string
  subagentName: string
  subagentDisplayAlias: string
  subagentStatus: ConfigStatus
  subagentVersionId: string
  versionNo: number
  readiness: ConfigReadiness
  delegationName: string
  delegationDescription: string | null
  displayAlias: string
  subagentDescription: string
  toolCount: number
  usable: boolean
  unusableReason: string | null
}
export interface AgentSkillBinding {
  skillId: string
  skillCode: string
  title: string
  description: string
  versionNo: number | null
  usable: boolean
  unusableReason: string | null
}
export interface AgentKnowledgeBinding {
  knowledgeId: string
  knowledgeCode: string
  knowledgeName: string
  status: ConfigStatus
  readiness: ConfigReadiness
  maxResults: number
  usable: boolean
  unusableReason: string | null
}
export interface AgentVersion {
  agentVersionId: string
  agentId: string
  versionNo: number
  readiness: ConfigReadiness
  description: string
  promptMode?: PromptMode
  promptSections: PromptSections
  systemPrompt: string
  maxIters: number | null
  modelId?: string | null
  modelName?: string | null
  lastUpdateTime: string
  tools: AgentToolBinding[]
  skills?: AgentSkillBinding[]
  knowledges?: AgentKnowledgeBinding[]
  subagents: AgentDelegation[]
}
export interface AgentReleaseSummary {
  releaseId: string
  releaseNo: number
  masterVersionId: string
  masterVersionNo: number
  masterName: string
  masterDisplayAlias: string
  dependencyDigest: string
  publishedAt: string
  current: boolean
}
export interface AgentDetail {
  agent: Agent
  latestVersion: AgentVersion | null
  versions: VersionSummary[]
  releases: AgentReleaseSummary[]
  usages: ConfigUsage[]
}
export interface AgentReleaseBindings {
  toolIds: string[]
  skillIds: string[]
  knowledgeIds: string[]
}
export interface AgentReleaseSubagentDraft {
  subagentId: string
  subagentRevision?: number
  delegation: AgentDelegationDraft
  bindings: AgentReleaseBindings
}
export interface AgentReleaseDraft {
  masterRevision: number
  masterBindings: AgentReleaseBindings
  subagents: AgentReleaseSubagentDraft[]
}
export interface AgentReleaseWorkspace {
  master: AgentDetail
  subagents: AgentDetail[]
}
export interface SubagentOption {
  agentId: string
  tenantId?: string
  agentCode: string
  agentName: string
  displayAlias: string
  latestVersionId: string
  latestVersionNo: number
  description: string
  toolCount: number
}
export interface AgentPublishDependency {
  resourceKind: 'MASTER' | 'SUB_AGENT' | 'TOOL' | 'MCP' | 'KNOWLEDGE' | 'SKILL'
  resourceId: string
  resourceName: string
  versionNo: number | null
  displayAlias: string
  scope: string
}
export interface AgentPublishPreview {
  agentId: string
  agentName: string
  revision: number
  masterVersionNo: number | null
  currentReleaseNo: number | null
  dependencyDigest: string
  publishable: boolean
  errors: string[]
  dependencies: AgentPublishDependency[]
}
export interface AgentPublishRequest {
  revision: number
  dependencyDigest: string
  publishOperationId: string
}
export interface AgentReleaseDetail {
  releaseId: string
  releaseNo: number
  masterAgentId: string
  masterName: string
  masterDisplayAlias: string
  masterVersionId: string
  masterVersionNo: number
  description: string
  promptMode?: PromptMode
  promptSections: PromptSections
  systemPrompt: string
  maxIters: number | null
  modelId?: string | null
  modelName?: string | null
  dependencyDigest: string
  publishedAt: string
  current: boolean
  tools: AgentToolBinding[]
  skills?: AgentSkillBinding[]
  knowledges?: AgentKnowledgeBinding[]
  subagents: AgentDelegation[]
}
export interface AgentReleaseSubagentDetail {
  releaseId: string
  releaseNo: number
  publishedAt: string
  subagentId: string
  subagentCode: string
  subagentName: string
  displayAlias: string
  delegationName: string
  delegationDescription: string | null
  subagentVersionId: string
  versionNo: number
  description: string
  promptSections: PromptSections
  systemPrompt: string
  maxIters: number | null
  tools: AgentToolBinding[]
}
export interface AgentReleaseToolDetail {
  releaseId: string
  releaseNo: number
  publishedAt: string
  toolId: string
  toolName: string
  displayAlias: string
  toolVersion: ToolVersion
  mcpVersion: McpServerVersion | null
  mcpServerName: string | null
}
