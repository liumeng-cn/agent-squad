// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, expect, it, vi } from 'vitest'
import RoleEditor from './RoleEditor.vue'
import { createRole } from '../api/managementApi'
import type { Role } from '../model/management'
import { useManagementTips } from '../../../layouts/management/composables/useManagementTips'
vi.mock('../stores/management', () => ({ useManagementStore: () => ({ can: () => true }) }))
vi.mock('../api/managementApi', () => ({ permissionOptions: vi.fn(), createRole: vi.fn(), updateRole: vi.fn() }))
beforeEach(() => {
  vi.resetAllMocks()
  useManagementTips().clear()
})
it('retains the draft and reports a failed save', async () => {
  vi.mocked(createRole).mockRejectedValue(new Error('版本冲突'))
  const view = mount(RoleEditor, { props: { role: null }, global: { stubs: { teleport: true } } })
  await flushPromises()
  await view.findAll('input')[0]!.setValue('查看角色')
  await view.findAll('input')[1]!.setValue('reader')
  await view.find('.el-dialog__footer .management-primary').trigger('click')
  await flushPromises()
  expect(view.findAll('input')[0]!.element.value).toBe('查看角色')
  expect(useManagementTips().items.value.some(item => item.type === 'error' && item.message.includes('版本冲突'))).toBe(true)
  expect(view.emitted('saved')).toBeUndefined()
  view.unmount()
})
it('shows built-in roles as read-only without fetching editor-only options', async () => {
  const role = { builtIn: true, code: 'platform-admin', name: '平台管理员', description: '', draftPermissionCodes: ['management:role:query'] } as Role
  const view = mount(RoleEditor, { props: { role }, global: { stubs: { teleport: true } } })
  await flushPromises()
  expect(view.find('input').attributes('disabled')).toBeDefined()
  expect(view.find('.el-dialog__footer .management-primary').exists()).toBe(false)
  view.unmount()
})
