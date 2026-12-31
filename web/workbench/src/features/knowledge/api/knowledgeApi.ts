import { apiGet, apiPost } from '../../../shared/http/http'
import type { RevisionRequest, TenantScopedQuery } from '../../../layouts/management/model/common'
import type {
  Knowledge, KnowledgeDoc, KnowledgeDocSave, KnowledgeIndexTask, KnowledgeSave, KnowledgeSegment,
  KnowledgeRetrieveHit, KnowledgeDocVersion, KnowledgeSourceResolve, KnowledgeSourceCreate,
  KnowledgeSourceTask, KnowledgeSourceTaskDetail, KnowledgeSourceAuthMode, KnowledgeSourceScopeType,
} from '../model/knowledge'

/**
 * 知识库接口客户端：知识库、文档节点、切片与索引任务。
 */
const base = '/admin'
const segment = (value: string) => encodeURIComponent(value)
const tenantQuery = (query?: TenantScopedQuery) =>
  query?.tenantId ? `?tenantId=${encodeURIComponent(query.tenantId)}` : ''
const revisionBody = (revision: number): RevisionRequest => ({ revision })

const knowledgePath = (id: string) => `${base}/knowledges/${segment(id)}`
export const listKnowledges = (query?: TenantScopedQuery) =>
  apiGet<Knowledge[]>(`${base}/knowledges${tenantQuery(query)}`)
export const getKnowledge = (id: string) => apiGet<Knowledge>(knowledgePath(id))
export const createKnowledge = (body: KnowledgeSave) => apiPost<Knowledge>(`${base}/knowledges`, body)
export const saveKnowledge = (id: string, body: KnowledgeSave) => apiPost<Knowledge>(knowledgePath(id), body)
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
export const saveKnowledgeDoc = (id: string, body: KnowledgeDocSave) => apiPost<KnowledgeDoc>(docPath(id), body)
export const saveKnowledgeDocMeta = (id: string, body: KnowledgeDocSave) => apiPost<KnowledgeDoc>(`${docPath(id)}/meta`, body)
export const saveKnowledgeDocContent = (id: string, body: KnowledgeDocSave) => apiPost<KnowledgeDoc>(`${docPath(id)}/content`, body)
export const enableKnowledgeDoc = (id: string, revision: number) =>
  apiPost<KnowledgeDoc>(`${docPath(id)}/enable`, revisionBody(revision))
export const disableKnowledgeDoc = (id: string, revision: number) =>
  apiPost<KnowledgeDoc>(`${docPath(id)}/disable`, revisionBody(revision))
export const deleteKnowledgeDoc = (id: string, revision: number) =>
  apiPost<null>(`${docPath(id)}/delete`, revisionBody(revision))

export const listKnowledgeSegments = (docId: string) =>
  apiGet<KnowledgeSegment[]>(`${base}/knowledge-segments?docId=${encodeURIComponent(docId)}`)
export const saveKnowledgeSegment = (id: string, revision: number, content: string) =>
  apiPost<KnowledgeSegment>(`${base}/knowledge-segments/${segment(id)}`, { revision, content })
export const submitKnowledgeIndex = (docId: string, rebuild = false) =>
  apiPost<KnowledgeIndexTask>(`${base}/knowledge-indices/submit`, { docId, rebuild })
export const getKnowledgeIndexStatus = (docId: string) =>
  apiGet<KnowledgeIndexTask>(`${base}/knowledge-indices/status?docId=${encodeURIComponent(docId)}`)
export const publishKnowledgeDoc = (id: string, revision: number) =>
  apiPost<KnowledgeDoc>(`${docPath(id)}/publish`, revisionBody(revision))
export const testKnowledgeRetrieve = (knowledgeId: string, keyword: string, limit = 5) =>
  apiPost<KnowledgeRetrieveHit[]>(`${base}/knowledges/retrieve-test`, { knowledgeId, keyword, limit })

export const listKnowledgeDocVersions = (docId: string) =>
  apiGet<KnowledgeDocVersion[]>(`${docPath(docId)}/versions`)
export const createKnowledgeDocVersion = (docId: string) =>
  apiPost<KnowledgeDocVersion>(`${docPath(docId)}/versions`, {})
export const publishKnowledgeDocVersion = (docVersionId: string) =>
  apiPost<KnowledgeDocVersion>(`${base}/knowledge-docs/versions/${docVersionId}/publish`, {})

export const importKnowledgeFile = (knowledgeId: string, file: File) => {
  const body = new FormData()
  body.append('file', file)
  return apiPost<KnowledgeDoc>(`${base}/knowledge-docs/import-file?knowledgeId=${encodeURIComponent(knowledgeId)}`, body)
}
export const importKnowledgeUrl = (knowledgeId: string, url: string, name = '') =>
  apiPost<KnowledgeDoc>(`${base}/knowledge-docs/import-url`, { knowledgeId, url, name })

export const resolveKnowledgeSource = (
  url: string,
  authMode: KnowledgeSourceAuthMode = 'BOT',
  scopeType: KnowledgeSourceScopeType = 'SINGLE',
  userAccessToken = '',
) => apiPost<KnowledgeSourceResolve>(`${base}/knowledge-sources/resolve`, {
  url, authMode, scopeType, userAccessToken,
})

export const createKnowledgeSourceTask = (body: KnowledgeSourceCreate) =>
  apiPost<KnowledgeSourceTask>(`${base}/knowledge-sources/tasks`, body)

export const listKnowledgeSourceTasks = (knowledgeId: string) =>
  apiGet<KnowledgeSourceTask[]>(`${base}/knowledge-sources/tasks?knowledgeId=${encodeURIComponent(knowledgeId)}`)

export const getKnowledgeSourceTaskDetail = (taskId: string) =>
  apiGet<KnowledgeSourceTaskDetail>(`${base}/knowledge-sources/tasks/${taskId}`)

export const retryKnowledgeSourceTask = (taskId: string, itemIds?: string[]) =>
  apiPost<KnowledgeSourceTask>(`${base}/knowledge-sources/tasks/${taskId}/retry`, itemIds?.length ? { itemIds } : {})

export const syncKnowledgeSource = (sourceId: string) =>
  apiPost<KnowledgeSourceTask>(`${base}/knowledge-sources/${sourceId}/sync`, {})
