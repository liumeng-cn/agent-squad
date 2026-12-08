# Agent Squad

Agent Squad 是基于 **AgentScope Java (`2.1.0-BETA1`)** 的多智能体运行底座与 Web 工作台。平台提供多用户认证与权限隔离、动态配置与发布定格（MCP → Tool → Sub → Master）、连续对话与 SSE 实时事件流、运行中提问交互（`ask_user`）以及 Langfuse 分层链路观测。

> 当前处于本地开发与迭代验证阶段，**尚未批准生产发布**。最新真实场景验收结论与待修复缺陷见 [2026-11-28 真实场景功能测试报告](docs/testing/2026-11-28-真实场景功能测试报告.md) 与 [功能缺陷根因排查存档](docs/testing/2026-11-28-功能缺陷根因排查存档.md)。

---

## 技术栈

| 分层 | 技术选型 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.5.6、Spring Cloud 2025、Spring Cloud Gateway、MyBatis-Plus 3.5.18 |
| Agent 运行时 | AgentScope Harness `2.1.0-BETA1`（固定版本，官方 PG 存储与原生 Session/Journal） |
| 数据与中间件 | PostgreSQL（端口 `15432`）、Redis（端口 `16379`）、Langfuse（链路观测） |
| 前端 | Vue 3、TypeScript、Vite、Pinia、Vue Router、Element Plus（Node.js 22） |

---

## 仓库目录结构

```text
agent-squad/
├── server/                 # V2 后端主业务模块（Maven 多模块）
│   ├── common/             # 跨模块共享枚举、异常、ApiResult 与通用工具
│   ├── gateway/            # 网关与认证入口（18081，JWT + Redis + HMAC 内部签名）
│   ├── user/               # 用户与 RBAC 权限服务（user-api / user-server，18083）
│   └── v2-server/          # 核心业务服务（18082，对话/SSE/交互/动态 Agent 与工具配置/Langfuse）
├── web/workbench/          # Web 工作台前端（5173）
├── examples/               # 独立可运行示例模块（不参与主业务构建与部署）
│   └── reactor/            # Project Reactor 示例
├── api/                    # OpenAPI 与协议契约（逐步向 V2 收敛）
├── deploy/                 # V2 部署与观测辅助配置（Gateway Dockerfile、PG 授权、Langfuse、Studio）
├── docs/                   # 分类整理的项目文档，完整导航见 docs/README.md
│   ├── guides/             # 现行使用与开发指南
│   ├── management/         # 管理平台与 RBAC / Agent 配置设计
│   ├── runtime/            # 运行时、对话交互、PG 存储与 Langfuse 观测
│   ├── testing/            # 验收测试报告与根因排查存档
│   ├── research/           # AgentScope 存储等专项调研
│   ├── brand/              # 品牌图标生成脚本与历史图标归档
│   └── archive/            # V1 历史文档与 V2 早期过程记录归档
├── tools/                  # 一键启停脚本、并发/安全检查与隔离验证工具
└── archive/                # 已归档的 V1 后端、MySQL 部署/迁移脚本与旧验证工具
```

---

## 本地启动（V2）

本地需先启动 **PostgreSQL (`15432`)** 与 **Redis (`16379`)**。完整配置、环境变量与多实例说明见 [用户注册与网关认证](docs/guides/user-auth.md)。

```bash
# 0. 首次在全新机器拉起基础中间件（PostgreSQL + Redis）
cp deploy/.env.local.example .local/.env   # 编辑填入本地密码
docker compose --env-file .local/.env -f deploy/compose.local.yml up -d

# 1. 查看当前服务与端口状态（首次运行会生成 .local/auth/config.json）
./tools/services.sh status

# 2. 全新库一键初始化（squad_user + squad_chat 全量基线，不删库清表）
psql -v ON_ERROR_STOP=1 -U squad -d agent_squad -f deploy/db/v2-init.sql
# 或仅初始化用户 schema：./tools/services.sh init-db

# 3. 构建并一键启动 user-server(18083)、v2-server(18082)、gateway(18081)、workbench(5173)
./tools/services.sh start

# 常用运维命令
./tools/services.sh stop
./tools/services.sh restart
./tools/services.sh start --skip-build
```

启动完成后访问登录页：<http://127.0.0.1:5173/v2/login>（本地注册/登录固定验证码为 `8888`）。

---

## 常用验证命令

```bash
# 后端单元测试（仅构建主业务模块）
mvn -f server/pom.xml -B -ntp test

# 独立编译示例模块
mvn -f examples/reactor/pom.xml -B -ntp compile

# 前端单测与生产构建
npm --prefix web/workbench test
npm --prefix web/workbench run build

# 工程静态检查（SQL 并发约束、运行安全、测试报告审计）
python3 tools/check_sql_concurrency.py
python3 tools/check_runtime_safety.py
python3 tools/audit_test_reports.py
```

---

## 文档与规范入口

- **开发与协作规范**：[AGENTS.md](AGENTS.md)（MVC 贫血分层、`@Resource` 字段注入、无内部类、禁止 `FOR UPDATE`、`ApiResult` 统一响应等）
- **全仓文档总导航**：[docs/README.md](docs/README.md)
- **核心现行设计**：
  - [用户注册与网关认证](docs/guides/user-auth.md)
  - [Agent 配置与发布定格设计](docs/management/agent-config-design.md)
  - [原生对话交互实现与验收](docs/runtime/chat-interactions-20261116.md)
  - [用户提问交互（ask_user）](docs/runtime/user-interactions.md)
  - [V2 Langfuse 分层追踪](docs/runtime/v2-langfuse.md)
