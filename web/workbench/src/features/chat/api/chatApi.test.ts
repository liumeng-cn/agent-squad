import { describe, expect, it } from 'vitest'
import { consumeChatStream } from './chatApi'

describe('consumeChatStream', () => {
  it('decodes UTF-8 and SSE frames split at every byte including CRLF', async () => {
    const payload = { convId: 'c1', status: 'RUNNING', content: '中文回复' }
    const bytes = new TextEncoder().encode(`: ping\r\nevent: chat\r\ndata: ${JSON.stringify(payload)}\r\n\r\n`)
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        for (const byte of bytes) controller.enqueue(new Uint8Array([byte]))
        controller.close()
      },
    })
    const events: (typeof payload)[] = []
    const names: string[] = []
    await consumeChatStream<typeof payload>(stream, (event, name) => { events.push(event); names.push(name) })
    expect(events).toEqual([payload])
    expect(names).toEqual(['chat'])
  })
})
