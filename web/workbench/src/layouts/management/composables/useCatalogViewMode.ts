import { computed, ref } from 'vue'

/**
 * 配置目录视图模式：列表与卡片双模式共享同一选择，并持久化到浏览器本地。
 */

export type CatalogViewMode = 'list' | 'card'

const STORAGE_KEY = 'squad.management.catalogViewMode'

function readMode(): CatalogViewMode {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'card' ? 'card' : 'list'
  } catch {
    return 'list'
  }
}

const mode = ref<CatalogViewMode>(readMode())

function setViewMode(next: CatalogViewMode) {
  mode.value = next
  try {
    localStorage.setItem(STORAGE_KEY, next)
  } catch {
    // 本地存储不可用时仅保留当前会话内的选择
  }
}

export function useCatalogViewMode() {
  const viewMode = computed<CatalogViewMode>({
    get: () => mode.value,
    set: (next) => setViewMode(next),
  })

  return { viewMode }
}
