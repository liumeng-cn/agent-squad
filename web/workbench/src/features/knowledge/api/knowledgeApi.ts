import { apiGet, apiPost, apiPut } from '../../../shared/http/http'
import type { RevisionRequest, TenantScopedQuery } from '../../../layouts/management/model/common'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeIndexTask, KnowledgeSave, KnowledgeSegment,
} from '../model/knowledge'

/**
 * 知识库接口客户端：知识库、文档节点、切片与索引任务。
 */
const base = '/v2-server/api/v2/agents/management'
const segment = (value: string) => encodeURIComponent(value)
const tenantQuery = (query?: TenantScopedQuery) =>
  query?.tenantId ? `?tenantId=${encodeURIComponent(query.tenantId)}` : ''
const revisionBody = (revision: number): RevisionRequest => ({ revision })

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

export const listKnowledgeSegments = (docId: string) =>
  apiGet<KnowledgeSegment[]>(`${base}/knowledge-segments?docId=${encodeURIComponent(docId)}`)
export const saveKnowledgeSegment = (id: string, revision: number, content: string) =>
  apiPut<KnowledgeSegment>(`${base}/knowledge-segments/${segment(id)}`, { revision, content })
export const submitKnowledgeIndex = (docId: string, rebuild = false) =>
  apiPost<KnowledgeIndexTask>(`${base}/knowledge-index/submit`, { docId, rebuild })
export const getKnowledgeIndexStatus = (docId: string) =>
  apiGet<KnowledgeIndexTask>(`${base}/knowledge-index/status?docId=${encodeURIComponent(docId)}`)
