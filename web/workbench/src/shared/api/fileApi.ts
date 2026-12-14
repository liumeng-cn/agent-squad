import { ApiError, apiDelete } from '../http/http'
import { getCsrfToken } from '../http/csrf'
import type { FileCategory } from '../model/filePolicy'

/**
 * 聊天文件接口客户端
 *
 * 上传走 XMLHttpRequest 以支持进度回调，其余操作复用统一 HTTP 出口；预览与下载地址按后端约定组装。
 */

/** 上传结果，与后端 ChatFileVO 字段保持一致。 */
export interface ChatFile {
  fileId: string
  originalName: string
  extension: string
  mimeType: string
  category: FileCategory
  sizeBytes: number
  width?: number | null
  height?: number | null
  status: string
  expiresAt?: string | null
  createTime: string
  previewUrl: string
  downloadUrl: string
}

const API_BASE = import.meta.env.VITE_API_BASE_URL || ''
const base = '/v2-server/api/v2/files'

/** 组装预览地址。 */
export function previewUrl(fileId: string): string {
  return `${base}/${encodeURIComponent(fileId)}/preview`
}

/** 组装下载地址。 */
export function downloadUrl(fileId: string): string {
  return `${base}/${encodeURIComponent(fileId)}/download`
}

interface UploadResult {
  code: number
  data?: ChatFile
  msg?: string
}

/** 上传聊天文件，可选进度回调（0-100）；业务拒绝统一收敛为 ApiError。 */
export function uploadChatFile(file: File, onProgress?: (percent: number) => void): Promise<ChatFile> {
  return new Promise((resolve, reject) => {
    const form = new FormData()
    form.append('file', file)
    const xhr = new XMLHttpRequest()
    xhr.open('POST', `${API_BASE}${base}/upload`)
    xhr.withCredentials = Boolean(API_BASE)
    xhr.timeout = 60_000
    const token = getCsrfToken()
    if (token) {
      xhr.setRequestHeader('X-CSRF-Token', token)
    }
    xhr.upload.onprogress = event => {
      if (event.lengthComputable && onProgress) {
        onProgress(Math.min(100, Math.round((event.loaded / event.total) * 100)))
      }
    }
    xhr.onload = () => {
      if (xhr.status === 0) {
        reject(new ApiError(0, '上传结果尚未确认，请检查连接后重试'))
        return
      }
      let result: UploadResult | null = null
      try {
        result = JSON.parse(String(xhr.responseText)) as UploadResult
      } catch {
        reject(new ApiError(0, `上传响应格式错误（HTTP ${xhr.status}）`, xhr.status))
        return
      }
      if (result && result.code === 0 && result.data) {
        resolve(result.data)
        return
      }
      const failed = result ?? { code: 0, msg: `上传失败（HTTP ${xhr.status}）` }
      reject(new ApiError(failed.code, failed.msg || '上传失败', xhr.status))
    }
    xhr.onerror = () => reject(new ApiError(0, '上传失败，请检查连接后重试'))
    xhr.ontimeout = () => reject(new ApiError(0, '上传超时，请重试'))
    xhr.send(form)
  })
}

/** 删除本人上传的临时文件；已绑定消息的文件由后端拒绝，调用方静默忽略。 */
export function deleteTempFile(fileId: string): Promise<boolean> {
  return apiDelete<boolean>(`${base}/${encodeURIComponent(fileId)}`)
}
