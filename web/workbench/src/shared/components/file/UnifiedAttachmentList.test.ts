// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import UnifiedAttachmentList from './UnifiedAttachmentList.vue'
import type { AttachmentView } from './UnifiedAttachmentList.vue'

function image(fileId: string, fileName: string): AttachmentView {
  return {
    fileId, fileName, mimeType: 'image/jpeg',
    previewUrl: `https://cdn.example.com/${fileId}/preview`,
    downloadUrl: `https://cdn.example.com/${fileId}/download`,
  }
}

describe('输入区附件列表', () => {
  it('区分上传中 / 就绪 / 失败三态并支持重试与移除', async () => {
    const items: AttachmentView[] = [
      { key: 'k1', fileName: 'a.jpg', mimeType: 'image/jpeg', status: 'uploading', progress: 45, objectUrl: 'blob:a' },
      { key: 'k2', fileName: 'b.png', mimeType: 'image/png', status: 'ready', objectUrl: 'blob:b' },
      { key: 'k3', fileName: 'c.pdf', mimeType: 'application/pdf', status: 'error', reason: '不支持的文件格式 .pdf' },
    ]
    const wrapper = mount(UnifiedAttachmentList, { props: { mode: 'editable', attachments: items } })
    expect(wrapper.findAll('.ual-tile')).toHaveLength(3)
    expect(wrapper.get('.is-uploading .ual-percent').text()).toBe('45%')
    expect(wrapper.get('.is-error').attributes('title')).toBe('不支持的文件格式 .pdf')
    expect(wrapper.get('.ual-reason').text()).toContain('c.pdf：不支持的文件格式 .pdf')

    await wrapper.get('.is-error .ual-retry').trigger('click')
    expect(wrapper.emitted('retry')).toEqual([['k3']])
    await wrapper.get('.is-ready .ual-remove').trigger('click')
    expect(wrapper.emitted('remove')).toEqual([['k2']])
    wrapper.unmount()
  })
})

describe('消息区附件列表', () => {
  it('单图放大展示并支持点击预览与关闭', async () => {
    const wrapper = mount(UnifiedAttachmentList, {
      props: { mode: 'readonly', attachments: [image('f1', 'photo.jpg')] },
    })
    expect(wrapper.find('.ual-single').exists()).toBe(true)
    expect(wrapper.get('img').attributes('src')).toBe('https://cdn.example.com/f1/preview')

    await wrapper.get('img').trigger('click')
    expect(document.body.querySelector('.ufp-backdrop')).not.toBeNull()
    wrapper.unmount()
    expect(document.body.querySelector('.ufp-backdrop')).toBeNull()
  })

  it('多图使用紧凑网格', () => {
    const wrapper = mount(UnifiedAttachmentList, {
      props: { mode: 'readonly', attachments: [image('f1', 'a.jpg'), image('f2', 'b.jpg')] },
    })
    expect(wrapper.find('.ual-readonly-grid').exists()).toBe(true)
    expect(wrapper.findAll('.ual-figure')).toHaveLength(2)
    wrapper.unmount()
  })

  it('图片加载失败展示过期占位', async () => {
    const wrapper = mount(UnifiedAttachmentList, {
      props: { mode: 'readonly', attachments: [image('f1', 'photo.jpg')] },
    })
    await wrapper.get('img').trigger('error')
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.get('.ual-expired').text()).toContain('附件已过期')
    wrapper.unmount()
  })

  it('非图片附件展示文件卡片与大小', () => {
    const items: AttachmentView[] = [{
      fileId: 'f2', fileName: '报告.pdf', mimeType: 'application/pdf', sizeBytes: 2048,
      downloadUrl: 'https://cdn.example.com/f2/download',
    }]
    const wrapper = mount(UnifiedAttachmentList, { props: { mode: 'readonly', attachments: items } })
    const row = wrapper.get('.ual-file-row')
    expect(row.text()).toContain('报告.pdf')
    expect(row.text()).toContain('2 KB')
    expect(row.get('a').attributes('href')).toBe('https://cdn.example.com/f2/download')
    wrapper.unmount()
  })

  it('关闭图片预览能力时点击不打开灯箱', async () => {
    const wrapper = mount(UnifiedAttachmentList, {
      props: { mode: 'readonly', attachments: [image('f1', 'photo.jpg')], previewEnabled: false },
    })
    await wrapper.get('img').trigger('click')
    expect(document.body.querySelector('.ufp-backdrop')).toBeNull()
    wrapper.unmount()
  })
})
