import { apiGet, apiPost, apiPut } from '../../../shared/http/http'
import type { RevisionRequest, TenantScopedQuery } from '../../../layouts/management/model/common'
import type { Skill, SkillSave, SkillVersion } from '../model/skill'

/**
 * 技能包接口客户端。
 */
const base = '/v2-server/api/v2/agents/management'
const segment = (value: string) => encodeURIComponent(value)
const tenantQuery = (query?: TenantScopedQuery) =>
  query?.tenantId ? `?tenantId=${encodeURIComponent(query.tenantId)}` : ''
const revisionBody = (revision: number): RevisionRequest => ({ revision })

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
