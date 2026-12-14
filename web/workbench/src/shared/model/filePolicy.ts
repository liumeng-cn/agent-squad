/**
 * 企业文件上传策略的前端传输模型，字段与 v2-server FilePolicyBO / UiFeatureBO 保持一致。
 *
 * 管理端企业配置与聊天工作台初始化共用，聊天端按 bootstrap 下发的策略渲染上传控件。
 */
export type FileCategory = 'IMAGE' | 'DOCUMENT' | 'AUDIO' | 'VIDEO'

export interface GlobalFileLimit {
  /** 单文件大小上限，字节 */
  maxFileSizeBytes?: number | null
  /** 单条消息最多文件数 */
  maxFilesPerMessage?: number | null
  /** 单条消息文件总大小上限，字节 */
  maxTotalSizeBytes?: number | null
}

export interface CategoryFilePolicy {
  /** 允许的扩展名白名单，不含点，统一小写 */
  extensions?: string[] | null
  /** 最大宽度像素，空为不限制 */
  maxWidth?: number | null
  /** 最大高度像素，空为不限制 */
  maxHeight?: number | null
  /** 最大总像素数（宽乘高），空为不限制 */
  maxPixels?: number | null
}

export interface FilePolicy {
  /** 全局总量限制 */
  global?: GlobalFileLimit | null
  /** 分类型策略，键为文件类型；未包含的类型不开放上传 */
  categories?: Partial<Record<FileCategory, CategoryFilePolicy>> | null
}

export interface UiFeature {
  /** 聊天输入区是否展示图片上传入口 */
  imageUploadEntry?: boolean
  /** 消息内图片是否支持点击预览 */
  imagePreview?: boolean
}

export const MEBIBYTE = 1024 * 1024

/** 字节转 MB，保留两位小数。 */
export function bytesToMb(bytes?: number | null): number {
  if (bytes == null) {
    return 0
  }
  return Math.round((bytes / MEBIBYTE) * 100) / 100
}

/** MB 转字节，四舍五入取整。 */
export function mbToBytes(mb: number): number {
  return Math.round(mb * MEBIBYTE)
}

/** 汇总策略中所有已开放类型的允许扩展名（去重、小写）。 */
export function allowedExtensions(policy?: FilePolicy | null): string[] {
  const categories = policy?.categories
  if (!categories) {
    return []
  }
  const seen = new Set<string>()
  for (const category of Object.values(categories)) {
    for (const ext of category?.extensions ?? []) {
      const normalized = ext.trim().replace(/^\./, '').toLowerCase()
      if (normalized) {
        seen.add(normalized)
      }
    }
  }
  return Array.from(seen)
}

/** 人类可读的文件大小。 */
export function formatSize(bytes?: number | null): string {
  if (bytes == null) {
    return '未知大小'
  }
  if (bytes < MEBIBYTE) {
    return `${Math.max(1, Math.round(bytes / 1024))} KB`
  }
  return `${bytesToMb(bytes)} MB`
}

/** 文件扩展名，不含点，统一小写；无扩展名返回空串。 */
export function extensionOf(fileName: string): string {
  const index = fileName.lastIndexOf('.')
  return index < 0 ? '' : fileName.slice(index + 1).toLowerCase()
}

/** 与后端 FilePolicyBO.defaults 一致的平台默认策略。 */
export function defaultFilePolicy(): FilePolicy {
  return {
    global: { maxFileSizeBytes: 5 * MEBIBYTE, maxFilesPerMessage: 4, maxTotalSizeBytes: 20 * MEBIBYTE },
    categories: {
      IMAGE: { extensions: ['jpg', 'jpeg', 'png', 'webp'], maxWidth: 4096, maxHeight: 4096, maxPixels: 16777216 },
    },
  }
}

/** 与后端 UiFeatureBO.defaults 一致的默认界面能力。 */
export function defaultUiFeatures(): UiFeature {
  return { imageUploadEntry: true, imagePreview: true }
}
