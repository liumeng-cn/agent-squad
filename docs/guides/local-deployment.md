# Agent Squad V2 本地部署指南

本文面向 **Agent Squad V2 本地开发与验证环境**，覆盖从基础中间件到前后端服务的完整部署流程。**不适用于生产部署**（生产发布尚未批准，历史 V1 MySQL 部署手册已归档过期）。

---

## 一、全景依赖与端口

| 组件 | 地址 | 容器名 / 位置 | 镜像 / 说明 | 必需性 |
| --- | --- | --- | --- | --- |
| PostgreSQL | `127.0.0.1:15432` | 容器 `squad-postgres` | `pgvector/pgvector:pg18-trixie`，库 `agent_squad`，用户 `squad` | 必需 |
| Redis | `127.0.0.1:16379` | 容器 `squad-redis` | `redis:7-alpine`，开启 AOF 持久化 | 必需 |
| Langfuse 观测 | `127.0.0.1:13000`（MinIO `19090`） | `deploy/langfuse/` | V2 默认观测目标 | 可选 |
| AgentScope Studio | `127.0.0.1:13001` | `deploy/agentscope-studio/` | 备用观测工具，当前不接收 V2 Trace | 可选备用 |
| LM Studio | `127.0.0.1:1234/v1` | 本机应用（非容器） | 默认模型 `qwen/qwen3.6-35b-a3b`，**对话功能前置依赖** | 对话必需 |
| user-server | `127.0.0.1:18083` | 本机 Java 进程 | 用户注册与 RBAC 权限服务 | 必需 |
| v2-server | `127.0.0.1:18082` | 本机 Java 进程 | 对话 / SSE / Agent 配置核心服务 | 必需 |
| gateway | `127.0.0.1:18081` | 本机 Java 进程 | 网关与认证入口（JWT + Redis） | 必需 |
| web workbench | `127.0.0.1:5173` | 本机 Vite 进程 | Web 工作台前端 | 必需 |

所有端口仅绑定回环地址 `127.0.0.1`，不对外网暴露。

## 二、前置条件

- JDK 21+（后端构建与运行）
- Maven（`start` 默认执行 `mvn package`）
- Node.js 22（前端 Vite / npm）
- Docker Desktop（PostgreSQL、Redis、可选观测组件）
- LM Studio（本机启动并加载模型，开启 OpenAI 兼容服务 `127.0.0.1:1234/v1`；不启动则对话功能不可用）

## 三、分步部署流程

### 步骤 1：拉起 PostgreSQL + Redis

```bash
cp deploy/.env.local.example .local/.env
# 编辑 .local/.env，填入 SQUAD_PG_PASSWORD 与 SQUAD_REDIS_PASSWORD
docker compose --env-file .local/.env -f deploy/compose.local.yml up -d
```

- `.local/` 已被 Git 忽略，本地开发库密码直接配置即可，不涉及生产凭据。
- 编排显式复用命名卷 `squad-postgres-data` / `squad-redis-data`：本机已有同名卷时无缝接续，**不会丢失既有数据**。
- 容器名固定为 `squad-postgres` / `squad-redis`，与 `tools/services.py` 的依赖检查保持一致。

### 步骤 2：初始化数据库（仅全新库）

全新库执行一次即可建齐 `squad_user`（用户 / RBAC）与 `squad_chat`（对话 / AgentScope 存储 / Agent 配置）两套 schema：

```bash
psql -h 127.0.0.1 -p 15432 -v ON_ERROR_STOP=1 -U squad -d agent_squad -f deploy/db/v2-init.sql
```

- 脚本全部使用 `CREATE ... IF NOT EXISTS`，不会删除、清空或覆盖已有表数据。
- **绝不对已有数据的本地库擅自删表或重建**；结构演进由基线脚本与用户决定，不在部署流程中自动清库。
- 如仅需初始化用户 schema，也可使用 `./tools/services.sh init-db`。
- `./tools/services.sh rebuild-chat-db` 仅用于显式重建开发库聊天表（含 DROP），存在破坏性风险，日常禁止随意执行。

### 步骤 3：可选启动 Langfuse 观测

V2 默认观测目标为 Langfuse（`http://127.0.0.1:13000`），详细接入说明见 `deploy/langfuse/README.md`：

```bash
python3 deploy/langfuse/local.py status
python3 deploy/langfuse/local.py up
python3 deploy/langfuse/local.py stop
```

- 新建实例预置账号：`admin@local.agentsquad.test` / `Langfuse-local-2026!`；已有数据卷不重置账号或数据。
- OTLP 上报地址为 `http://127.0.0.1:13000/api/public/otel/v1/traces`，认证密钥保存在被 Git 忽略的 `.local/langfuse/.env`。
- 不启动 Langfuse 不影响对话主流程，仅缺少链路观测。

### 步骤 4：启动 V2 前后端服务

```bash
./tools/services.sh start          # 构建（mvn package）并依次启动四个服务
./tools/services.sh status         # 查看各服务 PID 与端口状态
./tools/services.sh stop           # 停止脚本管理的服务，不终止未知进程
./tools/services.sh restart        # 先停后启
./tools/services.sh start --skip-build   # 复用已构建 jar，跳过 Maven 构建
```

- 启动顺序：user-server(18083) → v2-server(18082) → gateway(18081) → web(5173)，每个服务通过健康检查后才启动下一个。
- 启动前会检查 PostgreSQL(15432) 与 Redis(16379) 是否就绪，未就绪直接报错退出。
- 端口为脚本内**固定默认值** 18083 / 18082 / 18081 / 5173；端口被未知进程占用时拒绝启动，不抢占。
- 支持 `SQUAD_STATE_DIR` 环境变量指定日志与 PID 目录（默认 `.local/auth`）；应用运行参数统一由各服务 `application.yml` 提供。
- 首次启动前端会自动执行 `npm ci`；macOS 下启动完成后自动打开 iTerm2 窗口跟踪后端日志。

### 步骤 5：注册首个账号与授予管理员权限

1. 访问 <http://127.0.0.1:5173/v2/login>，本地注册 / 登录使用固定验证码 **`8888`**。
2. 如需管理平台权限，为已注册账号显式授予平台管理员角色：

```bash
psql -h 127.0.0.1 -p 15432 -U squad -d agent_squad -v manager_phone=手机号 -f deploy/db/management-bootstrap.sql
```

该脚本仅更新已有账号的角色绑定与 RBAC 版本，不创建账号、不修改密码，也不会在应用启动时自动执行。

## 四、常见问题排查

| 现象 | 原因与处理 |
| --- | --- |
| 启动报「端口 xxxx 已由未知进程占用」 | 用 `lsof -i :端口` 确认占用进程，自行决定是否停止；脚本不会终止未知进程 |
| `docker compose up` 报容器名 `squad-postgres` 已存在 | 本机已有同名容器（可能来自旧编排）。先 `docker ps -a` 确认归属，复用或经确认后移除，不要盲目删除数据卷 |
| 对话请求失败 / 模型无响应 | 检查 LM Studio 是否已启动、模型 `qwen/qwen3.6-35b-a3b` 是否加载、`127.0.0.1:1234/v1` 服务是否开启 |
| 服务启动报「PostgreSQL / Redis 未就绪」 | 先完成步骤 1，`docker compose ... ps` 确认容器健康后再 `start` |
| 想重置数据库 | **不擅自清库**。已有数据的本地库不得随意删表重建；确需重置时由用户明确决定后再操作 |
| 登录后无管理平台入口 | 账号未授予管理员角色，执行步骤 5 的 `management-bootstrap.sql` 后重新登录 |