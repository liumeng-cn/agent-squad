// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it } from 'vitest'
import ManagementTips from './ManagementTips.vue'
import { useManagementTips } from '../composables/useManagementTips'

const { items, clear, dismiss } = useManagementTips()

beforeEach(() => clear())
afterEach(() => clear())

it('renders tips as floating cards and closes on click', async () => {
  useManagementTips().success('已保存', 0)
  useManagementTips().error('保存失败', 0)
  const view = mount(ManagementTips, { global: { stubs: { teleport: true } } })
  expect(view.findAll('.mg-tip')).toHaveLength(2)
  expect(view.find('.mg-tip.is-success').text()).toContain('已保存')
  expect(view.find('.mg-tip.is-error').text()).toContain('保存失败')
  await view.findAll('.mg-tip-close')[0]!.trigger('click')
  expect(items.value).toHaveLength(1)
  dismiss(items.value[0]!.id)
  expect(items.value).toHaveLength(0)
  view.unmount()
})
