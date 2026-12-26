import type { Page } from '../../../shared/api/page'
import { apiGet, apiPost } from '../../../shared/http/http'
import type { ConvSummary } from '../model/conv'

export const listConvs = (current = 1, size = 30, archived = false) =>
  apiPost<Page<ConvSummary>>('/runtime/chat/convs/page', { current, size, archived })
export const readConv = (convId: string) =>
  apiGet<ConvSummary>(`/runtime/chat/convs/${encodeURIComponent(convId)}`)
export const renameConv = (convId: string, title: string, version: number) =>
  apiPost<ConvSummary>(`/runtime/chat/convs/${encodeURIComponent(convId)}`, { title, version })
export const deleteConv = (convId: string) =>
  apiPost<void>(`/runtime/chat/convs/${encodeURIComponent(convId)}/delete`)
export const archiveConv = (convId: string) =>
  apiPost<void>(`/runtime/chat/convs/${encodeURIComponent(convId)}/archive`)
export const unarchiveConv = (convId: string) =>
  apiPost<void>(`/runtime/chat/convs/${encodeURIComponent(convId)}/unarchive`)
