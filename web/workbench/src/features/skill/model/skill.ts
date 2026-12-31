import type { ConfigReadiness } from '../../agent-studio/model/agentConfig'

/**
 * 技能包业务域前端传输模型。
 */
export interface Skill {
  skillId: string
  tenantId: string
  skillCode: string
  packageName?: string
  title: string
  description: string
  license: string
  tags: string
  entryFile: string
  packageSize: number
  fileCount: number
  packageFilename: string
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
