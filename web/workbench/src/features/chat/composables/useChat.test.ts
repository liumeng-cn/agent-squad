// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../../shared/http/http'
import type { ChatFrame, ChatSession } from '../model/chatTypes'
import { resetChatSessions, useChat } from './useChat'

const api = vi.hoisted(() => ({ submitChat: vi.fn(), subscribeSession: vi.fn(), readSession: vi.fn(),
  interruptChat: vi.fn(), resumeChat: vi.fn(), answerChat: vi.fn() }))
vi.mock('../api/chatApi', () => api)
const convApi = vi.hoisted(() => ({ readConv: vi.fn() }))
vi.mock('../api/convApi', () => ({ readConv: convApi.readConv }))
const convsStore = vi.hoisted(() => ({ upsert: vi.fn() }))
vi.mock('../stores/convs', () => ({ useConvsStore: () => convsStore }))
vi.mock('../../auth/stores/auth', () => ({ useAuthStore: () => ({ user: { userId: 'test-user' } }) }))

let chat: ReturnType<typeof useChat>
let deliver: (frame: ChatFrame) => void
function receive(data: ChatSession) { deliver({ type: 'snapshot', data }) }
let observedSignal: AbortSignal
const snapshot: ChatSession = { sessionId: 'native-session', cursor: 1, inputCursor: 1,
  turnId: 'turn-one', runId: 'run-one', status: 'RUNNING', messages: [], inputs: [],
  summary: { convId: 'conversation', sessionId: 'native-session', title: '新对话',
    titleSource: 'AUTO', version: 0, createdAt: '2026-11-20T00:00:00Z', remark: null, archived: false } }

function mountChat(convId?: string) {
  return mount(defineComponent({ setup() { chat = useChat('test-user', convId); return () => h('div') } }))
}

beforeEach(() => {
  vi.resetAllMocks()
  sessionStorage.clear()
  resetChatSessions()
  api.readSession.mockResolvedValue(snapshot)
  convApi.readConv.mockResolvedValue({ convId: 'conversation', sessionId: 'native-session', title: '新对话',
    titleSource: 'AUTO', version: 0, createdAt: '2026-11-20T00:00:00Z', remark: null, archived: false })
  api.subscribeSession.mockImplementation((_id: string, signal: AbortSignal, callback: typeof deliver) => {
    deliver = callback
    observedSignal = signal
    return new Promise<void>(resolve => signal.addEventListener('abort', () => resolve()))
  })
})
afterEach(() => vi.useRealTimers())

describe('会话执行与观察分离', () => {
  it('待答问题走独立答复接口并继续原轮次，普通消息不能代替答案', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const question = { requestId: 'question-1', turnId: 'turn-one', question: '采用哪个方案？', options: ['方案一', '取消'] }
    receive({ ...snapshot, status: 'WAITING', interactions: [question] })
    expect(chat.waiting.value).toBe(true)
    expect(await chat.send('方案一')).toBe(false)
    expect(api.submitChat).not.toHaveBeenCalled()
    chat.saveAnswerDraft('question-1', '取消')
    api.answerChat.mockResolvedValue('answer-command')
    api.readSession.mockResolvedValue({ ...snapshot, cursor: 3, inputCursor: 2,
      answeredRequestIds: ['question-1'], interactions: [] })
    expect(await chat.answer('question-1', '取消')).toBe(true)
    expect(api.answerChat).toHaveBeenCalledWith({ convId: 'conversation', turnId: 'turn-one', requestId: 'question-1', answer: '取消' })
    expect(chat.interactions.value).toEqual([])
    expect(chat.answerDrafts.value['question-1']).toBe('')
    expect(chat.state.value?.turnId).toBe('turn-one')
    wrapper.unmount()
  })

  it('答案响应丢失时保留并锁定原答案，刷新后只能重试相同答案', async () => {
    const waiting: ChatSession = { ...snapshot, status: 'WAITING', interactions: [
      { requestId: 'question-1', turnId: 'turn-one', question: '继续吗？', options: [] },
    ] }
    const wrapper = mountChat('conversation')
    await flushPromises()
    receive(waiting)
    api.readSession.mockResolvedValue(waiting)
    api.answerChat.mockRejectedValue(new TypeError('断线'))
    expect(await chat.answer('question-1', '确认')).toBe(false)
    expect(chat.pendingAnswer.value?.answer).toBe('确认')
    expect(await chat.answer('question-1', '取消')).toBe(false)
    expect(api.answerChat).toHaveBeenCalledTimes(1)
    wrapper.unmount()
    resetChatSessions()
    const restored = mountChat('conversation')
    await flushPromises()
    receive(waiting)
    expect(chat.pendingAnswer.value?.answer).toBe('确认')
    api.answerChat.mockResolvedValue('answer-command')
    api.readSession.mockResolvedValue({ ...snapshot, cursor: 3, inputCursor: 2, answeredRequestIds: ['question-1'] })
    expect(await chat.answer('question-1', '确认')).toBe(true)
    expect(api.answerChat.mock.calls[0]![0]).toEqual(api.answerChat.mock.calls[1]![0])
    expect(chat.pendingAnswer.value).toBeUndefined()
    restored.unmount()
  })

  it('答案已受理但响应丢失时，由订阅快照解除锁定', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const waiting: ChatSession = { ...snapshot, status: 'WAITING', interactions: [
      { requestId: 'question-1', turnId: 'turn-one', question: '继续吗？', options: [] },
    ] }
    receive(waiting)
    api.readSession.mockResolvedValue(waiting)
    api.answerChat.mockRejectedValue(new TypeError('断线'))
    await chat.answer('question-1', '确认')
    receive({ ...snapshot, cursor: 3, inputCursor: 2, answeredRequestIds: ['question-1'], interactions: [] })
    expect(chat.pendingAnswer.value).toBeUndefined()
    expect(chat.error.value).toBe('')
    wrapper.unmount()
  })

  it('停止后允许发送新问题，接收后旧继续按钮不被迟到快照恢复', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const stopped: ChatSession = { ...snapshot, status: 'INTERRUPTED' }
    receive(stopped)
    expect(chat.canResume.value).toBe(true)
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-two' })
    api.readSession.mockResolvedValue(stopped)
    expect(await chat.send('你好')).toBe(true)
    expect(api.submitChat.mock.calls[0]![0].observedTurnId).toBeUndefined()
    expect(chat.canResume.value).toBe(false)
    receive(stopped)
    expect(chat.canResume.value).toBe(false)
    receive({ ...snapshot, cursor: 3, turnId: 'turn-two', status: 'INTERRUPTED' })
    expect(chat.canResume.value).toBe(true)
    wrapper.unmount()
  })

  it('取消订阅不发停止或重提请求', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    receive(snapshot)
    expect(chat.busy.value).toBe(true)
    wrapper.unmount()
    expect(observedSignal.aborted).toBe(true)
    expect(api.submitChat).not.toHaveBeenCalled()
    expect(api.interruptChat).not.toHaveBeenCalled()
  })

  it('快照的结束时间传给页面，重复快照不会重新计时', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const completed: ChatSession = { ...snapshot, status: 'COMPLETED', messages: [{
      id: 'reply', turnId: 'turn-one', role: 'ASSISTANT', content: '完成', status: 'COMPLETED',
      startedAt: 1000, finishedAt: 6000, activities: [], thinkingBlocks: [],
    }] }
    receive(completed)
    expect(chat.messages.value[0]?.finishedAt).toBe(6000)
    receive({ ...completed, inputCursor: 2 })
    expect(chat.messages.value[0]?.finishedAt).toBe(6000)
    wrapper.unmount()
  })

  it('插话快照保留已有消息、思考块和工具对象，不重建整条回复', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const message = { id: 'reply-one', turnId: 'turn-one', role: 'ASSISTANT' as const,
      content: '已有正文', status: 'RUNNING' as const, startedAt: 1000,
      activities: [{ id: 'tool-one', title: '测试工具', status: 'RUNNING' as const, startedAt: 1000 }],
      thinkingBlocks: [{ modelCallId: 'model-one', content: '已有思考' }],
    }
    receive({ ...snapshot, messages: [message] })
    const original = chat.messages.value[0]!
    const thought = original.thinkingBlocks![0]
    const activity = original.activities[0]
    receive({ ...snapshot, cursor: 2, messages: [{ ...message, content: '已有正文，继续输出' }, {
      id: 'supplement', turnId: 'turn-one', role: 'USER', content: '补充要求', status: 'COMPLETED',
      startedAt: 1500, activities: [], thinkingBlocks: [],
    }] })
    expect(chat.messages.value[0]).toBe(original)
    expect(chat.messages.value[0]!.thinkingBlocks![0]).toBe(thought)
    expect(chat.messages.value[0]!.activities[0]).toBe(activity)
    expect(chat.messages.value.map(item => item.content)).toEqual(['已有正文，继续输出', '补充要求'])
    wrapper.unmount()
  })

  it('增量帧只合并变化的消息与受理标识，旧游标增量丢弃', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    const reply = { id: 'reply-one', turnId: 'turn-one', role: 'ASSISTANT' as const, content: '第一段',
      status: 'RUNNING' as const, startedAt: 1000, activities: [], thinkingBlocks: [] }
    receive({ ...snapshot, messages: [reply], acceptedInputIds: ['input-1'] })
    const original = chat.messages.value[0]!
    deliver({ type: 'delta', data: { cursor: 2, inputCursor: 1, turnId: 'turn-one', runId: 'run-one',
      status: 'COMPLETED', messages: [{ ...reply, content: '第一段第二段', status: 'COMPLETED' }],
      inputs: [], acceptedInputIds: ['input-2'] } })
    expect(chat.messages.value).toHaveLength(1)
    expect(chat.messages.value[0]).toBe(original)
    expect(chat.messages.value[0]!.content).toBe('第一段第二段')
    expect(chat.state.value?.status).toBe('COMPLETED')
    expect(chat.state.value?.acceptedInputIds).toEqual(['input-1', 'input-2'])
    deliver({ type: 'delta', data: { cursor: 1, inputCursor: 1, status: 'RUNNING',
      messages: [{ ...reply, content: '过期内容' }], inputs: [] } })
    expect(chat.messages.value[0]!.content).toBe('第一段第二段')
    wrapper.unmount()
  })

  it('运行时发送明确目标轮次，接收失败不会清掉输入', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    receive(snapshot)
    api.submitChat.mockRejectedValue(new TypeError('网络中断'))
    expect(await chat.send('只看华东')).toBe(false)
    expect(api.submitChat).toHaveBeenCalledWith(expect.objectContaining({ convId: 'conversation',
      observedTurnId: 'turn-one', message: '只看华东', interactionId: expect.any(String) }))
    expect(chat.unresolvedInput.value).toBe(true)
    // 同内容重试沿用原交互标识，是幂等重发；发送新消息自动清除旧未决态并正常发出
    expect(await chat.send('只看华东')).toBe(false)
    expect(api.submitChat).toHaveBeenCalledTimes(2)
    expect(api.submitChat.mock.calls[0]![0].interactionId).toBe(api.submitChat.mock.calls[1]![0].interactionId)
    api.submitChat.mockResolvedValueOnce({ disposition: 'STEERING', turnId: 'turn-one' })
    expect(await chat.send('换一个问题')).toBe(true)
    expect(api.submitChat).toHaveBeenCalledTimes(3)
    expect(api.submitChat.mock.calls[2]![0].interactionId).not.toBe(api.submitChat.mock.calls[0]![0].interactionId)
    expect(chat.busy.value).toBe(true)
    wrapper.unmount()
  })

  it('新对话首发不监听会话，建档后才建立订阅', async () => {
    const wrapper = mountChat()
    await flushPromises()
    expect(api.subscribeSession).not.toHaveBeenCalled()
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-one',
      convId: 'any', sessionId: 'native-session', interactionId: 'any', inputId: 'any' })
    expect(await chat.send('你好')).toBe(true)
    expect(api.subscribeSession).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('首发切换路由后才订阅，后续发送不重复触发建档回调', async () => {
    const created = vi.fn()
    const wrapper = mount(defineComponent({ setup() {
      chat = useChat('test-user', undefined, { onCreated: created })
      return () => h('div')
    } }))
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-one' })
    expect(await chat.send('你好')).toBe(true)
    expect(created).toHaveBeenCalledTimes(1)
    expect(api.subscribeSession).not.toHaveBeenCalled()
    expect(api.readSession).not.toHaveBeenCalled()
    const id = created.mock.calls[0]![0]
    wrapper.unmount()

    const routed = mountChat(id)
    await flushPromises()
    expect(api.subscribeSession).toHaveBeenCalledTimes(1)
    expect(await chat.send('继续')).toBe(true)
    expect(created).toHaveBeenCalledTimes(1)
    expect(api.subscribeSession).toHaveBeenCalledTimes(1)
    routed.unmount()
  })

  it('首发响应丢失后可重试，重试沿用同一对话标识和交互标识', async () => {
    const wrapper = mountChat()
    await flushPromises()
    api.submitChat.mockRejectedValueOnce(new TypeError('网络中断'))
    expect(await chat.send('你好')).toBe(false)
    expect(chat.unresolvedInput.value).toBe(true)
    const first = api.submitChat.mock.calls[0]![0]
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-one' })
    expect(await chat.send('你好')).toBe(true)
    const second = api.submitChat.mock.calls[1]![0]
    expect(second.convId).toBe(first.convId)
    expect(second.interactionId).toBe(first.interactionId)
    wrapper.unmount()
  })

  it('租约冲突提示占用并引导插话，不自动重发也不标记为未决输入', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    receive(snapshot)
    api.submitChat.mockRejectedValue(new ApiError(409, '该会话正在其他实例执行，请稍后重试或使用补充要求', 200))
    expect(await chat.send('被占用的问题')).toBe(false)
    expect(chat.occupied.value).toBe(true)
    expect(chat.error.value).toBe('')
    expect(chat.unresolvedInput.value).toBe(false)
    expect(api.submitChat).toHaveBeenCalledTimes(1)
    chat.steerOccupied()
    expect(chat.occupied.value).toBe(false)
    expect(chat.preferSteer.value).toBe(true)
    api.submitChat.mockResolvedValue({ disposition: 'STEERING', turnId: 'turn-one' })
    expect(await chat.send('补充要求')).toBe(true)
    expect(api.submitChat.mock.calls[1]![0].observedTurnId).toBe('turn-one')
    expect(chat.preferSteer.value).toBe(false)
    wrapper.unmount()
  })

  it('终态快照到达后自动解除占用态', async () => {
    const wrapper = mountChat('conversation')
    await flushPromises()
    receive(snapshot)
    api.submitChat.mockRejectedValue(new ApiError(409, '会话正被占用', 200))
    expect(await chat.send('内容')).toBe(false)
    expect(chat.occupied.value).toBe(true)
    receive({ ...snapshot, cursor: 2, status: 'INTERRUPTED' })
    expect(chat.occupied.value).toBe(false)
    expect(chat.occupiedHint.value).toBe('')
    wrapper.unmount()
  })

  it('常态发送不重复拉全量接口，断线重连成功时走全量接口校准', async () => {
    vi.useFakeTimers()
    let openCount = 0
    api.subscribeSession.mockImplementation(
      (_id: string, signal: AbortSignal, callback: typeof deliver, onOpen?: () => void) => {
        deliver = callback
        observedSignal = signal
        openCount += 1
        onOpen?.()
        if (openCount === 1) {
          return Promise.reject(new TypeError('连接断开'))
        }
        return new Promise<void>(resolve => signal.addEventListener('abort', () => resolve()))
      },
    )
    const wrapper = mountChat('conversation')
    await flushPromises()
    expect(api.readSession).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(2000)
    await flushPromises()
    expect(openCount).toBe(2)
    expect(api.readSession).toHaveBeenCalledTimes(1)
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-two' })
    expect(await chat.send('继续聊')).toBe(true)
    expect(api.readSession).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('发送失败后支持同内容幂等重试，改字或发新消息自动清除旧报错', async () => {
    const wrapper = mountChat('conversation-unresolved')
    await flushPromises()
    receive(snapshot)
    api.submitChat.mockRejectedValueOnce(new ApiError(503, '服务暂时不可用', 503))
    expect(await chat.send('第一条')).toBe(false)
    expect(chat.unresolvedInput.value).toBe(true)
    const first = api.submitChat.mock.calls[0]![0]

    // 重试沿用原 interactionId
    api.submitChat.mockRejectedValueOnce(new ApiError(503, '服务暂时不可用', 503))
    expect(await chat.retryUnresolved()).toBe(false)
    const retry = api.submitChat.mock.calls[1]![0]
    expect(retry.interactionId).toBe(first.interactionId)

    // 修改草稿后自动清除旧报错与未决状态
    chat.saveDraft('全新消息')
    expect(chat.unresolvedInput.value).toBe(false)
    expect(chat.error.value).toBe('')
    api.submitChat.mockResolvedValue({ disposition: 'NEW_TURN', turnId: 'turn-after-edit' })
    expect(await chat.send('全新消息')).toBe(true)
    expect(api.submitChat.mock.calls[2]![0].interactionId).not.toBe(first.interactionId)
    wrapper.unmount()
  })
})
