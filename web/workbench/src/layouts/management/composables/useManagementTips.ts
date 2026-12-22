import { ref } from 'vue'

/**
 * 管理平台统一浮层提示（tips）：
 * 所有操作结果 / 异常反馈都走这里，页面内不再插入占一行的内联横幅。
 * 状态为模块级单例，因此跨路由跳转（编辑页保存 → 列表页）时提示不会丢失。
 * 鼠标悬停时暂停自动消失，离开后重新计时 3 秒消失。
 */
export type ManagementTipType = 'success' | 'error' | 'warning' | 'info'

export interface ManagementTip {
  id: number
  type: ManagementTipType
  message: string
}

const items = ref<ManagementTip[]>([])
const timers = new Map<number, ReturnType<typeof setTimeout>>()
const DISMISS_DELAY = 3000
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

function schedule(id: number, delay = DISMISS_DELAY) {
  const timer = timers.get(id)
  if (timer) {
    clearTimeout(timer)
    timers.delete(id)
  }
  if (delay > 0) {
    timers.set(id, setTimeout(() => dismiss(id), delay))
  }
}

/** 鼠标移入提示：暂停自动消失。 */
function hold(id: number) {
  const timer = timers.get(id)
  if (timer) {
    clearTimeout(timer)
    timers.delete(id)
  }
}

/** 鼠标移出提示：重新计时 3 秒后消失。 */
function release(id: number) {
  if (items.value.some(item => item.id === id)) {
    schedule(id)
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
  schedule(id, duration ?? DISMISS_DELAY)
  return id
}

export const managementTips = {
  success: (message: string, duration?: number) => show('success', message, duration),
  error: (message: string, duration?: number) => show('error', message, duration),
  warning: (message: string, duration?: number) => show('warning', message, duration),
  info: (message: string, duration?: number) => show('info', message, duration),
  hold,
  release,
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
