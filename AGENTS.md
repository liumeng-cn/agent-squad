# Agent Squad 协作与开发约定

> 优先级说明：本文件定义本项目专有约束，并已与本机通用 Java（MVC 贫血模型）开发规范对齐；凡本文件显式声明的项目专有约定（如 `config.properties`、`ApiResult<T>`、禁 `FOR UPDATE`、本地开发配置豁免），均优先于通用模板。

---

## 一、项目定位与协作边界

- 本项目由用户个人独立研发，定位为基于 AgentScope Java 的多智能体运行技术底座。架构、代码、数据结构与验证方式可按目标主动调整，不为既有实现保留无价值的兼容层；重要变更需说明影响并验证。
- 必须保留现有远程 Git 关联；不得删除、覆盖或重置远程仓库配置。涉及远程地址、仓库迁移或解绑时，先由用户明确决定。
- 设计细化到用例步骤、请求响应字段、数据结构、状态转换、事务与故障恢复；不能只列组件名。
- `api/openapi.json` 定义传输契约：仅 `/api/v2/*` 与 `/gateway/api/v2/*` 为现行契约；`/api/v1/*` 为 V1 遗留待清理，不再新增接口。
- 本地实现与验证已获授权；真实模型、外部发布和生产系统操作仍按对应任务范围执行。
- **本地开发配置豁免**：本仓库面向本地开发与验证的 `application.yml` 中，本地数据库/Redis 测试账号密码允许直接保留在配置中以方便启动，不强制抽离为环境变量；生产与共享环境凭据严禁入库。
- 提交代码必须写简体中文提交信息。

---

## 二、Java 编码与 Spring 约定

- **分层与五段式流程**：采用可读的 `Controller → Service → Mapper` MVC 贫血模式（不增设空转发 `Repository` 层）。写操作遵循 **校验 → 前置查询 → 纯内存封装 → 短事务落库 → 事务提交后异步**，封装层严禁 IO。
- **严禁内部类**：所有 Java 类一律禁止声明内部类（含静态内部类、局部类、匿名内部类、内部 DTO、嵌套 `record`、配置辅助类），独立职责统一拆为顶层 `.java` 文件。
- **依赖注入与静态化**：
  - Spring 组件统一使用 `jakarta.annotation.Resource` 字段注入，禁用构造方法注入、禁用 `@RequiredArgsConstructor` / `@AllArgsConstructor` 隐式注入，**全局禁用 `ObjectProvider`**（普通业务对象的正常构造不受此限制）。
  - 无状态、不依赖 Spring Bean 的纯内存工具与胶水类（`Validator`、`Assembler`、`Converter`）优先设计为静态类（`public final class` + 私有构造器 + `static` 方法）；**新增 MapStruct 转换接口优先使用 `INSTANCE = Mappers.getMapper(...)` 静态单例**，不配 `componentModel = "spring"`；存量已注册为 Spring Bean 的 Converter 暂不顺手批量迁移。
- **格式、体积与可读性**：
  - 4 空格缩进，控制语句必带 `{}` 花括号，禁用通配符导入；单方法控制 ≤ 80 行，方法参数超过 5 个封装为语义明确的参数对象。
  - 按自然业务步骤分段，阶段间留恰好一个空行；一条语句承担单一清晰动作，复杂分支优先卫语句与显式循环，避免多层嵌套和炫技压缩；修改完成后须通读整类检查工整度。
- **中文注释与日志**：
  - 新增类写中文类注释（首行标题不加句号 + 空行 + 职责/边界说明）；对外 HTTP/RPC 接口方法标题控制在 10 字以内且不使用标点；关键业务步骤写简短中文注释说明“为什么”，不为 getter/setter 堆废话。
  - 引入 Lombok，日志统一使用 `@Slf4j` 与 `{}` 参数化输出；记录操作阶段、结果及必要标识（`traceId`、`taskId`、`jobId`、`operationId`、`commandId` 等），避免各层重复打堆栈与高频轮询刷屏；正常等待/取消不用 `ERROR`。
  - 严禁在日志中输出密钥、Cookie、密码、完整 Prompt/上下文或模型内部推理；入参与工具结果仅记录允许字段、摘要及大小。

---

## 三、模型与包结构

- **后端三层单向架构（`apps → domains → base`）**：
  - `server/base`：`squad-common`（通用响应 `ApiResult` / `ApiCode`、异常与工具）、`squad-contracts`（跨服务契约、IAM/RBAC 枚举与上下文模型）。
  - `server/domains`：按业务域拆分 8 个独立模块（`domain-shared`、`domain-iam`、`domain-config`、`domain-agent`、`domain-chat`、`domain-knowledge`、`domain-skill`、`domain-monitor`）。严禁反向依赖 `apps`，同级域间优先通过 `domain-shared` 端口接口与共享 BO 解耦。
  - `server/apps`：按流量与负载特征组装 4 个可部署服务：`app-gateway`（18081，高频网关鉴权与路由）、`app-runtime`（18082，高频对话执行与在线向量召回）、`app-admin`（18083，低频控制面：IAM + Agent/模型/工具/MCP/技能/知识库元数据 + 监控查询）、`app-worker`（18084，重计算异步任务：知识库解析切片向量化与文件清理）。跨进程模型配置变更由 `app-admin` 写 Redis 版本键通知 `app-runtime` 自动刷新。
- **前端按业务域分包（`web/workbench/src`）**：
  - `layouts/management`：管理台公共外壳（`ManagementShell.vue`、`management.css`）、跨模块通用弹窗/表格/分页/编辑器骨架及通用 composables。
  - `features/`：按业务域拆分为 `auth`、`user`、`chat`、`iam`、`agent-studio`、`knowledge`、`skill`、`monitor`，各域自持 `api/`、`model/`、`components/`、`views/`，避免再堆叠单一巨型管理目录。
- 根包统一为 `com.agentsquad.squad`，**先按模块分包**（`common`、`gateway`、`user.api`、`user.server`、`v2`），**模块内再按技术职责分包**；仅在 Agent 工具、MCP 等确有子职责时继续分包。
- 数据模型分包与后缀（统一归入各模块的 `model` 包下）：
  - `model.po`（`PO` 结尾）：物理表映射，使用 MyBatis-Plus `@TableName`；
  - `model.dto`（`DTO` 结尾）：HTTP 入参；`model.vo`（`VO` 结尾）：HTTP 返参；请求与响应统一使用带中文注释的普通 Java `class`；
  - `model.bo`（`BO` 结尾）：业务内部传递模型；
  - `converter`：PO/BO/DTO/VO 之间的 MapStruct 转换器，不掺杂业务判断与外部调用。
- 固定结构业务数据用强类型模型；动态工具参数、扩展配置与协议载荷仅在边界使用 `Map` 或 JSON。
- 工具类、枚举、异常、配置与观察器分别放在 `utils`、`enums`、`exceptions`、`config`、`observer`。
- **配置属性包（项目专有约定）**：配置映射类以 `Properties` 结尾，统一放在所属模块的 **`config.properties`**（覆盖通用 MVC 的顶层 `properties` 约定），每字段写中文注释；使用 Spring Boot 配置绑定，避免按 Bean 名引用；仅对运行中可安全重读的配置启用刷新。
- 若后续引入定时/后台任务，入口分别放在 `scheduler`、`poller`、`runner`，配置归入 `config.properties`，业务操作与事务留在对应 Service。
- Agent 定义、工具、MCP 与 SDK 扩展归入 `agent` 及其子包。业务流程在所属 Service 中直接调用 AgentScope 公开 API，不设置通用 AgentScope 包装层。

---

## 四、枚举、HTTP 响应与前端契约

- **枚举与有限值**：业务取值有限字段在 Java 后端使用枚举（至少声明中文 `desc` 字段及解析方法），在 TypeScript 前端使用字面量联合类型，禁用魔法字符串；通用异常与错误码放 `base/squad-common`，跨服务 IAM/RBAC 枚举与契约放 `base/squad-contracts`；`api/openapi.json`（`/api/v2/*`）中对应字段保持 `enum` 三端同步。
- **HTTP 统一响应**：
  - 所有业务 JSON 接口统一返回 `ApiResult<T>`（`code`、`data`、`msg`），成功码为 `0`，业务拒绝统一返回 HTTP 200 + `ApiCode`；HTTP 错误状态仅用于协议或服务故障。
  - 控制器直接返回 `ApiResult.success(data)`，异常处理返回 `ApiResult.error(ApiCode..., msg)`；不使用 `ResponseBodyAdvice` 自动包装。
  - 仅 SSE 事件流与文件下载保持原始结构；新增业务接口不得直接返回裸 DTO、临时 `Map` 或无内容响应。
  - 前端统一通过 `web/workbench/src/shared/http/http.ts` 解包 `data` 并按 `code` 判断成功/失败，业务代码不直接读取响应包装字段。

---

## 五、数据持久化、账号与并发约束

- **数据访问与 SQL 排版**：生产代码统一通过 Mapper 访问数据库（简单单表 CRUD 用 MyBatis-Plus `BaseMapper`，自定义、条件状态迁移、联表与批量操作写 Mapper XML）；XML SQL 按子句纵向对齐排版，`<foreach>` 入参必先判空，数值条件严禁写 `!= ''`。官方 AgentScope 持久化仅通过公开 SDK 接口接入，不自行手写业务 JDBC SQL。
- **单库单 Schema 与写归属**：全系统统一使用单个 PostgreSQL 库（`agent_squad`）与单个业务 Schema（`squad`，JDBC 配置 `currentSchema=squad,public` 以兼容 `pgvector`）。禁止新增跨域硬外键，逻辑上遵守单服务写归属（`app-admin` 写 IAM/配置/知识库元数据/技能；`app-runtime` 写对话/文件/租约/监控流水；`app-worker` 写文档切片/向量/索引任务与过期清理）。
- **账号权威**：登录账号以 `squad.sq_user` 为权威，当前采用手机号 + 验证码登录（本地固定 `8888`）与网关 JWT + Redis 认证；管理员角色通过 `deploy/db/management-bootstrap.sql` 显式授予，不在服务启动时自动覆盖。
- **数据库基线同步**：表与字段带中文注释，业务 ID 与存储主键分离，公共审计字段统一。表结构变更后须同步：
  - `app-admin`：`server/apps/app-admin/src/main/resources/db/schema.sql` 与 `migration/V1__baseline.sql`
  - `app-runtime`：`server/apps/app-runtime/src/main/resources/db/migration/V1__baseline.sql`
  - 整库全量脚本：`deploy/db/v2-init.sql`（连同 Mapper XML 与验证一并更新）
  - 未经用户明确要求，严禁执行真实库的删除、重建或清空；需要刷库 SQL 时只生成、校验文件。
- **数据库并发约束（严禁 `FOR UPDATE`）**：
  - 全仓生产代码、Mapper XML、迁移 SQL、脚本与测试夹具禁止使用 `FOR UPDATE`（含大小写、换行及 `NOWAIT`/`SKIP LOCKED` 等变体，禁止拼接绕过）。
  - 并发一致性使用版本号、带预期状态的条件更新、唯一约束与事务保证；条件更新影响行数不符预期时返回冲突，不默默覆盖。
  - 调整并发实现须核对事务、幂等、状态迁移与失败恢复语义；编写 SQL 后必须执行 `python3 tools/check_sql_concurrency.py` 验证。
