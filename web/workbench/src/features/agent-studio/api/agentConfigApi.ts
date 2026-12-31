import { apiGet, apiPost, apiPut } from '../../../shared/http/http'
import type {
  Agent,
  AgentDetail,
  AgentPublishPreview,
  AgentPublishRequest,
  AgentReleaseDetail,
  AgentReleaseDraft,
  AgentReleaseWorkspace,
  AgentReleaseSubagentDetail,
  AgentReleaseToolDetail,
  AgentSave,
  BuiltinToolOption,
  KnowledgeOption,
  McpProbe,
  McpRemoteTool,
  McpServer,
  McpServerDetail,
  McpServerOption,
  McpServerProbe,
  McpServerSave,
  ModelConfigItem,
  ModelOption,
  ModelProbePayload,
  ModelProbeResult,
  ModelPurpose,
  ModelSavePayload,
  SkillOption,
  SubagentOption,
  TenantConfig,
  TenantConfigSave,
  TenantScopedQuery,
  Tool,
  ToolDetail,
  ToolOption,
  ToolSave,
  ToolTestRun,
  ToolTestRunRequest,
} from '../model/agentConfig'

/**
 * Agent 配置与 Master 发布定格接口客户端。
 */
const base = '/admin'

const segment = (value: string) => encodeURIComponent(value)
const modelPath = (modelId: string) => `${base}/models/${segment(modelId)}`
const mcpServerPath = (mcpServerId: string) => `${base}/mcp-servers/${segment(mcpServerId)}`
const toolPath = (toolId: string) => `${base}/tools/${segment(toolId)}`
const agentPath = (agentId: string) => `${base}/agents/${segment(agentId)}`
const tenantQuery = (query?: TenantScopedQuery) =>
  query?.tenantId ? `?tenantId=${encodeURIComponent(query.tenantId)}` : ''

// 模型
export const listModels = (query?: TenantScopedQuery) => apiGet<ModelConfigItem[]>(`${base}/models${tenantQuery(query)}`)
export const getModel = (modelId: string) => apiGet<ModelConfigItem>(modelPath(modelId))
export const createModel = (body: ModelSavePayload) => apiPost<ModelConfigItem>(`${base}/models`, body)
export const saveModel = (modelId: string, body: ModelSavePayload) => apiPost<ModelConfigItem>(modelPath(modelId), body)
export const enableModel = (modelId: string, revision: number) =>
  apiPost<ModelConfigItem>(`${modelPath(modelId)}/enable`, { revision })
export const disableModel = (modelId: string, revision: number) =>
  apiPost<ModelConfigItem>(`${modelPath(modelId)}/disable`, { revision })
export const deleteModel = (modelId: string, revision: number) =>
  apiPost<null>(`${modelPath(modelId)}/delete`, { revision })
export const setDefaultModel = (modelId: string, revision: number) =>
  apiPost<ModelConfigItem>(`${modelPath(modelId)}/set-default`, { revision })
export const probeModel = (body: ModelProbePayload) => apiPost<ModelProbeResult>(`${base}/models/probe`, body)
export const listAgentModelOptions = (tenantId?: string, purpose?: ModelPurpose) => {
  const params = new URLSearchParams()
  if (tenantId) params.set('tenantId', tenantId)
  if (purpose) params.set('purpose', purpose)
  const qs = params.toString()
  return apiGet<ModelOption[]>(`${base}/agents/model-options${qs ? `?${qs}` : ''}`)
}
export const listAgentKnowledgeOptions = (tenantId?: string) =>
  apiGet<KnowledgeOption[]>(`${base}/agents/knowledge-options${tenantQuery({ tenantId })}`)
export const listAgentSkillOptions = (tenantId?: string) =>
  apiGet<SkillOption[]>(`${base}/agents/skill-options${tenantQuery({ tenantId })}`)

// 企业配置
const tenantConfigPath = `${base}/tenant-configs`
export const getTenantConfig = (tenantId?: string) =>
  apiGet<TenantConfig>(tenantId ? `${tenantConfigPath}?tenantId=${encodeURIComponent(tenantId)}` : tenantConfigPath)
export const saveTenantConfig = (body: TenantConfigSave) => apiPost<TenantConfig>(tenantConfigPath, body)

// MCP
export const listMcpServers = (query?: TenantScopedQuery) => apiGet<McpServer[]>(`${base}/mcp-servers${tenantQuery(query)}`)
export const createMcpServer = (body: McpServerSave) => apiPost<McpServerDetail>(`${base}/mcp-servers`, body)
export const saveMcpServer = (mcpServerId: string, body: McpServerSave) =>
  apiPost<McpServerDetail>(mcpServerPath(mcpServerId), body)
export const probeMcpServer = (body: McpServerProbe) => apiPost<McpProbe>(`${base}/mcp-servers/probe`, body)
export const listMcpCredentialOptions = () => apiGet<string[]>(`${base}/mcp-servers/credential-options`)
export const getMcpServer = (mcpServerId: string) => apiGet<McpServerDetail>(mcpServerPath(mcpServerId))
export const enableMcpServer = (mcpServerId: string, revision: number) =>
  apiPost<McpServer>(`${mcpServerPath(mcpServerId)}/enable`, { revision })
export const disableMcpServer = (mcpServerId: string, revision: number) =>
  apiPost<McpServer>(`${mcpServerPath(mcpServerId)}/disable`, { revision })
export const deleteMcpServer = (mcpServerId: string, revision: number) =>
  apiPost<null>(`${mcpServerPath(mcpServerId)}/delete`, { revision })

// 工具
export const listTools = (query?: TenantScopedQuery) => apiGet<Tool[]>(`${base}/tools${tenantQuery(query)}`)
export const createTool = (body: ToolSave) => apiPost<ToolDetail>(`${base}/tools`, body)
export const saveTool = (toolId: string, body: ToolSave) => apiPost<ToolDetail>(toolPath(toolId), body)
export const testRunTool = (body: ToolTestRunRequest) => apiPost<ToolTestRun>(`${base}/tools/test-run`, body)
export const listBuiltinToolOptions = () => apiGet<BuiltinToolOption[]>(`${base}/tools/builtin-options`)
export const listMcpServerOptions = () => apiGet<McpServerOption[]>(`${base}/tools/mcp-options`)
export const listRemoteTools = (mcpServerId: string) =>
  apiGet<McpRemoteTool[]>(`${base}/tools/mcp-options/${segment(mcpServerId)}/remote-tools`)
export const listToolCredentialOptions = () => apiGet<string[]>(`${base}/tools/credential-options`)
export const getTool = (toolId: string) => apiGet<ToolDetail>(toolPath(toolId))
export const enableTool = (toolId: string, revision: number) => apiPost<Tool>(`${toolPath(toolId)}/enable`, { revision })
export const disableTool = (toolId: string, revision: number) => apiPost<Tool>(`${toolPath(toolId)}/disable`, { revision })
export const deleteTool = (toolId: string, revision: number) => apiPost<null>(`${toolPath(toolId)}/delete`, { revision })

// Agent 与 Master 发布
export const listAgents = (query?: TenantScopedQuery) => apiGet<Agent[]>(`${base}/agents${tenantQuery(query)}`)
export const createAgent = (body: AgentSave) => apiPost<AgentDetail>(`${base}/agents`, body)
export const saveAgent = (agentId: string, body: AgentSave) => apiPost<AgentDetail>(agentPath(agentId), body)
export const listAgentToolOptions = (tenantId?: string) =>
  apiGet<ToolOption[]>(`${base}/agents/tool-options${tenantQuery({ tenantId })}`)
export const listSubagentOptions = (tenantId?: string) =>
  apiGet<SubagentOption[]>(`${base}/agents/subagent-options${tenantQuery({ tenantId })}`)
export const getAgent = (agentId: string) => apiGet<AgentDetail>(agentPath(agentId))
export const getAgentWorkspace = (agentId: string) => apiGet<AgentDetail>(`${agentPath(agentId)}/workspace`)
export const getAgentReleaseWorkspace = (agentId: string) => apiGet<AgentReleaseWorkspace>(`${agentPath(agentId)}/release-workspace`)
export const saveAgentReleaseDraft = (agentId: string, body: AgentReleaseDraft) =>
  apiPut<AgentReleaseWorkspace>(`${agentPath(agentId)}/release-draft`, body)
export const enableAgent = (agentId: string, revision: number) => apiPost<Agent>(`${agentPath(agentId)}/enable`, { revision })
export const disableAgent = (agentId: string, revision: number) => apiPost<Agent>(`${agentPath(agentId)}/disable`, { revision })
export const deleteAgent = (agentId: string, revision: number) => apiPost<null>(`${agentPath(agentId)}/delete`, { revision })
export const previewPublishAgent = (agentId: string) =>
  apiGet<AgentPublishPreview>(`${agentPath(agentId)}/publish-preview`)
export const publishAgent = (agentId: string, body: AgentPublishRequest) =>
  apiPost<Agent>(`${agentPath(agentId)}/publish`, body)
export const activateAgentRelease = (agentId: string, releaseId: string, revision: number) =>
  apiPost<Agent>(`${agentPath(agentId)}/releases/${segment(releaseId)}/activate`, { revision })
export const deactivateAgent = (agentId: string, revision: number) =>
  apiPost<Agent>(`${agentPath(agentId)}/deactivate`, { revision })
export const getAgentRelease = (agentId: string, releaseId: string) =>
  apiGet<AgentReleaseDetail>(`${agentPath(agentId)}/releases/${segment(releaseId)}`)
export const getAgentReleaseSubagent = (agentId: string, releaseId: string, subagentId: string) =>
  apiGet<AgentReleaseSubagentDetail>(`${agentPath(agentId)}/releases/${segment(releaseId)}/subagents/${segment(subagentId)}`)
export const getAgentReleaseTool = (agentId: string, releaseId: string, toolId: string) =>
  apiGet<AgentReleaseToolDetail>(`${agentPath(agentId)}/releases/${segment(releaseId)}/tools/${segment(toolId)}`)
