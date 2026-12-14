import { computed, ref, type Ref } from 'vue'
import { deleteTempFile, uploadChatFile } from '../../api/fileApi'
import { errorMessage } from '../../http/http'
import { extensionOf, formatSize, type CategoryFilePolicy, type FileCategory, type FilePolicy } from '../../model/filePolicy'

/**
 * 统一附件上传策略与状态机
 *
 * 前置校验（格式白名单、单文件大小、数量、总大小与图片真实宽高）通过后才发起上传，
 * 上传态按 uploading → ready / error 流转；移除或清空时回收本地预览并清理服务端 TEMP 文件。
 */

export type AttachmentStatus = 'uploading' | 'ready' | 'error'

export interface PendingAttachment {
  /** 本地唯一键，供列表渲染与重试定位 */
  key: string
  file: File
  fileName: string
  sizeBytes: number
  mimeType: string
  /** 图片本地预览地址，移除时自动回收 */
  objectUrl?: string
  width?: number
  height?: number
  status: AttachmentStatus
  /** 上传进度 0-100，仅 uploading 有意义 */
  progress: number
  /** 上传成功后的文件业务ID */
  fileId?: string
  /** 校验或上传失败原因 */
  reason?: string
}

let attachmentSequence = 0

function nextKey(): string {
  attachmentSequence += 1
  return `attachment-${Date.now().toString(36)}-${attachmentSequence}`
}

function isImage(file: File): boolean {
  return file.type.startsWith('image/')
}

function createObjectUrl(file: File): string | undefined {
  if (!isImage(file)) {
    return undefined
  }
  try {
    return URL.createObjectURL(file)
  } catch {
    return undefined
  }
}

function revokeObjectUrl(url?: string) {
  if (url) {
    try {
      URL.revokeObjectURL(url)
    } catch {
      // 已回收或环境不支持时忽略
    }
  }
}

/** 读取图片真实宽高；环境不支持或解码失败时返回 null，跳过尺寸校验由服务端兜底。 */
async function readImageDimensions(file: File): Promise<{ width: number; height: number } | null> {
  if (typeof createImageBitmap !== 'function') {
    return null
  }
  try {
    const bitmap = await createImageBitmap(file)
    const size = { width: bitmap.width, height: bitmap.height }
    bitmap.close()
    return size
  } catch {
    return null
  }
}

function matchCategory(policy: FilePolicy, fileName: string): { category: FileCategory; policy: CategoryFilePolicy } | null {
  const extension = extensionOf(fileName)
  if (!extension) {
    return null
  }
  const categories = policy.categories ?? {}
  for (const key of Object.keys(categories) as FileCategory[]) {
    const category = categories[key]
    if (category?.extensions?.map(item => item.toLowerCase()).includes(extension)) {
      return { category: key, policy: category }
    }
  }
  return null
}

/** 策略允许的全部扩展名（用于提示与输入框 accept 兜底）。 */
export function allowedExtensions(policy: FilePolicy | null | undefined): string[] {
  const result = new Set<string>()
  for (const category of Object.values(policy?.categories ?? {})) {
    for (const extension of category?.extensions ?? []) {
      result.add(extension.toLowerCase())
    }
  }
  return [...result].sort()
}

function limitHint(policy: FilePolicy | null | undefined): string {
  const global = policy?.global
  const formats = allowedExtensions(policy)
  const parts: string[] = []
  if (formats.length) {
    parts.push(`支持格式：${formats.join(' / ')}`)
  }
  if (global?.maxFileSizeBytes) {
    parts.push(`单文件 ≤ ${formatSize(global.maxFileSizeBytes)}`)
  }
  if (global?.maxFilesPerMessage) {
    parts.push(`单条消息 ≤ ${global.maxFilesPerMessage} 个`)
  }
  if (global?.maxTotalSizeBytes) {
    parts.push(`总大小 ≤ ${formatSize(global.maxTotalSizeBytes)}`)
  }
  return parts.join('；')
}

export function useFileUploadPolicy(policy: Ref<FilePolicy | null | undefined>) {
  const attachments = ref<PendingAttachment[]>([])

  const enabled = computed(() => Boolean(policy.value))
  const maxFiles = computed(() => policy.value?.global?.maxFilesPerMessage ?? 0)
  const maxTotalBytes = computed(() => policy.value?.global?.maxTotalSizeBytes ?? 0)
  const readyFiles = computed(() =>
    attachments.value.filter(item => item.status === 'ready' && item.fileId).map(item => item.fileId!),
  )
  const uploading = computed(() => attachments.value.some(item => item.status === 'uploading'))
  const hasError = computed(() => attachments.value.some(item => item.status === 'error'))
  /** uploading / error 附件存在时锁定发送。 */
  const lockSend = computed(() => uploading.value || hasError.value)
  const reachLimit = computed(() => attachments.value.length >= maxFiles.value)
  const totalSize = computed(() => attachments.value.reduce((sum, item) => sum + item.sizeBytes, 0))
  const hint = computed(() => limitHint(policy.value))

  /** 单文件静态校验，返回拒绝原因；通过返回空。 */
  function validateFile(file: File, extraCount: number, extraBytes: number): string | undefined {
    const current = policy.value
    if (!current) {
      return '当前企业未开启文件上传'
    }
    const matched = matchCategory(current, file.name)
    if (!matched) {
      const extension = extensionOf(file.name)
      return extension ? `不支持的文件格式 .${extension}` : '无法识别文件格式'
    }
    const global = current.global
    if (global?.maxFileSizeBytes != null && file.size > global.maxFileSizeBytes) {
      return `单文件不能超过 ${formatSize(global.maxFileSizeBytes)}`
    }
    if (maxFiles.value > 0 && attachments.value.length + extraCount >= maxFiles.value) {
      return `单条消息最多 ${maxFiles.value} 个文件`
    }
    if (maxTotalBytes.value > 0 && totalSize.value + extraBytes + file.size > maxTotalBytes.value) {
      return `文件总大小不能超过 ${formatSize(maxTotalBytes.value)}`
    }
    return undefined
  }

  /** 图片真实宽高与像素校验，返回拒绝原因；不适用或无法解码时返回空。 */
  async function validateImageDimensions(file: File): Promise<string | undefined> {
    const current = policy.value
    const matched = current ? matchCategory(current, file.name) : null
    if (!current || matched?.category !== 'IMAGE' || !isImage(file)) {
      return undefined
    }
    const dimensions = await readImageDimensions(file)
    if (!dimensions) {
      return undefined
    }
    const category = matched.policy
    if (category.maxWidth != null && dimensions.width > category.maxWidth) {
      return `图片宽度 ${dimensions.width}px 超出上限 ${category.maxWidth}px`
    }
    if (category.maxHeight != null && dimensions.height > category.maxHeight) {
      return `图片高度 ${dimensions.height}px 超出上限 ${category.maxHeight}px`
    }
    if (category.maxPixels != null && dimensions.width * dimensions.height > category.maxPixels) {
      return `图片像素 ${dimensions.width}×${dimensions.height} 超出上限`
    }
    return undefined
  }

  async function upload(item: PendingAttachment) {
    item.status = 'uploading'
    item.progress = 0
    item.reason = undefined
    try {
      const result = await uploadChatFile(item.file, percent => {
        item.progress = percent
      })
      item.fileId = result.fileId
      item.status = 'ready'
      item.progress = 100
    } catch (cause) {
      item.status = 'error'
      item.reason = errorMessage(cause)
    }
  }

  /** 批量添加文件：先静态校验，再做图片尺寸校验，最后逐个上传。 */
  async function addFiles(files: File[] | FileList | null | undefined) {
    const list = Array.from(files ?? [])
    if (!list.length || !enabled.value) {
      return
    }
    const pending: PendingAttachment[] = []
    let extraCount = 0
    let extraBytes = 0
    for (const file of list) {
      const reason = validateFile(file, extraCount, extraBytes)
      if (reason) {
        pending.push({
          key: nextKey(), file, fileName: file.name, sizeBytes: file.size, mimeType: file.type,
          status: 'error', progress: 0, reason,
        })
        continue
      }
      const item: PendingAttachment = {
        key: nextKey(), file, fileName: file.name, sizeBytes: file.size, mimeType: file.type,
        status: 'uploading', progress: 0,
      }
      item.objectUrl = createObjectUrl(file)
      pending.push(item)
      extraCount += 1
      extraBytes += file.size
    }
    if (!pending.length) {
      return
    }
    const startIndex = attachments.value.length
    attachments.value.push(...pending)
    const reactivePending = attachments.value.slice(startIndex)
    for (const item of reactivePending) {
      if (item.status === 'error') {
        continue
      }
      const dimensionError = await validateImageDimensions(item.file)
      if (dimensionError) {
        item.status = 'error'
        item.reason = dimensionError
        continue
      }
      void upload(item)
    }
  }

  /** 重试失败附件。 */
  function retry(key: string) {
    const item = attachments.value.find(entry => entry.key === key)
    if (item && item.status === 'error') {
      void upload(item)
    }
  }

  /** 移除附件：回收本地预览并删除已上传的 TEMP 文件。 */
  function remove(key: string) {
    const index = attachments.value.findIndex(entry => entry.key === key)
    if (index < 0) {
      return
    }
    const [item] = attachments.value.splice(index, 1)
    revokeObjectUrl(item.objectUrl)
    if (item.fileId) {
      void Promise.resolve(deleteTempFile(item.fileId)).catch(() => undefined)
    }
  }

  /**
   * 清空附件列表。
   *
   * @param keepUploaded true 表示文件已随消息绑定，只回收本地预览不调删除接口。
   */
  function clear(options: { keepUploaded?: boolean } = {}) {
    for (const item of attachments.value.splice(0)) {
      revokeObjectUrl(item.objectUrl)
      if (item.fileId && !options.keepUploaded) {
        void Promise.resolve(deleteTempFile(item.fileId)).catch(() => undefined)
      }
    }
  }

  /** 组件卸载时回收全部本地预览并清理未绑定消息的 TEMP 文件。 */
  function dispose() {
    clear()
  }

  return {
    attachments,
    enabled,
    readyFiles,
    uploading,
    hasError,
    lockSend,
    reachLimit,
    totalSize,
    hint,
    addFiles,
    retry,
    remove,
    clear,
    dispose,
  }
}
