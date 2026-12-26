import { apiGet } from '../../../shared/http/http'
import type { ModelCallOverview } from '../model/monitor'

/**
 * 模型调用监控接口客户端。
 */
const base = '/admin'

export const getModelCallOverview = (windowDays?: number) =>
  apiGet<ModelCallOverview>(`${base}/model-call-monitors/overview${windowDays ? `?windowDays=${windowDays}` : ''}`)
