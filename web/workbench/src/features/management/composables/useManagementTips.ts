import { ref } from 'vue'

/**
 * 管理平台统一浮层提示（tips）：
 * 所有操作结果 / 异常反馈都走这里，页面内不再插入占一行的内联横幅。
 * 状态为模块级单例，因此跨路由跳转（编辑页保存 → 列表页）时提示不会丢失。
 */
export type ManagementTipType = 'success' | 'error' | 'warning' | 'info'

export interface ManagementTip {
  id: number
  type: ManagementTipType
  message: string
}

const items = ref<ManagementTip[]>([])
const timers = new Map<number, ReturnType<typeof setTimeout>>()
const DEFAULT_DURATION = 3200
const ERROR_DURATION = 4600
const MAX_VISIBLE = 4
let sequence = 0

function dismiss(id: number) {
  const timer = timers.get(id)
  if (timer) {
    clearTimeout(timer)
    timers.delete(id)
  }
  const index = items.value.findIndex(item => item.id === id)
  if (index >= 0) {
    items.value.splice(index, 1)
  }
}

/** 返回提示 id；重复文案在展示期间只保留一条，避免连续点击堆叠。 */
function show(type: ManagementTipType, message: string, duration?: number): number {
  const text = String(message ?? '').trim()
  if (!text) {
    return 0
  }
  const existing = items.value.find(item => item.message === text)
  if (existing) {
    return existing.id
  }
  const id = ++sequence
  items.value.push({ id, type, message: text })
  while (items.value.length > MAX_VISIBLE) {
    dismiss(items.value[0]!.id)
  }
  const timeout = duration ?? (type === 'error' ? ERROR_DURATION : DEFAULT_DURATION)
  if (timeout > 0) {
    timers.set(id, setTimeout(() => dismiss(id), timeout))
  }
  return id
}

export const managementTips = {
  success: (message: string, duration?: number) => show('success', message, duration),
  error: (message: string, duration?: number) => show('error', message, duration),
  warning: (message: string, duration?: number) => show('warning', message, duration),
  info: (message: string, duration?: number) => show('info', message, duration),
  dismiss,
  clear: () => {
    for (const id of [...timers.keys(), ...items.value.map(item => item.id)]) {
      dismiss(id)
    }
  },
}

export function useManagementTips() {
  return { items, ...managementTips }
}
