// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import ManagementTips from './ManagementTips.vue'
import { useManagementTips } from '../composables/useManagementTips'

const { items, clear } = useManagementTips()

beforeEach(() => {
  vi.useFakeTimers()
  clear()
})
afterEach(() => {
  clear()
  vi.useRealTimers()
})

it('renders centered floating cards without a close button', () => {
  useManagementTips().success('已保存', 0)
  useManagementTips().error('保存失败', 0)
  const view = mount(ManagementTips, { global: { stubs: { teleport: true } } })
  expect(view.findAll('.mg-tip')).toHaveLength(2)
  expect(view.find('.mg-tip.is-success').text()).toContain('已保存')
  expect(view.find('.mg-tip.is-error').text()).toContain('保存失败')
  expect(view.find('.mg-tip-close').exists()).toBe(false)
  view.unmount()
})

it('pauses dismissal while hovered and dismisses 3 seconds after leaving', async () => {
  useManagementTips().success('已保存')
  const view = mount(ManagementTips, { global: { stubs: { teleport: true } } })
  await view.find('.mg-tip').trigger('mouseenter')
  vi.advanceTimersByTime(10000)
  expect(items.value).toHaveLength(1)
  await view.find('.mg-tip').trigger('mouseleave')
  vi.advanceTimersByTime(3000)
  expect(items.value).toHaveLength(0)
  view.unmount()
})
