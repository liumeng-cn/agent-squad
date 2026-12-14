import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useManagementTips } from './useManagementTips'

const { items, clear, hold, release } = useManagementTips()

beforeEach(() => {
  vi.useFakeTimers()
  clear()
})
afterEach(() => {
  clear()
  vi.useRealTimers()
})

it('pushes typed tips and ignores empty messages', () => {
  expect(useManagementTips().success('已保存', 0)).toBeGreaterThan(0)
  expect(items.value).toEqual([{ id: expect.any(Number), type: 'success', message: '已保存' }])
  expect(useManagementTips().error('')).toBe(0)
  expect(items.value).toHaveLength(1)
})

it('deduplicates identical messages while visible', () => {
  const first = useManagementTips().success('已启用')
  expect(useManagementTips().success('已启用')).toBe(first)
  expect(items.value).toHaveLength(1)
})

it('auto dismisses after 3 seconds and keeps at most four tips', () => {
  for (let i = 1; i <= 6; i++) {
    useManagementTips().info(`提示 ${i}`)
  }
  expect(items.value).toHaveLength(4)
  expect(items.value[0]!.message).toBe('提示 3')
  vi.advanceTimersByTime(3000)
  expect(items.value).toHaveLength(0)
})

it('pauses on hover and dismisses 3 seconds after the pointer leaves', () => {
  const id = useManagementTips().error('保存失败')
  vi.advanceTimersByTime(1000)
  hold(id)
  vi.advanceTimersByTime(10000)
  expect(items.value).toHaveLength(1)
  release(id)
  vi.advanceTimersByTime(2999)
  expect(items.value).toHaveLength(1)
  vi.advanceTimersByTime(1)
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
