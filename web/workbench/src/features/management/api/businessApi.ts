import { apiGet, apiPost, apiPut } from '../../../shared/http/http'
import type { RevisionRequest, TenantScopedQuery } from '../model/business'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeIndexTask, KnowledgeSave, KnowledgeSegment,
  ModelCallOverview, Skill, SkillSave, SkillVersion, VectorStore, VectorStoreSave,
} from '../model/business'

/**
 * 业务配套接口客户端：向量库、知识库、文档与切片、索引任务、技能包与模型调用监控。
 */
const base = '/v2-server/api/v2/agents/management'

const segment = (value: string) => encodeURIComponent(value)
const tenantQuery = (query?: TenantScopedQuery) =>
  query?.tenantId ? `?tenantId=${encodeURIComponent(query.tenantId)}` : ''
const revisionBody = (revision: number): RevisionRequest => ({ revision })

// 向量库
const vectorStorePath = (id: string) => `${base}/vector-stores/${segment(id)}`
export const listVectorStores = (query?: TenantScopedQuery) =>
  apiGet<VectorStore[]>(`${base}/vector-stores${tenantQuery(query)}`)
export const getVectorStore = (id: string) => apiGet<VectorStore>(vectorStorePath(id))
export const createVectorStore = (body: VectorStoreSave) => apiPost<VectorStore>(`${base}/vector-stores`, body)
export const saveVectorStore = (id: string, body: VectorStoreSave) => apiPut<VectorStore>(vectorStorePath(id), body)
export const enableVectorStore = (id: string, revision: number) =>
  apiPost<VectorStore>(`${vectorStorePath(id)}/enable`, revisionBody(revision))
export const disableVectorStore = (id: string, revision: number) =>
  apiPost<VectorStore>(`${vectorStorePath(id)}/disable`, revisionBody(revision))
export const deleteVectorStore = (id: string, revision: number) =>
  apiPost<null>(`${vectorStorePath(id)}/delete`, revisionBody(revision))

// 知识库
const knowledgePath = (id: string) => `${base}/knowledges/${segment(id)}`
export const listKnowledges = (query?: TenantScopedQuery) =>
  apiGet<Knowledge[]>(`${base}/knowledges${tenantQuery(query)}`)
export const getKnowledge = (id: string) => apiGet<Knowledge>(knowledgePath(id))
export const createKnowledge = (body: KnowledgeSave) => apiPost<Knowledge>(`${base}/knowledges`, body)
export const saveKnowledge = (id: string, body: KnowledgeSave) => apiPut<Knowledge>(knowledgePath(id), body)
export const enableKnowledge = (id: string, revision: number) =>
  apiPost<Knowledge>(`${knowledgePath(id)}/enable`, revisionBody(revision))
export const disableKnowledge = (id: string, revision: number) =>
  apiPost<Knowledge>(`${knowledgePath(id)}/disable`, revisionBody(revision))
export const deleteKnowledge = (id: string, revision: number) =>
  apiPost<null>(`${knowledgePath(id)}/delete`, revisionBody(revision))

// 文档节点
const docPath = (id: string) => `${base}/knowledge-docs/${segment(id)}`
export const listKnowledgeDocs = (knowledgeId: string) =>
  apiGet<KnowledgeDoc[]>(`${base}/knowledge-docs?knowledgeId=${encodeURIComponent(knowledgeId)}`)
export const getKnowledgeDoc = (id: string) => apiGet<KnowledgeDoc>(docPath(id))
export const createKnowledgeDoc = (body: KnowledgeDocSave) => apiPost<KnowledgeDoc>(`${base}/knowledge-docs`, body)
export const saveKnowledgeDoc = (id: string, body: KnowledgeDocSave) => apiPut<KnowledgeDoc>(docPath(id), body)
export const enableKnowledgeDoc = (id: string, revision: number) =>
  apiPost<KnowledgeDoc>(`${docPath(id)}/enable`, revisionBody(revision))
export const disableKnowledgeDoc = (id: string, revision: number) =>
  apiPost<KnowledgeDoc>(`${docPath(id)}/disable`, revisionBody(revision))
export const deleteKnowledgeDoc = (id: string, revision: number) =>
  apiPost<null>(`${docPath(id)}/delete`, revisionBody(revision))

// 切片与索引任务
export const listKnowledgeSegments = (docId: string) =>
  apiGet<KnowledgeSegment[]>(`${base}/knowledge-segments?docId=${encodeURIComponent(docId)}`)
export const saveKnowledgeSegment = (id: string, revision: number, content: string) =>
  apiPut<KnowledgeSegment>(`${base}/knowledge-segments/${segment(id)}`, { revision, content })
export const submitKnowledgeIndex = (docId: string, rebuild = false) =>
  apiPost<KnowledgeIndexTask>(`${base}/knowledge-index/submit`, { docId, rebuild })
export const getKnowledgeIndexStatus = (docId: string) =>
  apiGet<KnowledgeIndexTask>(`${base}/knowledge-index/status?docId=${encodeURIComponent(docId)}`)

// 技能包
const skillPath = (id: string) => `${base}/skills/${segment(id)}`
export const listSkills = (query?: TenantScopedQuery) => apiGet<Skill[]>(`${base}/skills${tenantQuery(query)}`)
export const installSkill = (file: File, tags?: string) => {
  const form = new FormData()
  form.append('file', file)
  if (tags) form.append('tags', tags)
  return apiPost<Skill>(`${base}/skills/install`, form)
}
export const getSkill = (id: string) => apiGet<Skill>(skillPath(id))
export const listSkillVersions = (id: string) => apiGet<SkillVersion[]>(`${skillPath(id)}/versions`)
export const saveSkill = (id: string, body: SkillSave) => apiPut<Skill>(skillPath(id), body)
export const enableSkill = (id: string, revision: number) =>
  apiPost<Skill>(`${skillPath(id)}/enable`, revisionBody(revision))
export const disableSkill = (id: string, revision: number) =>
  apiPost<Skill>(`${skillPath(id)}/disable`, revisionBody(revision))
export const deleteSkill = (id: string, revision: number) =>
  apiPost<null>(`${skillPath(id)}/delete`, revisionBody(revision))
export const getSkillDocument = (skillCode: string, path?: string) =>
  apiGet<string>(`${base}/skills/document?skillCode=${encodeURIComponent(skillCode)}${path ? `&path=${encodeURIComponent(path)}` : ''}`)

// 模型调用监控
export const getModelCallOverview = (windowDays?: number) =>
  apiGet<ModelCallOverview>(`${base}/model-call-monitor/overview${windowDays ? `?windowDays=${windowDays}` : ''}`)
