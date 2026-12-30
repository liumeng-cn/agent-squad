import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { answerChat, interruptChat, readSession, resumeChat, submitChat, subscribeSession } from '../api/chatApi'
import { ApiError, errorMessage } from '../../../shared/http/http'
import type { ChatAnswer, ChatDelta, ChatMessage, ChatSession, ChatStatus, ConversationInput, SessionMessage, SubmitChatInput } from '../model/chatTypes'
import { useAuthStore } from '../../auth/stores/auth'
import { useConvsStore } from '../stores/convs'
import { inputStatusDescriptions } from '../model/chatTypes'

const RECONNECT_BASE_DELAY_MS = 1500
const RECONNECT_MAX_DELAY_MS = 30_000
const TERMINAL_STATUSES: ChatStatus[] = ['COMPLETED', 'FAILED', 'INTERRUPTED', 'WAITING']
interface ChatOptions {
  onCreated?: (id: string) => void
}
const controllers = new Map<string, ReturnType<typeof createController>>()
export function resetChatSessions() {
  for (const controller of controllers.values()) controller.dispose()
  controllers.clear()
}

export function useChat(userId = 'anonymous', convId?: string, options: ChatOptions = {}) {
  const key = `${userId}:${convId}`
  let controller = convId ? controllers.get(key) : undefined
  if (!controller) {
    controller = createController(userId, convId, options)
    if (convId) controllers.set(key, controller)
  }
  onMounted(controller.attach)
  onBeforeUnmount(controller.detach)
  return controller
}

/** 对话标识即建档幂等键；后台执行不依赖页面订阅，连接失败不伪装为任务失败。 */
function createController(userId: string, convId?: string, options: ChatOptions = {}) {
  const id = convId || crypto.randomUUID().replaceAll('-', '')
  const draftKey = `squad.chat.${userId}.${id}.draft`
  const pendingKey = `squad.chat.${userId}.${id}.pending`
  const answerKey = `squad.chat.${userId}.${id}.answer`
  const answerDraftKey = `squad.chat.${userId}.${id}.answerDrafts`
  const answerDrafts = ref<Record<string, string>>({})
  const pendingAnswer = ref<ChatAnswer>()
  const answering = ref(false)
  try {
    answerDrafts.value = JSON.parse(sessionStorage.getItem(answerDraftKey) || '{}')
    pendingAnswer.value = JSON.parse(sessionStorage.getItem(answerKey) || 'null') ?? undefined
  } catch { sessionStorage.removeItem(answerKey); sessionStorage.removeItem(answerDraftKey) }
  const draft = ref(sessionStorage.getItem(draftKey) || '')
  const scrollTop = ref(0)
  const state = ref<ChatSession>()
  const serverMessages = ref<ChatMessage[]>([])
  // 提交确认前的本地乐观消息，回车后立即上屏，避免后端慢时界面无反馈
  const optimistic = ref<ChatMessage>()
  const messages = computed(() => {
    const pendingMsg = optimistic.value
    if (!pendingMsg) return serverMessages.value
    const list = serverMessages.value
    const last = list.at(-1)
    if (last && last.role === 'assistant' && last.status === 'RUNNING' && last.startedAt >= pendingMsg.startedAt - 2000) {
      return [...list.slice(0, -1), pendingMsg, last]
    }
    return [...list, pendingMsg]
  })
  const error = ref('')
  const connected = ref(false)
  const stopping = ref(false)
  const sending = ref(false)
  const unresolvedInput = ref(false)
  // 租约占用态：后端 409 或其他标签页提交意图触发，终态快照到达后自动解除。
  const occupied = ref(false)
  const occupiedHint = ref('')
  const preferSteer = ref(false)
  const tabId = crypto.randomUUID()
  const channel = convId && typeof BroadcastChannel !== 'undefined'
    ? new BroadcastChannel(`squad.chat.${convId}`) : undefined
  channel?.addEventListener('message', event => {
    const data = event.data as { type?: string; tabId?: string } | null
    if (!data || data.tabId === tabId) return
    if (data.type === 'submit') {
      occupied.value = true
      occupiedHint.value = '另一个标签页正在提交该会话，请稍后重试或使用补充要求'
    }
  })
  const busy = computed(() => state.value?.status === 'RUNNING' || state.value?.status === 'QUEUED')
  const replacedTurnId = ref<string>()
  const canResume = computed(() => !sending.value && state.value?.turnId !== replacedTurnId.value
    && (state.value?.status === 'INTERRUPTED' || state.value?.status === 'FAILED'))
  const waiting = computed(() => state.value?.status === 'WAITING')
  const interactions = computed(() => state.value?.interactions ?? [])
  const inputs = computed(() => (state.value?.inputs ?? []).filter(item => item.status !== 'APPLIED' && !state.value?.messages.some(message => item.messageIds.includes(message.id)))
    .map(item => ({ ...item, label: inputStatusDescriptions[item.status] })))
  let controller: AbortController | undefined
  let reconnectTimer: ReturnType<typeof setTimeout> | undefined
  let reconnectAttempt = 0
  let needsFullSyncOnOpen = false
  let disposed = false
  let registered = Boolean(convId)
  let pending: SubmitChatInput | undefined
  try {
    pending = JSON.parse(sessionStorage.getItem(pendingKey) || 'null') ?? undefined
    if (pending) unresolvedInput.value = true
  } catch { sessionStorage.removeItem(pendingKey) }
  function saveDraft(value: string) {
    draft.value = value
    sessionStorage.setItem(draftKey, value)
    if (unresolvedInput.value && pending && value.trim() !== pending.message) {
      savePending()
      unresolvedInput.value = false
      error.value = ''
    }
  }
  function saveAnswerDraft(requestId: string, value: string) {
    answerDrafts.value[requestId] = value
    sessionStorage.setItem(answerDraftKey, JSON.stringify(answerDrafts.value))
  }
  function savePendingAnswer(value?: ChatAnswer) {
    pendingAnswer.value = value
    if (value) sessionStorage.setItem(answerKey, JSON.stringify(value))
    else sessionStorage.removeItem(answerKey)
  }
  function savePending(value?: SubmitChatInput) {
    pending = value
    if (value) sessionStorage.setItem(pendingKey, JSON.stringify(value))
    else sessionStorage.removeItem(pendingKey)
  }
  function dismissOccupied() { occupied.value = false; occupiedHint.value = '' }
  function steerOccupied() { preferSteer.value = true; dismissOccupied(); error.value = '' }
  async function retryUnresolved(): Promise<boolean> {
    if (!pending) return false
    return send(pending.message, pending.fileIds ?? [])
  }
  function dismissUnresolved() {
    savePending()
    unresolvedInput.value = false
    error.value = ''
  }

  function stale(frame: { cursor: number; inputCursor: number }) {
    const current = state.value
    return Boolean(current && (frame.cursor < current.cursor || frame.inputCursor < current.inputCursor))
  }

  function apply(snapshot: ChatSession) {
    if (snapshot.summary && snapshot.summary.convId !== id) return
    if (stale(snapshot)) return
    // 订阅首帧不带目录摘要，沿用已读到的摘要
    state.value = { ...snapshot, summary: snapshot.summary ?? state.value?.summary }
    settle(snapshot)
    project(snapshot.messages, snapshot.inputs)
  }

  /** 增量按游标丢弃旧帧；消息与输入按 id 合并，受理与答案标识只追加。 */
  function merge(delta: ChatDelta) {
    const current = state.value
    if (!current || stale(delta)) return
    const next: ChatSession = {
      ...current, cursor: delta.cursor, inputCursor: delta.inputCursor, turnId: delta.turnId, runId: delta.runId,
      status: delta.status, messages: mergeById(current.messages, delta.messages),
      inputs: mergeById(current.inputs, delta.inputs), interactions: delta.interactions ?? current.interactions,
      acceptedInputIds: [...new Set([...(current.acceptedInputIds ?? []), ...(delta.acceptedInputIds ?? [])])],
      answeredRequestIds: [...new Set([...(current.answeredRequestIds ?? []), ...(delta.answeredRequestIds ?? [])])],
    }
    state.value = next
    settle(next)
    project(delta.messages, next.inputs)
  }

  function mergeById<T extends { id: string }>(existing: T[], changed: T[]) {
    if (!changed.length) return existing
    const changes = new Map(changed.map(item => [item.id, item]))
    const seen = new Set<string>()
    const merged = existing.map(item => {
      seen.add(item.id)
      return changes.get(item.id) ?? item
    })
    for (const item of changes.values()) if (!seen.has(item.id)) merged.push(item)
    return merged
  }

  /** 输入、答案与占用态在快照和增量下按同一套规则收尾核对。 */
  function settle(session: ChatSession) {
    // 服务端已接收该交互标识或已投影出同内容用户消息时，撤下本地乐观气泡
    if (optimistic.value) {
      const interactionId = optimistic.value.id.slice('pending:'.length)
      const confirmed = session.acceptedInputIds?.includes(interactionId)
        || session.messages.some(item => item.role === 'USER' && item.content === optimistic.value?.content)
      if (confirmed) optimistic.value = undefined
    }
    if (TERMINAL_STATUSES.includes(session.status as ChatStatus)) dismissOccupied()
    if (pendingAnswer.value && session.answeredRequestIds?.includes(pendingAnswer.value.requestId)) {
      saveAnswerDraft(pendingAnswer.value.requestId, '')
      savePendingAnswer()
      error.value = ''
    }
    if (session.summary && !disposed) useConvsStore().upsert(session.summary)
    if (pending && session.acceptedInputIds?.includes(pending.interactionId)) {
      if (draft.value.trim() === pending.message) saveDraft('')
      savePending(); unresolvedInput.value = false; error.value = ''
    }
  }

  /** 只重投影本次变化的消息，未变化的消息沿用已渲染对象与顺序；用户消息晚到时插在同轮次助手气泡前。 */
  function project(messages: SessionMessage[], inputs: ConversationInput[]) {
    const existing = new Map(serverMessages.value.map(message => [message.id, message]))
    const changes = new Map(messages.map(message => [message.id, toView(message, inputs, existing.get(message.id))]))
    const merged = serverMessages.value.map(message => changes.get(message.id) ?? message)
    for (const message of changes.values()) {
      if (existing.has(message.id)) continue
      if (message.role === 'user' && message.turnId && !message.inputStatus) {
        const hasTurnUser = merged.some(item => item.turnId === message.turnId && item.role === 'user')
        const firstAssistantIndex = merged.findIndex(item => item.turnId === message.turnId && item.role === 'assistant')
        const firstAssistant = firstAssistantIndex >= 0 ? merged[firstAssistantIndex] : undefined
        if (!hasTurnUser && firstAssistant && (firstAssistant.startedAt >= message.startedAt || !firstAssistant.content)) {
          merged.splice(firstAssistantIndex, 0, message)
          continue
        }
      }
      merged.push(message)
    }
    serverMessages.value = merged
    if (state.value?.status !== 'RUNNING') stopping.value = false
  }

  function toView(message: SessionMessage, inputs: ConversationInput[], previous?: ChatMessage): ChatMessage {
    const next: ChatMessage = {
      inputStatus: inputs.find(item => item.messageIds.includes(message.id))?.status,
      id: message.id, turnId: message.turnId, role: message.role === 'USER' ? 'user' : 'assistant', content: message.content,
      status: (message.status === 'QUEUED' || message.status === 'IDLE' ? 'RUNNING' : message.status) as ChatStatus,
      startedAt: message.startedAt, finishedAt: message.finishedAt ?? undefined, thinkingBlocks: message.thinkingBlocks,
      attachments: message.attachments?.map(attachment => ({ ...attachment })),
      activities: message.activities.map(activity => ({ ...activity, kind: 'TOOL', finishedAt: activity.finishedAt ?? undefined,
        status: activity.status === 'QUEUED' || activity.status === 'IDLE' ? 'RUNNING' : activity.status })),
    }
    if (!previous) return next
    const activities = new Map(previous.activities.map(activity => [activity.id, activity]))
    next.activities = next.activities.map(activity => {
      const existing = activities.get(activity.id)
      return existing ? Object.assign(existing, activity) : activity
    })
    const thoughts = new Map(previous.thinkingBlocks?.map(block => [block.modelCallId, block]))
    next.thinkingBlocks = next.thinkingBlocks?.map(block => {
      const existing = thoughts.get(block.modelCallId)
      return existing ? Object.assign(existing, block) : block
    })
    return Object.assign(previous, next)
  }

  function nextReconnectDelay() {
    const exp = Math.min(RECONNECT_MAX_DELAY_MS, RECONNECT_BASE_DELAY_MS * (2 ** reconnectAttempt))
    reconnectAttempt = Math.min(reconnectAttempt + 1, 6)
    const jitter = 0.8 + Math.random() * 0.4
    return Math.round(exp * jitter)
  }

  /** 初始化或异常恢复时走全量接口校准最新状态，不干扰常态增量流。 */
  async function syncFullSession() {
    if (disposed || !registered) return
    try {
      apply(await readSession(id))
    } catch {
      /* 失败时等待下次重连或增量事件核对。 */
    }
  }

  async function connect() {
    if (disposed || controller) return
    const current = new AbortController()
    controller = current
    let retry = true
    try {
      await subscribeSession(id, current.signal, frame => {
        if (disposed || current.signal.aborted || controller !== current) return
        connected.value = true
        reconnectAttempt = 0
        if (frame.type === 'delta') merge(frame.data)
        else apply(frame.data)
      }, () => {
        if (disposed || current.signal.aborted || controller !== current) return
        connected.value = true
        reconnectAttempt = 0
        if (needsFullSyncOnOpen) {
          needsFullSyncOnOpen = false
          void syncFullSession()
        }
      })
    } catch (cause) {
      if (cause instanceof ApiError && cause.code >= 400 && cause.code < 500) {
        retry = false
        error.value = errorMessage(cause)
      }
      // 观察失败不改变原生执行状态，不重发消息。
    } finally {
      if (controller === current) {
        controller = undefined
        connected.value = false
        if (!disposed && retry) {
          needsFullSyncOnOpen = true
          reconnectTimer = setTimeout(connect, nextReconnectDelay())
        }
      }
    }
  }

  /** 未确认输入与本次发送内容（含附件）一致时才允许原样重试，防止误发新消息。 */
  function samePending(candidate: SubmitChatInput | undefined, message: string, files: string[]): boolean {
    return Boolean(candidate && candidate.message === message
      && (candidate.fileIds ?? []).join(',') === files.join(','))
  }

  async function send(input: string, fileIds: string[] = []): Promise<boolean> {
    const message = input.trim()
    const files = fileIds ?? []
    if ((!message && !files.length) || sending.value || stopping.value || waiting.value || pendingAnswer.value) return false
    error.value = ''
    sending.value = true
    const previousTurnId = state.value?.turnId
    let submitted = false
    let clearedDraft = ''
    try {
      // 不传 agentCode，由后端按用户所属公司加载当前生效配置
      const retryingSame = samePending(pending, message, files)
      if (unresolvedInput.value && !retryingSame) {
        savePending()
        unresolvedInput.value = false
      }
      const request: SubmitChatInput = retryingSame ? pending! : {
        convId: id,
        interactionId: crypto.randomUUID(),
        observedTurnId: busy.value || preferSteer.value ? state.value?.turnId : undefined,
        message,
        fileIds: files.length ? files : undefined,
      }
      savePending(request)
      submitted = true
      // 先上屏乐观气泡并清空输入框，慢请求期间界面立即有反馈且不会重复提交
      optimistic.value = {
        id: `pending:${request.interactionId}`,
        role: 'user',
        content: message,
        status: 'RUNNING',
        startedAt: Date.now(),
        activities: [],
        sending: true,
      }
      clearedDraft = draft.value
      if (clearedDraft.trim() === message) saveDraft('')
      channel?.postMessage({ type: 'submit', tabId })
      const receipt = await submitChat(request)
      if (userId !== 'anonymous' && useAuthStore().user?.userId !== userId) return false
      const firstSend = !registered
      if (firstSend) {
        registered = true
        controllers.set(`${userId}:${id}`, api)
        if (options.onCreated) options.onCreated(id)
        else if (!disposed) void connect()
      }
      if (receipt?.disposition === 'NEW_TURN') replacedTurnId.value = previousTurnId
      savePending()
      unresolvedInput.value = false
      preferSteer.value = false
      dismissOccupied()
      if (draft.value.trim() === message) saveDraft('')
      // 仅首次建档且未走路由初始化时拉一次全量基线；常态发送直接由实时增量事件驱动。
      if (firstSend && !options.onCreated) {
        void syncFullSession()
      }
      return true
    } catch (cause) {
      // 提交未确认则撤下乐观气泡并恢复草稿，等待用户核对或重试
      optimistic.value = undefined
      if (!draft.value.trim() && clearedDraft.trim() === message) saveDraft(clearedDraft)
      // 租约冲突不视作未决输入：草稿保留，明确提示占用并引导插话，禁止自动重发。
      if (cause instanceof ApiError && (cause.code === 409 || cause.status === 409)) {
        occupied.value = true
        occupiedHint.value = cause.message || '该会话正在其他实例执行，请稍后重试或使用补充要求'
        error.value = ''
        preferSteer.value = false
        if (!unresolvedInput.value) savePending()
        return false
      }
      error.value = errorMessage(cause)
      if (submitted && (!(cause instanceof ApiError) || cause.status >= 500 || cause.code >= 500)) {
        unresolvedInput.value = true
        error.value = '发送失败，消息已保留在输入框，可直接按 Enter 重试或修改后发送。'
      }
      if (!unresolvedInput.value) savePending()
      return false
    } finally {
      sending.value = false
    }
  }

  async function stop() {
    const runId = state.value?.runId
    if (!runId || stopping.value) return
    stopping.value = true
    error.value = ''
    try {
      await interruptChat(id, runId)
    } catch (cause) {
      stopping.value = false
      error.value = errorMessage(cause)
    }
  }

  async function resume() {
    const turnId = state.value?.turnId
    if (!turnId || sending.value) return
    sending.value = true
    error.value = ''
    try {
      await resumeChat(id, turnId)
    } catch (cause) {
      // 租约冲突复用占用态引导，避免把可重试的并发拒绝显示成执行错误。
      if (cause instanceof ApiError && (cause.code === 409 || cause.status === 409)) {
        occupied.value = true
        occupiedHint.value = cause.message || '该会话正在其他实例执行，请稍后重试或使用补充要求'
        return
      }
      error.value = errorMessage(cause)
    } finally { sending.value = false }
  }

  async function answer(requestId: string, value: string): Promise<boolean> {
    const interaction = interactions.value.find(item => item.requestId === requestId)
    const text = value.trim()
    if (!interaction || !text || text.length > 4000 || answering.value || busy.value) return false
    const previous = pendingAnswer.value
    if (previous && (previous.requestId !== requestId || previous.answer !== text)) return false
    const request: ChatAnswer = previous ?? { convId: id, turnId: interaction.turnId, requestId, answer: text }
    answering.value = true
    error.value = ''
    savePendingAnswer(request)
    try {
      await answerChat(request)
      if (userId !== 'anonymous' && useAuthStore().user?.userId !== userId) return false
      saveAnswerDraft(requestId, '')
      savePendingAnswer()
      // 答案已经受理，先移除卡片，后续状态由实时增量事件推进。
      if (state.value) state.value = { ...state.value,
        interactions: interactions.value.filter(item => item.requestId !== requestId) }
      return true
    } catch (cause) {
      error.value = errorMessage(cause)
      const uncertain = !(cause instanceof ApiError) || cause.status >= 500 || cause.code >= 500
      if (!uncertain) savePendingAnswer()
      else error.value = '答案接收结果尚未确认，已保留原答案；可重试提交同一答案。'
      // 异常场景走全量接口核对服务端是否已实际受理。
      await syncFullSession()
      return false
    } finally { answering.value = false }
  }

  function attach() {
    disposed = false
    // 已有消息的对话才立即建立订阅；新对话首次发送后再连接，不监听不存在的会话
    if (registered) void connect()
  }
  function detach() {
    disposed = true
    if (reconnectTimer) clearTimeout(reconnectTimer)
    controller?.abort()
    controller = undefined
  }
  function dispose() { channel?.close(); detach() }
  const api = { attach, detach, dispose, apply, state, draft, saveDraft, scrollTop, messages, busy, inputs, error, connected,
    stopping, sending, unresolvedInput, canResume, waiting, send, stop, resume,
    occupied, occupiedHint, preferSteer, dismissOccupied, steerOccupied,
    retryUnresolved, dismissUnresolved,
    interactions, answer, answering, answerDrafts, saveAnswerDraft, pendingAnswer }
  return api
}
