// @vitest-environment jsdom
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { AgentPublishDependency } from '../../model/agentConfig'
import PublishDependencyTree from './PublishDependencyTree.vue'

const dependencies: AgentPublishDependency[] = [
  { resourceKind: 'MASTER', resourceId: '100', resourceName: '主智能体', versionNo: 7, displayAlias: '主控', scope: '主智能体' },
  { resourceKind: 'MCP', resourceId: '301', resourceName: '知识库 MCP', versionNo: null, displayAlias: '', scope: '工具「检索」依赖' },
  { resourceKind: 'TOOL', resourceId: '201', resourceName: '检索', versionNo: 3, displayAlias: '搜索', scope: 'Master 直接工具' },
  { resourceKind: 'SUB_AGENT', resourceId: '101', resourceName: '分析助手', versionNo: 2, displayAlias: '分析', scope: '委派名：analyze' },
  { resourceKind: 'TOOL', resourceId: '202', resourceName: '导出', versionNo: 4, displayAlias: '', scope: 'Sub「分析助手」工具' },
]

describe('PublishDependencyTree', () => {
  it('renders the whole hierarchy with connection branches', () => {
    const view = mount(PublishDependencyTree, { props: { dependencies } })
    expect(view.findAll('.publish-tree-row')).toHaveLength(dependencies.length)
    expect(view.findAll('.publish-tree-children')).toHaveLength(3)
    expect(view.text()).toContain('共 5 个组件')
    expect(view.find('.publish-tree-row.is-root').text()).toContain('主智能体')
    expect(view.find('.publish-tree-row.is-root').text()).toContain('v7')
    expect(view.text()).toContain('上游 MCP 服务，随工具同步定格')
    expect(view.text()).toContain('别称 搜索')
    view.unmount()
  })

  it('collapses and expands branches', async () => {
    const view = mount(PublishDependencyTree, { props: { dependencies } })
    const headButton = () => view.find('.publish-tree-head .el-button')
    await view.findAll('.publish-tree-toggle')[0]!.trigger('click')
    expect(view.findAll('.publish-tree-row')).toHaveLength(1)
    expect(view.text()).toContain('全部收起')

    await headButton().trigger('click')
    expect(view.text()).toContain('全部展开')
    expect(view.findAll('.publish-tree-row')).toHaveLength(1)

    await headButton().trigger('click')
    expect(view.findAll('.publish-tree-row')).toHaveLength(dependencies.length)
    expect(view.text()).toContain('全部收起')
    view.unmount()
  })

  it('shows an empty hint without dependencies', () => {
    const view = mount(PublishDependencyTree, { props: { dependencies: [] } })
    expect(view.find('.publish-tree-empty').text()).toBe('无依赖项')
    expect(view.find('.publish-tree-head .el-button').exists()).toBe(false)
    view.unmount()
  })
})
