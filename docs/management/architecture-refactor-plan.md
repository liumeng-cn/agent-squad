# Agent Squad 架构重构详细设计（一库单 Schema + base / domains / apps）

> 目标：在保持单 PostgreSQL 库（单 Schema `squad`）极简运维的前提下，按**业务功能**拆代码（`domains/`），按**冷热流量与服务器承载能力**拆部署服务（`apps/`），解决 `v2-server` 与前端 `features/management` 膨胀及权限反向耦合问题。

---

## 一、服务拓扑与负载画像（4 个运行单元）

| 部署服务 | 端口 | Context Path | 负载特征 | 核心职责 |
| --- | --- | --- | --- | --- |
| `app-gateway` | 18081 | `/gateway` | 高频、极轻状态（WebFlux） | 统一入口、路由转发、登录会话、JWT+Redis 校验、身份头签名、管理路由鉴权 |
| `app-runtime` | 18082 | `/runtime` | 高频、长连接 SSE、IO 密集 | 对话会话、消息流、HITL、TurnLease、聊天文件、AgentScope 编排、在线向量召回 |
| `app-admin` | 18083 | `/admin` | 低频、CRUD 与聚合查询 | 用户/租户/RBAC、Agent/Model/Tool/MCP/Skill 配置与发布、知识库管理、监控查询 |
| `app-worker` | 18084 | `/worker` | 突发、CPU/内存密集、批处理 | 文档解析/切片/Embedding/向量写入、索引 Watchdog、临时文件清理、模型日志异步落库 |

### 网关路由收敛

- 匿名放行：`/gateway/api/v2/auth/**`、`POST /admin/api/v2/users/register`
- 高频运行时（仅 JWT+Redis 校验，不走管理权限过滤）：
  - `/runtime/api/v2/chat/**` → `app-runtime`
  - `/runtime/api/v2/files/**` → `app-runtime`
- 低频管理台（JWT + `PermissionFilter`）：
  - `/admin/api/v2/management/**` → `app-admin`
- 用户基础信息（仅 JWT 校验）：
  - `/admin/api/v2/users/**` → `app-admin`

---

## 二、后端代码分层：`base / domains / apps`

依赖方向严格单向：**`apps → domains → base`**。

```text
server/
├── pom.xml                                  父 POM（agent-squad）
├── base/                                    地基层：无具体业务实现，纯技术与跨服务契约
│   ├── pom.xml                              squad-base
│   ├── squad-common/                        ApiResult、ApiCode、异常、CurrentUserContext、PageVO、IdentityAssertion、UUIDUtils
│   └── squad-contracts/                     跨服务 DTO/枚举/Port 契约（IAM 契约、Release 快照契约、Retrieval 检索契约）
├── domains/                                 业务域层：纯 jar（无启动类）
│   ├── domain-iam/                          用户、租户、角色、菜单、权限路由与裁决
│   ├── domain-config/                       Model、MCP、Tool、Agent 草稿与发布、TenantConfig、Skill 管理、凭据
│   ├── domain-chat/                         会话、消息流、SSE、HITL、TurnLease、聊天文件
│   ├── domain-agent/                        AgentScope 引擎、AgentRuntimeRegistry、工具/MCP 客户端、中间件、Langfuse Tracing
│   ├── domain-knowledge-mgmt/               知识库/文档/切片元数据 CRUD、索引任务提交与查询
│   ├── domain-knowledge-ingest/             文档解析、切片、Embedding、写向量库、Watchdog
│   ├── domain-knowledge-search/             只读向量召回与重排（实现 RetrievalPort）
│   └── domain-monitor/                      模型调用日志发射与聚合统计查询
└── apps/                                    运行部署层：薄启动壳（Application + application.yml）
    ├── app-gateway/                         base/*
    ├── app-runtime/                         domain-chat + domain-agent + domain-knowledge-search + domain-monitor(发射)
    ├── app-admin/                           domain-iam + domain-config + domain-knowledge-mgmt + domain-monitor(查询)
    └── app-worker/                          domain-knowledge-ingest + domain-chat(清理) + domain-monitor(落库)
```

---

## 三、一库单 Schema 数据库设计（`agent_squad` / `squad`）

- 物理库：1 个 PostgreSQL 库 `agent_squad`
- 逻辑 Schema：统一为单 Schema **`squad`**（连接串 `currentSchema=squad,public`，兼容 `public` 中的 `pgvector` 扩展）
- 逻辑写权矩阵（每张表唯一写服务，跨域只保留逻辑业务 ID、不建硬外键）：
  - **IAM 表**（`sq_tenant`、`sq_user`、`sq_role`、`sq_menu`、`sq_permission*`、`sq_rbac*`）：仅 `app-admin` 写
  - **配置与发布表**（`sq_model_config`、`sq_mcp_server*`、`sq_tool*`、`sq_agent*`、`sq_tenant_config`、`sq_skill*`）：仅 `app-admin` 写，`app-runtime` / `app-worker` 只读
  - **运行时表**（`sq_chat_conv`、`agentscope_*`、`sq_turn_lease`、`sq_chat_file`）：`app-runtime` 写（过期文件清理由 `app-worker` 标记）
  - **知识库与向量表**（`sq_knowledge`、`sq_knowledge_doc`、`sq_knowledge_segment`、`sq_knowledge_index_task`）：`app-admin` 写元数据与建任务，`app-worker` 写切片向量与推进状态，`app-runtime` 只读召回
  - **监控日志表**（`sq_model_call_log`）：异步/批量写入，`app-admin` 只读统计

---

## 四、核心跨服务协同与故障恢复

1. **配置发布 → 运行时热更新**：`app-admin` 发布/激活 Release 后，通过 `@TransactionalEventListener` 递增 Redis 版本键 `squad:runtime:release-version:{tenantId}`；`app-runtime` 的 `AgentRuntimeRegistry` 比对版本号按需重装快照，不反向 RPC 调 `app-admin`。
2. **管理端权限鉴权**：`domain-iam` 权限白名单外置为配置项；授权变更通过 `squad:rbac:permission-version` 失效缓存。
3. **向量库异步入库与在线召回**：`app-worker` 通过乐观锁条件更新（禁 `FOR UPDATE`）抢占 `PENDING` 任务，`KnowledgeIndexWatchdog` 兜底超时重试；`app-runtime` 通过 `KnowledgeSearchPort` 只读召回。
4. **模型调用日志解耦**：运行时与 Worker 异步发射日志，不阻塞对话与索引主链路。

---

## 五、前端 `web/workbench` 同步拆分

将 `features/management` 拆分为公共壳 + 5 个业务域，与后端 1:1 映射：
- `layouts/management/`（`ManagementShell`、侧栏、通用管理样式）
- `features/iam/`（租户、用户、角色、权限）
- `features/agent-studio/`（Model、MCP、Tool、Agent、TenantConfig）
- `features/knowledge/`（知识库、文档、切片、索引任务）
- `features/skill/`（技能包与版本）
- `features/monitor/`（模型调用监控）

---

## 六、五步渐进实施计划

1. **Step 1（本步）**：数据库收敛为单 Schema `squad`（解除跨域硬外键） + 抽离 `server/base/`（`squad-common`、`squad-contracts`）并清理 `common` 枚举污染 + 权限白名单配置化。
2. **Step 2**：在 `server/domains/` 拆出业务域模块，拆解配置面胖 Service。
3. **Step 3**：在 `server/apps/` 组装 `app-gateway` / `app-runtime` / `app-admin` / `app-worker`，接入 Release 版本键刷新与 `tools/services.py` 更新。
4. **Step 4**：前端 `features/management` 按业务域拆分并对齐 API 路由与 `api/openapi.json`。
5. **Step 5**：更新 `AGENTS.md` 与端到端验证。
