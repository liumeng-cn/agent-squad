// @vitest-environment jsdom
import { flushPromises } from '@vue/test-utils'
import { ref } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useFileUploadPolicy } from './useFileUploadPolicy'
import { defaultFilePolicy, type FilePolicy } from '../../model/filePolicy'

const fileApi = vi.hoisted(() => ({ uploadChatFile: vi.fn(), deleteTempFile: vi.fn() }))
vi.mock('../../api/fileApi', () => fileApi)

function setup(policy: FilePolicy | null = defaultFilePolicy()) {
  return useFileUploadPolicy(ref(policy))
}

function imageFile(name = 'a.jpg', bytes = 10): File {
  return new File([new Uint8Array(bytes)], name, { type: 'image/jpeg' })
}

beforeEach(() => {
  vi.resetAllMocks()
  fileApi.deleteTempFile.mockResolvedValue(undefined)
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('附件前置校验', () => {
  it('不支持的格式被拒绝且不发起上传', async () => {
    const uploads = setup()
    await uploads.addFiles([new File(['x'], 'report.pdf', { type: 'application/pdf' })])
    expect(uploads.attachments.value[0]?.status).toBe('error')
    expect(uploads.attachments.value[0]?.reason).toBe('不支持的文件格式 .pdf')
    expect(uploads.lockSend.value).toBe(true)
    expect(fileApi.uploadChatFile).not.toHaveBeenCalled()
  })

  it('超过单文件大小上限被拒绝', async () => {
    const uploads = setup()
    const oversized = new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'big.jpg', { type: 'image/jpeg' })
    await uploads.addFiles([oversized])
    expect(uploads.attachments.value[0]?.status).toBe('error')
    expect(uploads.attachments.value[0]?.reason).toBe('单文件不能超过 5 MB')
    expect(fileApi.uploadChatFile).not.toHaveBeenCalled()
  })

  it('超出单条消息文件数上限的部分被拒绝', async () => {
    const policy = defaultFilePolicy()
    policy.global!.maxFilesPerMessage = 2
    const uploads = setup(policy)
    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'f' })
    await uploads.addFiles([imageFile('a.jpg'), imageFile('b.jpg'), imageFile('c.jpg')])
    await flushPromises()
    expect(uploads.attachments.value.map(item => item.status)).toEqual(['ready', 'ready', 'error'])
    expect(uploads.attachments.value[2]?.reason).toBe('单条消息最多 2 个文件')
    expect(fileApi.uploadChatFile).toHaveBeenCalledTimes(2)
  })

  it('累计超过总大小上限的文件被拒绝', async () => {
    const policy = defaultFilePolicy()
    policy.global!.maxFileSizeBytes = 8 * 1024 * 1024
    policy.global!.maxTotalSizeBytes = 10 * 1024 * 1024
    const uploads = setup(policy)
    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'f' })
    const sixMb = () => new File([new Uint8Array(6 * 1024 * 1024)], 'x.jpg', { type: 'image/jpeg' })
    await uploads.addFiles([sixMb(), sixMb()])
    await flushPromises()
    expect(uploads.attachments.value[0]?.status).toBe('ready')
    expect(uploads.attachments.value[1]?.status).toBe('error')
    expect(uploads.attachments.value[1]?.reason).toBe('文件总大小不能超过 10 MB')
  })

  it('图片真实宽高超出策略上限被拒绝且不发起上传', async () => {
    vi.stubGlobal('createImageBitmap', vi.fn().mockResolvedValue({ width: 5000, height: 100, close: vi.fn() }))
    const uploads = setup()
    await uploads.addFiles([imageFile('wide.jpg')])
    expect(uploads.attachments.value[0]?.status).toBe('error')
    expect(uploads.attachments.value[0]?.reason).toBe('图片宽度 5000px 超出上限 4096px')
    expect(fileApi.uploadChatFile).not.toHaveBeenCalled()
  })

  it('图片总像素超出上限被拒绝', async () => {
    const policy = defaultFilePolicy()
    policy.categories!.IMAGE!.maxPixels = 10_000_000
    vi.stubGlobal('createImageBitmap', vi.fn().mockResolvedValue({ width: 4000, height: 3000, close: vi.fn() }))
    const uploads = setup(policy)
    await uploads.addFiles([imageFile('huge.jpg')])
    expect(uploads.attachments.value[0]?.status).toBe('error')
    expect(uploads.attachments.value[0]?.reason).toBe('图片像素 4000×3000 超出上限')
  })

  it('未下发策略时整体关闭并忽略添加', async () => {
    const uploads = setup(null)
    expect(uploads.enabled.value).toBe(false)
    await uploads.addFiles([imageFile()])
    expect(uploads.attachments.value).toEqual([])
    expect(fileApi.uploadChatFile).not.toHaveBeenCalled()
  })
})

describe('上传状态机', () => {
  it('上传过程更新进度并锁定发送，完成后解锁', async () => {
    const uploads = setup()
    let resolveUpload!: (value: { fileId: string }) => void
    fileApi.uploadChatFile.mockImplementation(async (_file: File, onProgress?: (percent: number) => void) => {
      onProgress?.(42)
      return new Promise<{ fileId: string }>(resolve => { resolveUpload = resolve })
    })
    await uploads.addFiles([imageFile()])
    await flushPromises()
    expect(uploads.attachments.value[0]?.status).toBe('uploading')
    expect(uploads.attachments.value[0]?.progress).toBe(42)
    expect(uploads.lockSend.value).toBe(true)
    expect(uploads.readyFiles.value).toEqual([])

    resolveUpload({ fileId: 'file-1' })
    await flushPromises()
    expect(uploads.attachments.value[0]?.status).toBe('ready')
    expect(uploads.attachments.value[0]?.progress).toBe(100)
    expect(uploads.readyFiles.value).toEqual(['file-1'])
    expect(uploads.lockSend.value).toBe(false)
  })

  it('上传失败后可重试并恢复就绪', async () => {
    const uploads = setup()
    fileApi.uploadChatFile.mockRejectedValueOnce(new Error('网络中断'))
    await uploads.addFiles([imageFile()])
    await flushPromises()
    const item = uploads.attachments.value[0]!
    expect(item.status).toBe('error')
    expect(item.reason).toBe('网络中断')
    expect(uploads.lockSend.value).toBe(true)

    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'file-2' })
    uploads.retry(item.key)
    await flushPromises()
    expect(item.status).toBe('ready')
    expect(uploads.readyFiles.value).toEqual(['file-2'])
    expect(uploads.lockSend.value).toBe(false)
  })
})

describe('移除与清理', () => {
  it('移除附件回收本地预览并删除服务端临时文件', async () => {
    const revoke = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined)
    const uploads = setup()
    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'file-1' })
    await uploads.addFiles([imageFile()])
    await flushPromises()
    const key = uploads.attachments.value[0]!.key
    uploads.remove(key)
    expect(uploads.attachments.value).toEqual([])
    expect(fileApi.deleteTempFile).toHaveBeenCalledWith('file-1')
    expect(revoke).toHaveBeenCalled()
  })

  it('清空时按需保留已绑定消息的文件不调删除', async () => {
    const uploads = setup()
    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'file-1' })
    await uploads.addFiles([imageFile()])
    await flushPromises()
    uploads.clear({ keepUploaded: true })
    expect(uploads.attachments.value).toEqual([])
    expect(fileApi.deleteTempFile).not.toHaveBeenCalled()
  })

  it('卸载回收全部并清理未绑定消息的文件', async () => {
    const uploads = setup()
    fileApi.uploadChatFile.mockResolvedValue({ fileId: 'file-1' })
    await uploads.addFiles([imageFile()])
    await flushPromises()
    uploads.dispose()
    expect(uploads.attachments.value).toEqual([])
    expect(fileApi.deleteTempFile).toHaveBeenCalledWith('file-1')
  })
})
