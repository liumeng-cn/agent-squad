import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useManagementTips } from './useManagementTips'

const { items, clear } = useManagementTips()

beforeEach(() => {
  vi.useFakeTimers()
  clear()
})
afterEach(() => {
  clear()
  vi.useRealTimers()
})

it('pushes typed tips and ignores empty messages', () => {
  expect(managementTipsSuccess('已保存')).toBeGreaterThan(0)
  expect(items.value).toEqual([{ id: expect.any(Number), type: 'success', message: '已保存' }])
  expect(useManagementTips().error('')).toBe(0)
  expect(items.value).toHaveLength(1)
})

it('deduplicates identical messages while visible', () => {
  const first = useManagementTips().success('已启用')
  expect(useManagementTips().success('已启用')).toBe(first)
  expect(items.value).toHaveLength(1)
})

it('auto dismisses and keeps at most four tips', () => {
  for (let i = 1; i <= 6; i++) {
    useManagementTips().info(`提示 ${i}`)
  }
  expect(items.value).toHaveLength(4)
  expect(items.value[0]!.message).toBe('提示 3')
  vi.advanceTimersByTime(5000)
  expect(items.value).toHaveLength(0)
})

it('clear removes every tip and its timer', () => {
  useManagementTips().error('失败', 0)
  useManagementTips().warning('注意', 10000)
  expect(items.value).toHaveLength(2)
  clear()
  expect(items.value).toHaveLength(0)
  expect(() => vi.advanceTimersByTime(20000)).not.toThrow()
})

function managementTipsSuccess(message: string) {
  return useManagementTips().success(message, 0)
}
