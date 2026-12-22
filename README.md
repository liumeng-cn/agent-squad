# Agent Squad

Agent Squad 是基于 **AgentScope Java (`2.1.0-BETA1`)** 的多智能体运行技术底座与 Web 工作台，覆盖多租户与 RBAC 权限管理、模型 / MCP / 工具 / Agent 动态配置与发布定格、知识库文档解析与 `pgvector` 向量检索、技能包管理、多模态连续对话与 SSE 实时事件流、运行中提问交互（HITL / `ask_user`）以及模型调用监控与 Langfuse 分层链路观测。

> 当前处于本地开发与迭代验证阶段，尚未用于生产环境发布。

## 技术栈

| 分层 | 技术选型 |
| --- | --- |
| 后端框架 | Java 21、Spring Boot 3.5.6、Spring Cloud 2025.0.0、Spring Cloud Gateway、MyBatis-Plus 3.5.18 |
| Agent 运行时 | AgentScope Harness `2.1.0-BETA1`（官方 PostgreSQL 存储与原生 Session/Journal） |
| 数据与中间件 | PostgreSQL 18 + `pgvector`（`15432`）、Redis 7（`16379`）、Langfuse（链路观测） |
| 前端工作台 | Vue 3.5、TypeScript 5.9、Vite 7、Pinia 3、Vue Router 4、Element Plus（Node.js 22+） |

## 架构概览

### 1. 后端三层单向架构（`apps → domains → base`）

代码按职责严格单向分层：
- **`base/`**：基础通用层（通用响应、异常、跨服务契约），不依赖任何业务域。
- **`domains/`**：纯领域能力层（Model、Mapper、Service、运行时编排），不包含 HTTP Controller，由多个服务按需复用；各模块数据模型统一收敛在 `model/{po,dto,vo,bo}` 下。
- **`apps/`**：独立部署与入口层，直接承载各自的启动类、Controller、Filter、定时任务与 Web 配置；四个服务统一扁平化放置在 `com.agentsquad.squad` 根包下，并拥有各自独立的 `context-path`（网关直通透传，不做 `StripPrefix`）：

| 服务 | 端口 | `context-path` | 启动类 | 职责与核心能力 |
| --- | --- | --- | --- | --- |
| `app-gateway` | `18081` | `/gateway` | `GatewayApplication` | 统一路由、JWT + Redis 会话认证、HMAC 内部身份签名、管理接口权限校验（WebFlux） |
| `app-runtime` | `18082` | `/runtime` | `AgentSquadV2Application` | 高频在线对话、SSE 事件流、HITL、TurnLease 分布式租约、聊天文件、AgentScope 编排与在线向量召回（3 个对话 Controller） |
| `app-admin` | `18083` | `/admin` | `UserApplication` | 低频控制面：企业/用户/角色/菜单/权限（IAM）、模型/MCP/工具/Agent 配置与发布、知识库元数据、技能包与监控查询（15 个管理 Controller） |
| `app-worker` | `18084` | `/worker` | `WorkerApplication` | 离线重任务：知识库文档解析/分段/向量化入库看门狗（`KnowledgeIndexWatchdog`）、过期聊天文件清理（`ChatFileCleanupJob`），不暴露业务 HTTP 接口 |

- **跨进程配置热刷新**：`app-admin` 修改模型配置后刷新 Redis 版本键（`squad:runtime:model-version:{tenantId}`），`app-runtime` 在命中本地运行时缓存前校验版本号实现自动重建。

### 2. 单库单 Schema 与统一表命名

- 全系统使用单个 PostgreSQL 库（`agent_squad`）与单个业务 Schema（`squad`，JDBC 配置 `currentSchema=squad,public` 以兼容 `pgvector`），通过逻辑单服务写归属隔离变更，不设跨域硬外键。
- 全仓仅维护唯一最新全量建表脚本 **`deploy/db/init.sql`**（共 **35 张表**），**32 张业务表**按业务域前缀 `sq_<domain>_<entity>` 统一命名，另含 **3 张 AgentScope SDK 内置表**：
  - `sq_iam_*`（11 张）：企业、用户、角色、菜单、权限、路由、授权版本与审计日志
  - `sq_cfg_*`（11 张）：企业配置、模型、MCP、工具、Agent 版本与发布快照；其中 Agent 关联关系统一收口为 2 张多态表——草稿绑定表 `sq_cfg_agent_version_binding`（通过 `target_type` 区分 `TOOL` / `SUBAGENT` / `SKILL`）与发布定格明细表 `sq_cfg_agent_release_item`
  - `sq_chat_*`（3 张）：对话目录、聊天文件、Turn 分布式执行租约
  - `sq_knowledge*`（4 张）：知识库、文档节点、切片（含 `VECTOR(1024)` 与 HNSW 索引）、索引任务
  - `sq_skill*`（2 张）：技能包目录与版本历史
  - `sq_mon_*`（1 张）：模型调用监控明细
  - `agentscope_*`（3 张）：AgentScope SDK 持久化表（`agentscope_store`、`agentscope_sessions`、`agentscope_snapshots`）

## 仓库目录结构

```text
agent-squad/
├── server/
│   ├── base/                      # 基础层（不依赖任何业务域）
│   │   ├── squad-common/          # ApiResult、ApiCode、通用异常、IdentityAssertion 与工具
│   │   └── squad-contracts/       # 跨服务 Feign 契约、IAM/RBAC 枚举与模型
│   ├── domains/                   # 纯领域能力层（8 个按业务边界拆分的领域模块，无 Controller）
│   │   ├── domain-shared/         # 跨域端口接口、共享 BO、文件存储适配与公共配置
│   │   ├── domain-iam/            # 企业、用户、角色、菜单、权限与鉴权裁决
│   │   ├── domain-config/         # 模型、MCP、工具、Agent 配置、统一绑定与发布定格
│   │   ├── domain-agent/          # AgentScope 运行时装配、工具/MCP 执行与追踪
│   │   ├── domain-chat/           # 会话、SSE、HITL、TurnLease 与聊天文件
│   │   ├── domain-knowledge/      # 知识库元数据、文档解析/分段/向量化与召回
│   │   ├── domain-skill/          # 技能包安装、版本管理与文档读取
│   │   └── domain-monitor/        # 模型调用日志采集与监控聚合查询
│   └── apps/                      # 部署入口层（统一扁平包 com.agentsquad.squad.*）
│       ├── app-gateway/           # 18081 (/gateway) — GatewayApplication + 鉴权/路由/控制器
│       ├── app-runtime/           # 18082 (/runtime) — AgentSquadV2Application + 对话控制器
│       ├── app-admin/             # 18083 (/admin)   — UserApplication + 15 个管理面控制器
│       └── app-worker/            # 18084 (/worker)  — WorkerApplication + 定时任务
├── web/workbench/                 # Web 工作台前端（5173，Vite 代理 /gateway /admin /runtime）
│   └── src/
│       ├── layouts/management/    # 管理台公共壳、样式、通用表格/弹窗/编辑器骨架
│       └── features/              # 按业务域分包：auth / user / chat / iam / agent-studio / knowledge / skill / monitor
├── api/                           # OpenAPI 协议契约（openapi.json）
├── deploy/
│   ├── compose.local.yml          # 本地 PostgreSQL (pgvector) + Redis 编排
│   └── db/
│       ├── init.sql               # 唯一最新全量建表与种子数据脚本（35 张表）
│       └── management-bootstrap.sql # 管理员角色显式授权脚本
├── docs/                          # 架构设计、部署指南与测试报告（导航见 docs/README.md）
└── tools/                         # 本地一键启停脚本（services.py）与 SQL/安全检查工具
```

## 本地快速启动

```bash
# 1. 启动本地中间件（PostgreSQL 15432 + Redis 16379）
cp deploy/.env.local.example .local/.env   # 按需填入本地密码
docker compose --env-file .local/.env -f deploy/compose.local.yml up -d

# 2. 初始化数据库（首次建库）或清空重建开发库
python3 tools/services.py init-db
# 如需清空旧 Schema 并按最新 deploy/db/init.sql 重建：
# python3 tools/services.py rebuild-db

# 3. 构建并一键启动四服务（admin/runtime/worker/gateway）与前端工作台（5173）
python3 tools/services.py start
```

常用运维命令：

```bash
python3 tools/services.py status            # 查看各服务 PID 与端口监听状态
python3 tools/services.py restart           # 重新打包并重启全部服务
python3 tools/services.py start --skip-build # 跳过 Maven 打包直接启动已有 jar 与前端
python3 tools/services.py stop              # 优雅停止全部服务
```

启动完成后访问 <http://127.0.0.1:5173/login>（本地注册/登录固定验证码为 `8888`）。首次注册账号后如需授予平台管理员角色，按 `deploy/db/management-bootstrap.sql` 执行授权即可。

## 常用验证命令

```bash
# 后端全量编译与单测
mvn -f server/pom.xml -B -ntp -DskipTests compile
mvn -f server/pom.xml -B -ntp test

# 前端构建与单测
cd web/workbench && npm run build && npm run test

# SQL 并发规范检查（严禁 FOR UPDATE）
python3 tools/check_sql_concurrency.py
```

## 文档与规范入口

- **协作与编码规范**：[AGENTS.md](AGENTS.md)
- **架构重构设计方案**：[architecture-refactor-plan.md](docs/management/architecture-refactor-plan.md)
- **全仓文档总导航**：[docs/README.md](docs/README.md)
- **本地部署与排查**：[local-deployment.md](docs/guides/local-deployment.md)
- **核心设计文档**：
  - [用户注册与网关认证](docs/guides/user-auth.md)
  - [Agent 配置与发布定格设计](docs/management/agent-config-design.md)
  - [原生对话交互实现与验收](docs/runtime/chat-interactions-20261116.md)
  - [用户提问交互（ask_user）](docs/runtime/user-interactions.md)
  - [Langfuse 分层追踪](docs/runtime/v2-langfuse.md)
