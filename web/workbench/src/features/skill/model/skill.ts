import type { ConfigReadiness } from '../../agent-studio/model/agentConfig'

/**
 * 技能包业务域前端传输模型。
 */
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
