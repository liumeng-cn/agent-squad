import type { AgentPublishDependency } from './agentConfig'

/**
 * 发布预览的依赖清单是后端按依赖链顺序输出的平铺数组，
 * 本模块把它还原为 Master → Sub / 工具 → MCP 的层级树供发布确认弹窗展示。
 *
 * 后端顺序约定（见 AgentConfigService#buildPublishPlan）：
 * MASTER → [MCP, TOOL]*(Master 直接工具) → [SUB_AGENT, [MCP, TOOL]*]*(委派)，
 * MCP 节点始终紧邻在其所属 TOOL 之前，并用 scope「工具「X」依赖」标注。
 */
export interface PublishTreeNode {
  /** 同一资源可能在多条 Sub 分支出现，用序号保证唯一 */
  key: string
  kind: AgentPublishDependency['resourceKind']
  name: string
  displayAlias: string
  versionNo: number | null
  scope: string
  children: PublishTreeNode[]
}

export interface PublishTreeStats {
  total: number
  counts: Record<AgentPublishDependency['resourceKind'], number>
  depth: number
}

const DIRECT_TOOL_SCOPE = 'Master 直接工具'
const SUB_TOOL_PREFIX = 'Sub「'
const DELEGATION_PREFIX = '委派名：'
const MCP_DEPENDENCY_PREFIX = '工具「'

function toNode(dep: AgentPublishDependency, key: string): PublishTreeNode {
  return {
    key,
    kind: dep.resourceKind,
    name: dep.resourceName,
    displayAlias: dep.displayAlias,
    versionNo: dep.versionNo,
    scope: dep.scope,
    children: [],
  }
}

function attach(parent: PublishTreeNode | null, roots: PublishTreeNode[], node: PublishTreeNode) {
  if (parent) {
    parent.children.push(node)
  } else {
    roots.push(node)
  }
}

/** Sub 工具的 scope 形如「Sub「子 Agent 名」工具」，据此定位所属 Sub 节点。 */
function subToolOwner(
  scope: string,
  master: PublishTreeNode | null,
  currentSub: PublishTreeNode | null,
): PublishTreeNode | null {
  if (!scope.startsWith(SUB_TOOL_PREFIX)) return null
  const name = scope.slice(SUB_TOOL_PREFIX.length).split('」')[0] ?? ''
  return master?.children.find((child) => child.kind === 'SUB_AGENT' && child.name === name) ?? currentSub
}

export function buildPublishDependencyTree(
  dependencies: AgentPublishDependency[],
): PublishTreeNode[] {
  const roots: PublishTreeNode[] = []
  let master: PublishTreeNode | null = null
  let currentSub: PublishTreeNode | null = null
  let pendingMcp: PublishTreeNode[] = []
  let index = 0

  for (const dep of dependencies) {
    const node = toNode(dep, `${dep.resourceKind}-${dep.resourceId}-${index++}`)
    if (dep.resourceKind === 'MASTER') {
      master = node
      roots.push(node)
      currentSub = null
      continue
    }
    if (dep.resourceKind === 'SUB_AGENT') {
      attach(master, roots, node)
      currentSub = node
      continue
    }
    if (dep.resourceKind === 'MCP') {
      pendingMcp.push(node)
      continue
    }
    if (dep.resourceKind === 'TOOL') {
      attach(subToolOwner(dep.scope, master, currentSub) ?? master, roots, node)
      for (const mcp of pendingMcp) node.children.push(mcp)
      pendingMcp = []
      continue
    }
    attach(master, roots, node)
  }

  // 异常数据兜底：没有后续 TOOL 的 MCP 不丢节点，挂到 Master 下
  for (const mcp of pendingMcp) attach(master, roots, mcp)
  return roots
}

export function publishTreeStats(roots: PublishTreeNode[]): PublishTreeStats {
  const counts: PublishTreeStats['counts'] = { MASTER: 0, SUB_AGENT: 0, TOOL: 0, MCP: 0, KNOWLEDGE: 0, SKILL: 0 }
  let total = 0
  function walk(nodes: PublishTreeNode[], depth: number): number {
    let max = depth
    for (const node of nodes) {
      total += 1
      counts[node.kind] += 1
      if (node.children.length) {
        max = Math.max(max, walk(node.children, depth + 1))
      }
    }
    return max
  }
  const depth = walk(roots, 1)
  return { total, counts, depth }
}

/** 供「全部收起」使用：列出所有带子节点的 key。 */
export function collapsibleKeys(roots: PublishTreeNode[]): string[] {
  const keys: string[] = []
  function walk(nodes: PublishTreeNode[]) {
    for (const node of nodes) {
      if (node.children.length) {
        keys.push(node.key)
        walk(node.children)
      }
    }
  }
  walk(roots)
  return keys
}

/** scope 转成人话，用于节点上的归属说明。 */
export function scopeDescription(node: PublishTreeNode): string {
  if (node.kind === 'MASTER') return '本次发布的根配置'
  if (node.scope.startsWith(DELEGATION_PREFIX)) {
    return `委派名：${node.scope.slice(DELEGATION_PREFIX.length)}`
  }
  if (node.scope.startsWith(MCP_DEPENDENCY_PREFIX)) return '上游 MCP 服务，随工具同步定格'
  if (node.scope === DIRECT_TOOL_SCOPE) return '挂载在主 Agent 上的直接工具'
  if (node.scope.startsWith(SUB_TOOL_PREFIX)) return '挂载在子 Agent 上的工具'
  return node.scope || '依赖组件'
}
