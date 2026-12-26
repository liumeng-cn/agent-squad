import { computed, onBeforeUnmount, ref, watch, type Ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { confirmManagement } from '../components/confirmManagement'

/**
 * 未保存修改保护：离开页面、切换到同一编辑页的其他资源或关闭浏览器标签前提示确认。
 */
export function useUnsavedGuard(dirty: Ref<boolean>) {
  async function confirmLeave(): Promise<boolean> {
    if (!dirty.value) {
      return true
    }
    return confirmManagement('当前修改尚未保存，离开后将丢失。确认离开？', { confirmText: '离开', danger: true })
  }

  function beforeUnload(event: BeforeUnloadEvent) {
    event.preventDefault()
  }

  watch(dirty, value => {
    if (value) {
      window.addEventListener('beforeunload', beforeUnload)
    } else {
      window.removeEventListener('beforeunload', beforeUnload)
    }
  })

  onBeforeRouteLeave(() => confirmLeave())
  onBeforeRouteUpdate((to, from) => (to.path === from.path ? true : confirmLeave()))
  onBeforeUnmount(() => window.removeEventListener('beforeunload', beforeUnload))

  return { confirmLeave }
}

/** 组合表单脏状态跟踪与路由离开保护。 */
export function useEditorState(snapshot: () => string) {
  const baseline = ref('')
  const dirty = computed(() => baseline.value !== '' && snapshot() !== baseline.value)
  useUnsavedGuard(dirty)

  function markClean() {
    baseline.value = snapshot()
  }

  function resetDirty() {
    baseline.value = snapshot()
  }

  return { dirty, markClean, resetDirty }
}
