# 服务分层评审：gateway / server / user / common

> 结论先行：**当前分层不合理，属于「按技术角色切了一刀、剩下全塞进一个模块」的半拆分状态**。
> 但问题主要不在「少拆了几个微服务」，而在**命名维度混乱、拆分标准不一致、权限中心反向耦合**。
> 建议先做模块内分包与配置化（阶段 0/1），不要现在就拆更多进程。

---

## 一、现状还原

`server/pom.xml` 是 reactor 父 POM（`<packaging>pom</packaging>`），下挂 4 个 module：

| 模块 | artifactId | 类数 | 运行形态 | 实际职责 |
| --- | --- | --- | --- | --- |
| `common` | `common` | 21 | jar 依赖 | ApiResult / ApiCode、异常、CurrentUserContext、枚举（含 PermissionCode） |
| `gateway` | `gateway` | 20 | 进程 18081 | SCG WebFlux：登录会话、JWT、身份头、权限过滤、静态路由 |
| `user` | `user` | — | 聚合 POM | 下挂 `user-api`（12 类 Feign 契约 / DTO）与 `user-server`（47 类，进程 18083） |
| `v2-server` | `v2-server` | 336 | 进程 18082 | Agent 运行时、Chat、文件、模型/工具/MCP 配置、知识库、技能、模型监控、索引任务 |

所以「gateway / server / user / common」其实是**三个进程 + 两个共享 jar + 一个聚合 POM**混在一个列表里：

```
server/                     ← reactor 根（不是服务）
├── common/                 ← 共享库
├── gateway/                ← 进程 A
├── user/                   ← 聚合 POM
│   ├── user-api/           ← 共享库（Feign 契约）
│   └── user-server/        ← 进程 B（squad_user schema）
└── v2-server/              ← 进程 C（squad_chat schema，336 类）
```

数据库边界是清晰的（`squad_user` / `squad_chat`），网络边界也清晰（18081 → 18082 / 18083），
**不清晰的是代码模块的划分维度**。

---

## 二、具体问题

### 1. 命名把「构建层级」和「运行层级」混在一起
- `server` 既是目录名又是父 POM 的 artifactId，看起来像一个服务；
- `v2-server` 用版本号当模块名，实际是「除用户域之外的全部业务」；
- `user` 是聚合 POM，与 `common`/`gateway` 不在同一维度。

新人看到这四个名字，无法推断哪个可以独立部署。

### 2. 拆分标准不一致，导致新增业务域没有落点
`user` 按业务域拆了 `api` / `server`；其余全部按技术职责在 `v2-server` 内部拆
（`controller` 15 / `service` 26 / `po` 25 / `mapper` 25 / `dto` 26 / `vo` 59 / `bo` 43 / `enums` 33 / `config` 17）。

`AGENTS.md` 规定「先按模块分包，模块内再按技术职责分包」，但 `v2-server` 内部只有 `agent`、`file` 两个业务子包，
`controller` 一个包里塞了 15 个控制器，涵盖 Agent 配置、Chat、文件、知识库、技能、监控。
本次移植的 7 个控制器 + 83 个类全部继续落进这个包，**336 → 400+ 类，边界继续稀释**。

### 3. 权限链路反向耦合（最实质的痛点）
- 网关 `PermissionFilterFactory` 每次管理请求都同步 Feign 调 `user-server` 的 `/internal/users/permission-check`，3 秒超时；
- `PermissionService.checkPermission` 中硬编码 v2 接口组白名单
  `List.of("/models", "/agents", "/tools", "/mcp-servers", "/tenant-config", ...)`；
- v2 接口的路由规则表 `sq_permission_route` 存在 `squad_user`，由 `user-server` 裁决。

结果是：**每加一组业务接口，都要改 v2 模块 + user 模块 + 三份 DDL + 网关白名单**。
本次新增知识库/技能/监控时正是这样：白名单从 5 项扩到 12 项，三份 DDL 各补 27 条路由规则。
业务模块的演进被权限中心牵着走，这是分层反了，不是数据库分错了。

### 4. `common` 承担了不属于它的业务语义
`PermissionCode`、`RbacOperation`、`MenuType` 等用户域枚举放在 `common`，
`v2-server` 依赖 `common` 就间接依赖了用户域概念。按规范「跨模块共享枚举放 common」是对的，
但这些枚举只被 `user` / `gateway` 使用，应属用户域契约，而非全平台公共类型。

### 5. 运行时与配套能力同进程部署
`v2-server` 同时承担：
- 低延迟运行时链路（Chat SSE、Agent 编排、SSE 事件流）；
- 后台任务型负载（知识库索引轮询、看门狗、模型调用日志落库）；
- 读多写多的管理查询（监控聚合、文档/切片浏览）。

索引任务与监控聚合的负载特征、发布节奏与 Agent 运行时完全不同，放在一个进程里会互相抢线程池与连接池。

---

## 三、为什么不建议现在拆微服务

当前是 3 进程 + 1 PostgreSQL + 1 Redis 的本地研发规模，且：
- 网关鉴权是**同步 Feign 调用**，服务数增加会放大这条链路的故障面；
- 业务写操作依赖单库事务（条件更新 / revision），拆服务后要引入分布式一致性；
- `api/openapi.json`、三份 DDL、权限规则表已经是四份需要同步的契约，再拆进程会让契约同步成本翻倍。

**优先做「模块化单体」**：先在一个进程内把业务边界立起来，将来拆进程只是换部署单元。

---

## 四、建议方案（分阶段）

### 阶段 0：命名、分包与配置化（低风险，可立即做）
1. 父 POM artifactId 改为 `agent-squad-parent`（目录 `server/` 保留，避免大范围路径变更），文档明确 reactor 根与部署单元的区分；
2. `v2-server` 内部改为**业务域优先**分包，技术分层下沉到域内：
   ```
   com.agentsquad.squad.v2
   ├── agent/        运行时编排、工具、中间件、追踪
   ├── chat/         会话、消息、SSE、文件
   ├── config/       模型、MCP、工具、Agent 配置与发布
   ├── knowledge/    知识库、文档、切片、索引任务、向量库
   ├── skill/        技能包与版本
   └── monitor/      模型调用日志、统计
   ```
   每个域自带 `controller/service/po/mapper/dto/vo/bo/converter`，与 `AGENTS.md` 的「先按模块分包」一致；
3. 权限白名单配置化：改为 `management.v2-groups` 配置项，从 `PermissionService` 硬编码移出；
   新增接口只改 DDL 与配置，不改用户模块代码；
4. `common` 收敛为纯契约与工具（`ApiResult`、异常、上下文、工具），用户域枚举下沉到 `user-api`（或 `user-contract`）。

### 阶段 1：拆出 `business-server`（中等，需要新分支）
把知识库、技能、模型监控、向量库、索引任务从 `v2-server` 移到独立模块 `business-server`，
可先作为 `v2-server` 内的独立 Maven 模块（同进程），确认边界后再独立启动：
- 数据库继续使用 `squad_chat`，但表按域归属登记（新表已是 `sq_knowledge*`、`sq_skill*`、`sq_model_call_log`）；
- 网关新增 `/business-server/api/v2/**` 路由与权限组，权限规则表继续由 user 域统一裁决；
- Agent 运行时通过 `KnowledgeSearchTool` / `SkillDocumentTool` 改为本地接口调用（当前是同进程 Bean 注册）。

### 阶段 2：控制面 / 数据面分离（可选， long-term）
- `gateway` 只做认证、身份头与路由；权限规则由控制面下发到本地缓存，去掉每请求同步 Feign；
- `user-server` 升级为 `control-plane`（账号、租户、菜单、权限、配置发布）；
- `v2-server` 收敛为 `runtime`（Agent 编排、Chat、SSE）；`business-server` 作为配套域独立扩缩。

目标结构（阶段 2 视角）：

```
agent-squad/
├── platform/               共享层（无业务）
│   ├── common/             ApiResult / 异常 / 上下文 / 工具
│   └── contracts/          user-api、business-api（Feign / HTTP 契约）
├── gateway/                接入层
├── services/
│   ├── control-plane/      squad_user：账号、权限、菜单、配置
│   ├── runtime/            squad_chat：Agent 编排、Chat、文件
│   └── business/           知识库、技能、监控、向量库、索引任务
└── web/workbench/          管理台与对话工作台
```

---

## 五、本次分支已做的收敛

在不改运行形态的前提下，先补齐了阶段 0 中最容易腐化的部分：
- 把 7 个新接口组的权限白名单从硬编码扩到 12 项，并在文档中标注应配置化；
- 三份 DDL（`deploy/db/v2-init.sql`、`user-server` 的 `schema.sql` 与 `migration/V1__baseline.sql`）同步新增
  4 个菜单、10 个功能权限、27 条接口规则；
- `api/openapi.json` 同步 28 条路径与 27 个 schema，保证三端契约一致；
- 前端按现有 feature 结构新增 `model/business.ts` 与 `api/businessApi.ts`，页面复用 `ManagementShell` 与 studio 样式体系。

**下一步优先级**：阶段 0 的白名单配置化 > `v2-server` 业务域分包 > 阶段 1 的 `business-server` 拆分。
