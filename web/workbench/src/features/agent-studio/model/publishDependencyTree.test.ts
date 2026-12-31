import { describe, expect, it } from 'vitest'
import type { AgentPublishDependency } from './agentConfig'
import {
  buildPublishDependencyTree,
  collapsibleKeys,
  publishTreeStats,
  scopeDescription,
  type PublishTreeNode,
} from './publishDependencyTree'

const node = (overrides: Partial<PublishTreeNode>): PublishTreeNode => ({
  key: 'k',
  kind: 'TOOL',
  name: '工具',
  displayAlias: '',
  versionNo: 1,
  scope: 'Master 直接工具',
  children: [],
  ...overrides,
})

const dep = (overrides: Partial<AgentPublishDependency>): AgentPublishDependency => ({
  resourceKind: 'TOOL',
  resourceId: '1',
  resourceName: '工具',
  versionNo: 1,
  displayAlias: '',
  scope: 'Master 直接工具',
  ...overrides,
})

const master = dep({
  resourceKind: 'MASTER',
  resourceId: '100',
  resourceName: '主智能体',
  versionNo: 7,
  displayAlias: '主控',
  scope: '主智能体',
})

describe('buildPublishDependencyTree', () => {
  it('returns an empty tree for no dependencies', () => {
    expect(buildPublishDependencyTree([])).toEqual([])
  })

  it('keeps a standalone master as the only root', () => {
    const tree = buildPublishDependencyTree([master])
    expect(tree).toHaveLength(1)
    expect(tree[0]?.name).toBe('主智能体')
    expect(tree[0]?.children).toEqual([])
    expect(publishTreeStats(tree)).toEqual({
      total: 1,
      counts: { MASTER: 1, SUB_AGENT: 0, TOOL: 0, MCP: 0, KNOWLEDGE: 0, SKILL: 0 },
      depth: 1,
    })
    expect(collapsibleKeys(tree)).toEqual([])
  })

  it('restores Master → tool / Sub → tool → MCP hierarchy', () => {
    const tree = buildPublishDependencyTree([
      master,
      dep({ resourceKind: 'MCP', resourceId: '301', resourceName: '知识库 MCP', versionNo: null, scope: '工具「检索」依赖' }),
      dep({ resourceId: '201', resourceName: '检索', displayAlias: '搜索', versionNo: 3, scope: 'Master 直接工具' }),
      dep({ resourceKind: 'SUB_AGENT', resourceId: '101', resourceName: '分析助手', versionNo: 2, displayAlias: '分析', scope: '委派名：analyze' }),
      dep({ resourceKind: 'MCP', resourceId: '302', resourceName: '报表 MCP', versionNo: null, scope: '工具「导出」依赖' }),
      dep({ resourceId: '202', resourceName: '导出', versionNo: 4, scope: 'Sub「分析助手」工具' }),
    ])

    expect(tree).toHaveLength(1)
    const root = tree[0]!
    expect(root.kind).toBe('MASTER')
    expect(root.children.map((node) => [node.kind, node.name])).toEqual([
      ['TOOL', '检索'],
      ['SUB_AGENT', '分析助手'],
    ])
    expect(root.children[0]!.children.map((node) => node.name)).toEqual(['知识库 MCP'])
    const sub = root.children[1]!
    expect(sub.children.map((node) => node.name)).toEqual(['导出'])
    expect(sub.children[0]!.children.map((node) => node.name)).toEqual(['报表 MCP'])

    expect(publishTreeStats(tree)).toEqual({
      total: 6,
      counts: { MASTER: 1, SUB_AGENT: 1, TOOL: 2, MCP: 2, KNOWLEDGE: 0, SKILL: 0 },
      depth: 4,
    })
    expect(collapsibleKeys(tree)).toHaveLength(4)
  })

  it('keeps unmatched MCP nodes instead of dropping them', () => {
    const tree = buildPublishDependencyTree([
      master,
      dep({ resourceKind: 'MCP', resourceId: '301', resourceName: '孤立 MCP', versionNo: null, scope: '工具「未知」依赖' }),
    ])
    expect(tree[0]!.children.map((node) => node.name)).toEqual(['孤立 MCP'])
    expect(publishTreeStats(tree).total).toBe(2)
  })

  it('gives the same tool under different owners unique keys', () => {
    const tree = buildPublishDependencyTree([
      master,
      dep({ resourceId: '201', resourceName: '检索', scope: 'Master 直接工具' }),
      dep({ resourceKind: 'SUB_AGENT', resourceId: '101', resourceName: '分析助手', scope: '委派名：analyze' }),
      dep({ resourceId: '201', resourceName: '检索', scope: 'Sub「分析助手」工具' }),
    ])
    const keys = new Set<string>()
    const walk = (nodes: ReturnType<typeof buildPublishDependencyTree>) => {
      for (const node of nodes) {
        keys.add(node.key)
        walk(node.children)
      }
    }
    walk(tree)
    expect(keys.size).toBe(publishTreeStats(tree).total)
  })
})

describe('scopeDescription', () => {
  it('explains each scope in readable Chinese', () => {
    expect(scopeDescription(node({ kind: 'MASTER', scope: '主智能体' }))).toBe('本次发布的根配置')
    expect(scopeDescription(node({ kind: 'SUB_AGENT', scope: '委派名：analyze' }))).toBe('委派名：analyze')
    expect(scopeDescription(node({ kind: 'MCP', scope: '工具「检索」依赖' }))).toBe('上游 MCP 服务，随工具同步定格')
    expect(scopeDescription(node({ scope: 'Master 直接工具' }))).toBe('挂载在主 Agent 上的直接工具')
    expect(scopeDescription(node({ scope: 'Sub「分析助手」工具' }))).toBe('挂载在子 Agent 上的工具')
    expect(scopeDescription(node({ scope: '' }))).toBe('依赖组件')
  })
})
