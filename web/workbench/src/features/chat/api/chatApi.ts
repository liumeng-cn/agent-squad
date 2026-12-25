import type { ChatAnswer, ChatDelta, ChatFrame, ChatReceipt, ChatSession, SubmitChatInput, WorkspaceBootstrap } from '../model/chatTypes'
import { ApiError, apiGet, apiPost } from '../../../shared/http/http'

/** 服务端每 15 秒一次心跳；超过该时长没有任何字节即视为连接已失效，交给上层重连。 */
const STREAM_IDLE_TIMEOUT_MS = 45_000

function readWithin(reader: ReadableStreamDefaultReader<Uint8Array>) {
  let timer: ReturnType<typeof setTimeout> | undefined
  const idle = new Promise<never>((_, reject) => {
    timer = setTimeout(() => reject(new Error('对话订阅长时间无数据')), STREAM_IDLE_TIMEOUT_MS)
  })
  return Promise.race([reader.read(), idle]).finally(() => clearTimeout(timer))
}

/** 按 SSE 行协议解析，兼容跨块 CRLF、中文字符及多行 data；回调同时给出事件名。 */
export async function consumeChatStream<T = ChatSession>(
  body: ReadableStream<Uint8Array>,
  onEvent: (event: T, eventName: string) => void,
) {
  const reader = body.getReader()
  const decoder = new TextDecoder()
  let pending = ''
  let data: string[] = []
  let eventName = ''
  const line = (value: string) => {
    if (!value) {
      if (data.length) onEvent(JSON.parse(data.join('\n')) as T, eventName)
      data = []
      eventName = ''
    } else if (value.startsWith('data:')) {
      data.push(value.slice(5).replace(/^ /, ''))
    } else if (value.startsWith('event:')) {
      eventName = value.slice(6).trim()
    }
  }
  try {
    while (true) {
      const { value, done } = await readWithin(reader)
      pending += done ? decoder.decode() : decoder.decode(value, { stream: true })
      let boundary: number
      while ((boundary = pending.indexOf('\n')) >= 0) {
        line(pending.slice(0, boundary).replace(/\r$/, ''))
        pending = pending.slice(boundary + 1)
      }
      if (done) break
    }
    // SSE 仅在空行时提交事件，连接中途截断的帧不能当作完整事件。
  } finally {
    // 连接已死时 cancel 可能永不返回，不等待它完成，否则上层无法重连。
    reader.cancel().catch(() => undefined)
    reader.releaseLock()
  }
}

/** 提交与观察分离，订阅重连不会重新执行用户输入。 */
export function submitChat(input: SubmitChatInput): Promise<ChatReceipt> {
  return apiPost('/runtime/api/v2/chat/messages', input)
}
/** 工作台初始化：企业能力、生效模型与文件上传契约，失败时调用方按未开启降级。 */
export function fetchWorkspaceBootstrap(): Promise<WorkspaceBootstrap> {
  return apiGet('/runtime/api/v2/chat/workspace/bootstrap')
}
export function readSession(convId: string): Promise<ChatSession> {
  return apiGet(`/runtime/api/v2/chat/convs/${encodeURIComponent(convId)}/session`)
}
export function interruptChat(convId: string, runId: string): Promise<boolean> {
  return apiPost('/runtime/api/v2/chat/interruptions', { convId, runId })
}
export async function subscribeSession(
  convId: string,
  signal: AbortSignal,
  receive: (frame: ChatFrame) => void,
  onOpen?: () => void,
) {
  const base = import.meta.env.VITE_API_BASE_URL || ''
  const response = await fetch(`${base}/runtime/api/v2/chat/convs/${encodeURIComponent(convId)}/events`, {
    credentials: base ? 'include' : 'same-origin', signal, headers: { Accept: 'text/event-stream' },
  })
  const contentType = response.headers.get('content-type') ?? ''
  if (contentType.includes('application/json')) {
    const result = await response.json() as { code: number; msg: string }
    throw new ApiError(result.code, result.msg, response.status)
  }
  if (!response.ok || !response.body || !contentType.includes('text/event-stream')) {
    throw new ApiError(response.status, '对话订阅暂不可用', response.status)
  }
  onOpen?.()
  await consumeChatStream<ChatSession | ChatDelta>(response.body, (data, event) => {
    receive(event === 'delta' ? { type: 'delta', data: data as ChatDelta } : { type: 'snapshot', data: data as ChatSession })
  })
}

export function resumeChat(convId: string, turnId: string): Promise<string> {
  return apiPost('/runtime/api/v2/chat/resumptions', { convId, turnId })
}

export function answerChat(input: ChatAnswer): Promise<string> {
  return apiPost('/runtime/api/v2/chat/answers', input)
}
