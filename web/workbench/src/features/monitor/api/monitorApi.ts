import { apiGet } from '../../../shared/http/http'
import type { ModelCallOverview } from '../model/monitor'

/**
 * 模型调用监控接口客户端。
 */
const base = '/v2-server/api/v2/agents/management'

export const getModelCallOverview = (windowDays?: number) =>
  apiGet<ModelCallOverview>(`${base}/model-call-monitor/overview${windowDays ? `?windowDays=${windowDays}` : ''}`)
