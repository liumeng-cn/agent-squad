// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import WorkspaceMessage from './WorkspaceMessage.vue'
import type { ChatMessage } from '../model/chatTypes'

function message(overrides: Partial<ChatMessage> = {}): ChatMessage {
    return {
        id: 'msg-1', role: 'assistant', content: '回答正文', status: 'RUNNING',
        startedAt: 1000, activities: [],
        thinkingBlocks: [{ modelCallId: 'model-1', content: '思考内容' }],
        ...overrides,
    }
}

function render(value: ChatMessage) {
    return mount(WorkspaceMessage, { props: { message: value, now: 6000, agentName: 'Squad' } })
}

function thinkingCard(wrapper: ReturnType<typeof render>) {
    return wrapper.findAll('.card')[0]!
}

describe('思考过程卡片折叠时序', () => {
    beforeEach(() => { vi.useFakeTimers() })
    afterEach(() => { vi.useRealTimers() })

    it('运行中自动展开，完成后停留一段时间再收起', async () => {
        const wrapper = render(message())
        expect(thinkingCard(wrapper).classes()).toContain('open')
        expect(thinkingCard(wrapper).get('.card-head').attributes('aria-expanded')).toBe('true')

        await wrapper.setProps({ message: message({ status: 'COMPLETED', finishedAt: 6000 }) })
        expect(thinkingCard(wrapper).classes()).toContain('open')

        vi.advanceTimersByTime(1100)
        await wrapper.vm.$nextTick()
        expect(thinkingCard(wrapper).classes()).toContain('open')

        vi.advanceTimersByTime(200)
        await wrapper.vm.$nextTick()
        expect(thinkingCard(wrapper).classes()).not.toContain('open')
        expect(thinkingCard(wrapper).get('.card-head').attributes('aria-expanded')).toBe('false')
        wrapper.unmount()
    })

    it('悬停阅读时不自动收起，移开后重新计时', async () => {
        const wrapper = render(message())
        await wrapper.setProps({ message: message({ status: 'COMPLETED', finishedAt: 6000 }) })
        await thinkingCard(wrapper).trigger('mouseenter')
        vi.advanceTimersByTime(3000)
        await wrapper.vm.$nextTick()
        expect(thinkingCard(wrapper).classes()).toContain('open')

        await thinkingCard(wrapper).trigger('mouseleave')
        vi.advanceTimersByTime(1300)
        await wrapper.vm.$nextTick()
        expect(thinkingCard(wrapper).classes()).not.toContain('open')
        wrapper.unmount()
    })

    it('用户手动展开后不再被自动收起接管', async () => {
        const wrapper = render(message({ status: 'COMPLETED', finishedAt: 6000 }))
        expect(thinkingCard(wrapper).classes()).not.toContain('open')
        await thinkingCard(wrapper).get('.card-head').trigger('click')
        expect(thinkingCard(wrapper).classes()).toContain('open')

        vi.advanceTimersByTime(5000)
        await wrapper.vm.$nextTick()
        expect(thinkingCard(wrapper).classes()).toContain('open')

        await thinkingCard(wrapper).get('.card-head').trigger('click')
        expect(thinkingCard(wrapper).classes()).not.toContain('open')
        wrapper.unmount()
    })

    it('手动展开执行过程不打断思考过程的自动收起', async () => {
        const activities = [{ id: 'a1', kind: 'TOOL' as const, title: '调用工具', status: 'COMPLETED' as const, startedAt: 1000, finishedAt: 2000 }]
        const wrapper = render(message({ activities }))
        const cards = wrapper.findAll('.card')
        const completed = message({ status: 'COMPLETED', finishedAt: 6000, activities })
        await wrapper.setProps({ message: completed })
        vi.advanceTimersByTime(1300)
        await wrapper.vm.$nextTick()
        expect(cards[0]!.classes()).not.toContain('open')
        expect(cards[1]!.classes()).not.toContain('open')

        await cards[1]!.get('.card-head').trigger('click')
        expect(cards[1]!.classes()).toContain('open')

        await wrapper.setProps({ message: message({ activities }) })
        await wrapper.setProps({ message: completed })
        vi.advanceTimersByTime(1300)
        await wrapper.vm.$nextTick()
        expect(cards[0]!.classes()).not.toContain('open')
        expect(cards[1]!.classes()).toContain('open')
        wrapper.unmount()
    })

    it('刷新恢复已完成消息时默认收起且保留用时', () => {
        const wrapper = render(message({ status: 'COMPLETED', finishedAt: 6000 }))
        expect(thinkingCard(wrapper).classes()).not.toContain('open')
        expect(thinkingCard(wrapper).text()).toContain('用时 5.0 秒')
        expect(wrapper.text()).toContain('回答正文')
        wrapper.unmount()
    })
})
