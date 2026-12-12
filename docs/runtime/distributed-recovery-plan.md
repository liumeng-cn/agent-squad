# agent-squad 本期方案：分布式 Turn 租约、跨实例中断与崩溃恢复

> 生成时间：2026-12-12
> 本轮性质：**只读核查 + 方案设计**，未修改任何业务代码、未执行任何数据库变更。
> 上位文档：`docs/runtime/concurrency-hitl-fullstack-plan.md`（全量核查与四阶段总方案，本期只取其中主题一）。
> **实施基线修正**：前端对话页已切换为 `web/workbench/src/features/chat/workspace/*`（路由指向 `ChatWorkspaceView.vue`），但仍复用 `composables/useChat.ts`、`api/chatApi.ts`、`model/chatTypes.ts`；本报告前端改动文件以 workspace 组件为准，管理台本期仍零改动。
> 核查基线：`AGENTS.md`、`api/openapi.json`(v0.2.1)、`V1__baseline.sql`、`deploy/db/v2-init.sql`、`tools/check_sql_concurrency.py` / `check_runtime_safety.py`；参考 `/Users/liumeng/work/pWork/agentscope-java/agentscope-service` 的 `TurnLeaseService` / `SessionTurnInbox` / `SessionTurnRunner` / `CoordinationStore`；SDK `agentscope-core` / `agentscope-harness` 2.1.0-BETA1。

---

## 0. 本期范围收敛（先划边界）

### 0.1 本期做（主题一，端到端闭环）

| # | 能力 | 交付形态 |
| --- | --- | --- |
| A1 | 分布式 Turn 排他租约（Fenced Turn Lease） | PG 权威账本 + Redis 快路径；`fenceToken` 围栏；心跳续租；租约冲突可感知 |
| A2 | 跨实例中断/取消信号 | 带围栏中断票据 + 本地执行句柄注册表，精准取消指定 `runId`/`turnId`，不误杀后续新 Turn |
| A3 | 进程崩溃/重启后状态自愈 | 后台扫描过期租约 → 扫描原生日志核对终态 → 未结束标中断并要求显式 `resume`，**绝不自动重放有副作用的工具调用** |
| A4 | 前端并发与故障态交互 | 冲突态占用提示/引导插话、停止异步过渡态、中断原因 + 未重放工具说明 + 显式恢复入口、多标签页协调 |
| A5 | 支撑性基座 | SSE `event:` + `Last-Event-ID`、`stopReason`/`lease` 快照字段、枚举三端同步、SQL 三处同步、v2-server 接入 Redis |

### 0.2 本期明确不做（下期「工具级安全审批与成本/风控熔断」）

- SDK Confirmation 通道 / `PermissionEngine` / `ChatApprovalService` / 审批卡片 **`ChatApprovalCard.vue`**；
- 预算与成本熔断（`SessionModelPolicy` / `SessionBudgetService`）、用量进度、预算阈值表单；
- SSRF 防护 / HTTP、MCP 工具超时与风控拦截 / `UrlSafetyValidator` / `McpCallGuard`；
- 管理台配置表单与发布快照回溯（审批策略、风险标识、预算阈值、风控提示）；
- 对应 3 张表 `sq_tool_approval` / `sq_agent_budget` / `sq_session_usage`，及 `ApprovalPolicy` / `RiskLevel` / `ApprovalDecision` 等枚举、`squad:v2:approval:*` / `squad:v2:budget:*` Redis Key。

**本期体量**：新增 2 张表、4 个枚举、3 个接口变更、约 18 个后端新增类 + 6 个前端改动文件（对照原方案 5 表 / 8 枚举 / 9 接口 / 4 阶段）。

### 0.3 避免下期返工的预留位（本期只留位置，不实现）

1. `StopReason` 枚举本期只定义 6 个值（`NORMAL` / `USER_STOP` / `CRASH_TAKEOVER` / `LEASE_LOST` / `LEASE_CONFLICT` / `RESUMED`），后续可追加 `BUDGET_*` / `APPROVAL_*` / `TOOL_*` 而不改 `ChatExecutionStatus`（保持 7 值）；
2. `SseEventType` 本期只定义 `SNAPSHOT` / `LEASE_CHANGED` / `INTERRUPT_ACCEPTED` / `TERMINAL` / `HEARTBEAT`，后续追加 `APPROVAL_*` / `BUDGET_EXCEEDED` / `TOOL_RISK_BLOCKED` 不破坏 `consumeChatStream` 的派发框架；
3. `ChatSessionVO` 新增 `stopReason` / `lease` / `interruptedHint` 为**可选字段**，下期再加 `approvals` / `usage` / `budget`；
4. `sq_turn_interrupt.reason` 的枚举 `InterruptReason` 本期只含 `USER_STOP` / `LEASE_LOST` / `CRASH_TAKEOVER`，字段本身可承载后续取值；
5. `TurnLeaseService` 的 `release/heartbeat/consume` 三重围栏条件（`fenceToken` + 预期 `status` + `version`）为下期审批挂起/预算熔断共用，本期一次做对。

---

## 1. 现状核查结论（本期相关部分）

### 1.1 后端已有能力（复用，不重写）

| 能力 | 位置 | 本期如何复用 |
| --- | --- | --- |
| 原生持久会话与分布式日志 | `ChatAgentFactory.java:66-68,120-123`（`JdbcDistributedStore` + `WorkspaceSessionLogStore`）、`ChatConvService.java:238-243` | 崩溃自愈靠 `SessionTurns.read(session.log()).latest()` 核对终态 |
| SDK 原生写租约可读取 | `ChatEventStreamService.java:71-75`、`ChatSessionConverter.java:113-120`、`ChatConvService.java:237-243` | **保持不替换**，本期只加执行准入层 |
| 执行与订阅解耦 / 幂等建档 | `ChatEventStreamService.java:33-69`、`ChatConvService.java:57-91`（`uk_chat_conv_user_conversation`） | 提交走原生持久命令，重试沿用 `convId`/`interactionId` |
| 插话（steer）与拒绝回退 | `ChatService.java:43-56`、`SteeringRejection` | 冲突时前端引导走 steer 的既有链路 |
| 停止带围栏 / 显式恢复 | `ChatService.java:77-82` → `AgentSession.interrupt(expectedRunId)`；`ChatService.java:87-92` → `resume(turnId)` | 复用 `runId` 围栏；`resume` 天然不重放未知结果工具 |
| 被动中断投影、正文不覆盖 | `ChatSessionConverter.java:113-120,166-176` | 扩展为写回 `stopReason`，保留 `incomplete` 不覆盖正文语义 |

### 1.2 后端漏洞（本期要修的 7 项）

- **V1-1 `synchronized (session)` 实质无效（最严重）**：`ChatService.java:59,89`、`ChatInteractionService.java:43`。`session` 来自 `ChatRuntimeService.openNative():68-74` 每次请求 `resolveAgent(conv).session(context)` **新建** `AgentSession`，锁对象每次不同，既跨不了实例也跨不了请求；`hasAcceptedTask` / `SessionTurns.read` / `cancelPending` 与 `session.submit()` 之间无互斥，可重复取消、重复提交。
- **V1-2 无准入层 Fenced Turn Lease**：全仓无 `coord`/`lease` 包、无 `TurnLeaseService`；`AgentRuntimeRegistry.java:61` 的 `ConcurrentMap` 只缓存编译后的 `HarnessAgent`。无 `instanceId` / `fenceToken` 概念；SDK `AgentSession.start()` 是对象级 `synchronized`（`AgentSession.java:117`），跨实例无效；原生 write lease 只保护日志写入，不构成「同一 Session 同时只有一个 Turn 执行」的准入约束。
- **V1-3 无本地执行句柄注册表，中断无法精准取消**：`ChatService.interrupt()` 只写 SDK Inbox 持久命令返回 `boolean accepted`，等持有实例轮询消费，**无法 cancel 正在跑的 `Mono/Flux` 模型流/工具流**。参考实现的 `CoordinationStore.requestFencedTurnInterrupt()` / `consumeTurnInterruptRequest()`（`CoordinationStore.java:55-72`）在本项目完全缺席。
- **V1-4 崩溃自愈绑在「下一次发送」路径**：唯一终态核对在 `ChatService.send():60-67`，用户不发消息就永远不触发；无 `scheduler`/`poller`/`runner` 包（AGENTS.md 已预留命名）、无过期租约扫描、不写回终态与原因。
- **V1-5 SSE 共享流是 JVM 内存态**：`ChatEventStreamService.java:24` `ConcurrentMap<String, Flux<ChatSessionVO>>`，`:46-56` 按 `userId:convId` `computeIfAbsent`，`:61-69` 每 500ms 各实例各轮询一份；`version()` 只含 `seq + inbox.seq + leaseActive`，**不含 fence/中断序号**，租约与中断变化驱动不了快照推送。
- **V1-6 SSE 无事件类型、无游标续传语义**：`:77-84` 只设 `data` 与 `id(cursor:inputCursor)`，无 `event:` 行、不读 `Last-Event-ID`、每次推完整快照；所谓「双游标续传」实为「全量快照 + 客户端防倒退」。
- **V1-7 契约缺口**：`ChatSessionVO` 无 `stopReason` / `lease`；`ChatReceiptVO` 只有 `NEW_TURN`/`STEERING`；`ApiCode` 有 `CONFLICT(409)`/`GONE(410)` 可复用但无租约冲突细分语义；`ChatExecutionStatus` 的 `INTERRUPTED` 不区分人工停止与崩溃接管。

### 1.3 前端现状与漏洞（对话页）

**已有**：`useChat.ts` 模块级 `controllers` Map + `sessionStorage` 的 `draft`/`pending`/`answer`/`answerDrafts`，`apply()` 用 `acceptedInputIds`/`answeredRequestIds` 核对；`ChatWorkspaceView.vue` 先 `readSession(id)` 拿 `initialSnapshot` 再 `apply(snapshot)`；`consumeChatStream()`（`chatApi.ts:6-32`）行协议解析完整（跨块 CRLF、中文、多行 data、截断帧不complete）；`connect()` 有 `AbortController` + 1500ms 退避、4xx 终止且观察失败不重发；`send()` 用 `observedTurnId` 引导 steer；`WorkspaceComposer.vue` 有「正在停止，已生成内容会保留」文案雏形；`shared/http/http.ts` 已支持 `Idempotency-Key` / `If-Match`、按 `code` 抛 `ApiError`。

**漏洞**：
- **VF-1** `controllers` 与 `sessionStorage` 均为**单标签页**作用域；多标签同 `convId` 各自订阅、各自允许 `send()`，无 `BroadcastChannel`/`localStorage` 协调；后端 409 在 `send()` catch 只做通用 `errorMessage(cause)`，无占用/插话分支。
- **VF-2** `stopping` 在 `apply()` 中只要 `snapshot.status !== 'RUNNING'` 就清除（含 `QUEUED`/`WAITING`），不是「收到终态事件才落定」；无「已受理，等待运行实例确认」文案、无超时兜底；`interruptChat` 返回 `boolean`，前端不区分 true/false。
- **VF-3** `WorkspacePanel.vue` 的 `canResume` 提示仅「本轮已停止，可直接发送新消息 [继续本轮]」，**无中断原因、无「未自动重放工具调用」说明**；前端 `ChatStatus` 无 `stopReason` 联合类型，刷新恢复态（`initialSnapshot`）同样不展示原因。
- **VF-6** `chatApi.ts` `subscribeSession()` 只传 `signal` + `Accept`；`consumeChatStream` 只处理 `data:` 与空行，**忽略 `id:` 与 `event:`**，服务端 `.id()` 游标完全未利用。

### 1.4 基础设施与规范现状

- **v2-server 无 Redis**：`server/v2-server/pom.xml` 无 `spring-boot-starter-data-redis`，`application.yml` 只有 datasource / observation / agent；Redis 目前仅 gateway（`application.yml:7-11`，`127.0.0.1:16379`）与 user-server 使用。v2-server 是 `servlet` 应用 → 推荐 `StringRedisTemplate` + Lua 原子脚本，按 AGENTS.md「本地开发配置豁免」可直接写 `application.yml`。
- **无调度入口**：`AgentRuntimeRegistry.java:151-157` 的 `@TransactionalEventListener(AFTER_COMMIT)` 可作为「事务提交后异步」范式。
- **规范既有偏差**：`AgentRuntimeRegistry.java:100` 使用 `ObjectProvider<HarnessAgent>`（AGENTS.md 全局禁用）；参考 `TurnLeaseService` 含内部类 `TurnLease` 与匿名 `SessionModelPolicy`，**本项目严禁内部类，必须拆顶层类**。
- **静态检查**：`check_sql_concurrency.py` 正则扫 `for (no key) update` 全部变体；`check_runtime_safety.py` 禁 `java.sql.*` / `JdbcTemplate` / `prepareStatement`（仅 `server/*/src/main/java`）。
- **契约漂移**：`openapi.json` 的 `ChatMessageDTO.agentCode` 后端已删除；三端同步前作为独立清理项纳入 R1。
- **前端测试链**：`build` = `vue-tsc --noEmit && vite build`；`test` = `node --test tests/*.test.mjs && vitest run src`；现有 `useChat.test.ts`、`chatState.test.ts`、`ChatInteractionCard.test.ts`、`http.test.ts` 等。

---

## 2. 全栈详细技术方案设计

### 2.1 数据结构与存储设计

#### 2.1.1 PG 新增表（2 张，均带中文注释、业务 ID 与存储主键分离、公共审计字段统一）

**T1 `squad_chat.sq_turn_lease`（准入层权威账本）**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY | 内部存储主键 |
| `session_id` | VARCHAR(64) NOT NULL | 原生会话 ID（= `sq_chat_conv.session_id`） |
| `conv_id` | VARCHAR(64) NOT NULL | 业务对话 ID |
| `tenant_id` | BIGINT NOT NULL DEFAULT 100001 | 企业 ID |
| `turn_id` | VARCHAR(64) NOT NULL | 目标轮次 |
| `run_id` | VARCHAR(200) | 目标执行标识（提交时尚未生成可空） |
| `fence_token` | VARCHAR(128) NOT NULL | 唯一持有人 `instanceId/UUID`，防旧 Turn 收尾误删新 Turn 租约 |
| `instance_id` | VARCHAR(128) NOT NULL | 持有实例 |
| `status` | VARCHAR(16) NOT NULL | `ACTIVE`/`RELEASED`/`EXPIRED`/`TAKEN_OVER`（`TurnLeaseStatus`） |
| `lease_until` | TIMESTAMPTZ(3) NOT NULL | 到期时刻（PG 权威，Redis 仅加速） |
| `heartbeat_at` | TIMESTAMPTZ(3) | 最近心跳 |
| `version` | BIGINT NOT NULL DEFAULT 0 | 乐观版本号，所有变更走带预期状态的条件更新 |
| 公共审计字段 | 与其它表一致 | `create_time`/`last_update_time`/`creator_id`/`last_updater_id` |

约束/索引：
- `uk_turn_lease_session_active` **部分唯一索引** `UNIQUE (session_id) WHERE status = 'ACTIVE'` —— 一个会话同时只允许一个活跃租约，**唯一约束裁决并发，不用 `FOR UPDATE`**；
- `uk_turn_lease_fence UNIQUE (fence_token)`；
- `idx_turn_lease_expiry ON (status, lease_until)` —— 崩溃扫描；
- `idx_turn_lease_conv ON (conv_id, create_time DESC)` —— 快照/排障。

**T2 `squad_chat.sq_turn_interrupt`（跨实例带围栏中断票据）**

| 列 | 说明 |
| --- | --- |
| `id` / `session_id` / `conv_id` / `tenant_id` | 同上 |
| `target_run_id` VARCHAR(200) NOT NULL | 目标执行，禁止误杀后续新 Turn |
| `target_turn_id` VARCHAR(64) NOT NULL | 目标轮次 |
| `fence_token` VARCHAR(128) NOT NULL | 必须与 T1 当前活跃租约一致才生效 |
| `reason` VARCHAR(32) NOT NULL | `USER_STOP`/`LEASE_LOST`/`CRASH_TAKEOVER`（`InterruptReason`，本期 3 值） |
| `status` VARCHAR(16) NOT NULL | `PENDING`/`CONSUMED`/`EXPIRED`/`REJECTED`（`InterruptTicketStatus`） |
| `command_id` VARCHAR(128) | 幂等键（客户端 `Idempotency-Key` 或服务端派生） |
| `expire_at` TIMESTAMPTZ(3) NOT NULL | 票据过期 |
| `version` + 公共审计字段 | 同上 |

约束/索引：`uk_turn_interrupt_command UNIQUE (command_id)`；`idx_turn_interrupt_pending ON (session_id, status, expire_at)`。

**DDL 同步清单（AGENTS.md 强制，本期只涉及这两张表）**
1. `server/v2-server/src/main/resources/db/migration/V1__baseline.sql`（基线）
2. `server/v2-server/src/main/resources/db/migration/V2__turn_lease_interrupt.sql`（**新增增量迁移**，命名去掉 HITL/预算）
3. `deploy/db/v2-init.sql`（整库全量脚本，连同 Mapper XML 与验证一并更新）
4. `server/user/user-server/.../db/schema.sql` 与 `migration/V1__baseline.sql`：本次无用户域表变更，**无需改动**（仅记录核对结果）
5. 新增 `mapper/TurnLeaseMapper.xml` / `TurnInterruptMapper.xml`；`<foreach>` 入参先判空，数值条件禁 `!= ''`，SQL 按子句纵向对齐
6. 写完必须执行 `python3 tools/check_sql_concurrency.py` 与 `python3 tools/check_runtime_safety.py`

#### 2.1.2 Redis Key 与 TTL（v2-server 新增 `spring-boot-starter-data-redis` + `spring.data.redis`，复用 `127.0.0.1:16379`）

| Key | 结构 | 值 / TTL | 用途 |
| --- | --- | --- | --- |
| `squad:v2:lease:{sessionId}` | String | JSON `{fenceToken, instanceId, turnId, runId, leaseUntil, version}`；**TTL = leaseTtl（建议 30s）** | 快路径判定与心跳续租（`SET NX EX` 获取；Lua 比对 `fenceToken` 后 `EXPIRE` / `DEL`） |
| `squad:v2:interrupt:{sessionId}` | List/Stream | `{commandId, targetRunId, targetTurnId, fenceToken, reason, expireAt}`；**TTL = 2×leaseTtl** | 跨实例中断信号；Pub/Sub 即时 + 心跳周期 `consumeTurnInterruptRequest()` 兜底 |
| `squad:v2:interrupt:done:{sessionId}` | SET | `commandId`；**TTL = 2×leaseTtl** | 消费去重 |
| `squad:v2:instance:{instanceId}` | String | 心跳时间戳；**TTL = 15s** | 实例存活观测/排障（可选） |

**一致性原则**：PG 为权威账本（T1/T2 带 `version` 条件更新），Redis 为加速与信号通道。固定顺序「**PG 条件插入成功 → 写 Redis 快路径**」，Redis 写失败按 `fenceToken` 把 PG 回滚为 `RELEASED`；Redis 完全不可用时降级为纯 PG 条件更新 + 500ms 轮询消费中断票据，**不得**把「Redis 获取成功」当作「PG 租约已建立」，也**不得**静默继续持有已过期租约。

### 2.2 状态机与状态转换

#### 2.2.1 Turn 租约生命周期（后端）

```
[无活跃租约]
  --send/steer/resume 准入--> ACQUIRE(fenceToken = instanceId/UUID)
     PG: INSERT status=ACTIVE, version=0, lease_until=now+30s（uk_turn_lease_session_active 裁决）
     唯一冲突 -> ApiCode.CONFLICT + ChatDisposition.LEASE_HELD + holderInstanceId/activeTurnId
  [ACTIVE]
     |-- 心跳(每 ttl/3，Lua 比对 fenceToken 续租) --> ACTIVE(lease_until 顺延, version+1)
     |-- 心跳/PubSub 消费中断票据 --> 校验 targetRunId + targetTurnId + fenceToken
     |      命中 -> ActiveTurnRegistry.cancel(runId) 精准取消本地 Flux，写终态事件后 RELEASE
     |      不命中 -> REJECTED（禁止误杀后续新 Turn）
     |-- 心跳失败且 now>=lease_until --> LEASE_LOST 回调(本地 cancel) + PG 条件更新 EXPIRED
     |-- Turn 正常结束(RUN_END/TURN_CANCELLED) --> RELEASE（ACTIVE->RELEASED 且 fenceToken+version 匹配）
     |-- TurnRecoveryPoller 发现 lease_until<now 且 status=ACTIVE --> 扫描原生日志核对终态
            终态已存在 -> RELEASED（补记，stopReason=NORMAL/USER_STOP）
            终态缺失   -> EXPIRED/TAKEN_OVER + stopReason=CRASH_TAKEOVER + 要求显式 resume
```

**围栏规则**：`release/heartbeat/consume` 全部带 `fenceToken` + 预期 `status` + `version` 三重条件；旧 Turn 的 `finally` 收尾发现 `fenceToken` 不匹配即静默跳过（对齐 `TurnLeaseService.java` 注释「Fence every turn with its own owner id so teardown from an older turn can never delete or heartbeat the lease of a newer one」）。

**与 SDK 原生 lease 的关系**：不替换 `head.owner()/leaseUntil()`，T1 只做**执行准入 + 中断信号 + 崩溃接管**；`ChatEventStreamService.version()` 扩展为 `seq : inboxSeq : leaseActive : fenceToken : interruptSeq`，让租约/中断变化驱动快照推送。

#### 2.2.2 中断票据与崩溃自愈

- `interrupt` 请求落到**非持有实例**：写 T2 票据（`PENDING`）+ 写 Redis `squad:v2:interrupt:{sessionId}` + Pub/Sub 通知；立即返回 `ChatInterruptReceiptVO(accepted=true, commandId, status=ACCEPTED)`，**不要求请求方持有执行句柄**。
- 持有实例心跳（ttl/3）与 Pub/Sub 两条路径都调用 `consumeTurnInterruptRequest()`：先比对当前活跃租约 `fenceToken`，再比对 `targetRunId`/`targetTurnId`，命中才 `ActiveTurnRegistry.cancel(runId)`；票据 `status PENDING->CONSUMED` 走条件更新，重复消费影响 0 行直接忽略；过期票据 `->EXPIRED`，围栏不符 `->REJECTED`。
- `TurnRecoveryPoller`（`poller/` 包，单实例通过 PG 条件更新领取扫描任务，避免多实例重复扫描）：扫 `idx_turn_lease_expiry` 找 `status=ACTIVE AND lease_until<now`，对每个 `sessionId` 用 `SessionTurns.read(session.log()).latest()` 与原生 `RUN_END`/`TURN_CANCELLED` 核对终态；**只写状态与原因，不调用任何工具、不重放结果未知的调用**。

#### 2.2.3 前端 UI 状态机

```
IDLE / COMPLETED
  --send--> SUBMITTING --> WAIT_RECEIPT
      NEW_TURN --> RUNNING(busy)
      STEERING  --> RUNNING(busy) + inputs 补充项
      409 LEASE_HELD --> OCCUPIED（新态：「会话正被其他实例/标签页占用」+ [插话补充]/[稍后重试]）
RUNNING
  --stop--> STOP_ACCEPTED（新态：「正在停止（已受理，等待运行实例确认）」）
      仅在收到 TERMINAL 事件(带 stopReason) 或 status 进入终态时落定；超时保留并提示「运行实例暂未确认，可刷新核对」
  --TERMINAL(stopReason=CRASH_TAKEOVER/LEASE_LOST)--> INTERRUPTED_RECOVERABLE
      展示中断原因 + 「未自动重放有副作用的工具调用」+ [继续本轮 Resume]/[发送新问题]
任意态 --刷新/重进会话--> readSession 全量快照 + SSE 首帧全量快照
      -> 从 stopReason / lease / interruptedHint 重建上述任一状态（不重复提交、不重复渲染）
```

`uiPhase` 由 `useChat.ts` 计算得出，不新增独立 Pinia store；`apply()` 继续用 cursor 单调过滤。

### 2.3 前后端契约与事件协议

#### 2.3.1 新增/变更 `/api/v2/*`（统一 `ApiResult<T>`，业务拒绝 HTTP 200 + `ApiCode`）

| 接口 | 变更 | 关键字段 |
| --- | --- | --- |
| `POST /api/v2/chat/messages` | 响应扩展 | `ChatReceiptVO.disposition` 增 `LEASE_HELD`；冲突走 `ApiResult.error(CONFLICT, ...)`，`data` 携带 `holderInstanceId` / `activeTurnId` / `suggestSteer`；请求沿用 `Idempotency-Key` 头 |
| `POST /api/v2/chat/interruptions` | 响应由 `Boolean` 改为 `ChatInterruptReceiptVO` | `accepted` / `commandId` / `fenceToken` / `status`（`ACCEPTED`/`REJECTED_STALE`/`REJECTED_FENCE`）/ `targetRunId` |
| `GET /api/v2/chat/convs/{convId}/session` | 响应扩展 | `ChatSessionVO` 增 `stopReason`、`lease`（`ChatLeaseVO`: `status`/`fenceToken`/`holderInstanceId`/`leaseUntil`）、`interruptedHint`、`leaseVersion` |
| `GET /api/v2/chat/convs/{convId}/events` | SSE 扩展 | 支持 `event:` 行与 `Last-Event-ID`；事件类型 `SNAPSHOT`/`LEASE_CHANGED`/`INTERRUPT_ACCEPTED`/`TERMINAL`/`HEARTBEAT`；`id` 仍为 `cursor:inputCursor`，`leaseVersion` 参与版本串 |
| `POST /api/v2/chat/resumptions` | 响应扩展 | 携带 `resumeReason` / `fenceToken`，前端展示「未自动重放有副作用工具」 |

#### 2.3.2 枚举三端同步清单（Java 枚举含中文 `desc` + 解析方法 → TS 字面量联合 → `api/openapi.json` enum）

| Java（`v2/enums/`） | TS（`model/chatTypes.ts`） | openapi | 本期取值 |
| --- | --- | --- | --- |
| `TurnLeaseStatus` | `TurnLeaseStatus` | `TurnLeaseStatus` | ACTIVE / RELEASED / EXPIRED / TAKEN_OVER |
| `InterruptReason` | `InterruptReason` | `InterruptReason` | USER_STOP / LEASE_LOST / CRASH_TAKEOVER |
| `InterruptTicketStatus` | `InterruptTicketStatus` | `InterruptTicketStatus` | PENDING / CONSUMED / EXPIRED / REJECTED |
| `StopReason` | `StopReason` | `StopReason` | NORMAL / USER_STOP / CRASH_TAKEOVER / LEASE_LOST / LEASE_CONFLICT / RESUMED |
| `SseEventType` | `SseEventType` | `ChatSseEvent` | SNAPSHOT / LEASE_CHANGED / INTERRUPT_ACCEPTED / TERMINAL / HEARTBEAT |
| `ChatDisposition` 增 `LEASE_HELD` | `InputDisposition` 增 | `ChatReceiptVO.disposition` enum 增 | — |

**不扩** `ChatExecutionStatus`（保持 7 值），用 `stopReason` 细化 `INTERRUPTED`/`FAILED`，避免 openapi enum 膨胀与前端 `ChatStatus` 分叉。同时治理既有漂移：删除 `openapi.json` 的 `ChatMessageDTO.agentCode`，补齐 `ChatSessionVO` 的 `required`。

#### 2.3.3 SSE 事件协议与快照恢复

- 服务端 `ChatEventStreamService.snapshotEvent()` 增加 `.event(...)`；`ChatEventStreamService` 读取 `Last-Event-ID`（仅用于跳过已投递快照，**首帧仍推完整快照**保证刷新恢复闭环）。
- 前端 `consumeChatStream()` 解析 `event:` / `id:` / `data:`，`subscribeSession()` 重连带 `Last-Event-ID`；`apply()` 保持 cursor 单调过滤，新增按 `leaseVersion` 更新占用态、`stopReason` 更新中断说明。

### 2.4 前端页面与交互设计（逐文件）

| 文件 | 改动 |
| --- | --- |
| `model/chatTypes.ts` | 新增 `StopReason` / `TurnLeaseStatus` / `SseEventType` 联合类型；`ChatSession` 扩展 `stopReason` / `lease` / `interruptedHint` / `leaseVersion`；新增 `ChatInterruptReceipt` / `ChatLease` |
| `api/chatApi.ts` | `consumeChatStream` 支持 `event:`/`id:` 并派发事件类型；`subscribeSession` 带 `Last-Event-ID`；`interruptChat` 返回类型改为 receipt |
| `composables/useChat.ts` | 计算 `uiPhase`；`send()` catch 识别 `ApiError.code===409 && data.disposition==='LEASE_HELD'` → `OCCUPIED` + 插话引导、禁止自动重发；`stop()` 改为 receipt 驱动，`STOP_ACCEPTED` 只在终态事件到达时清除、超时保留提示；**多标签页协调** `BroadcastChannel('squad.chat.{convId}')` 广播 `submit`/`stop` 意图 + `localStorage` 租约标记（TTL + tabId），非持有标签页降级为只读订阅并提示；`apply()` 处理 `stopReason`/`lease`/`leaseVersion` |
| `workspace/WorkspaceComposer.vue` | 新增 `OCCUPIED` / `STOP_ACCEPTED` 文案与按钮禁用矩阵；停止文案改为「正在停止（已受理，等待运行实例确认），已生成内容会保留」 |
| `workspace/WorkspacePanel.vue` | 新增 `INTERRUPTED_RECOVERABLE` 说明块（原因 + 「未自动重放有副作用的工具调用」+ [继续本轮]/[发送新问题]）；`canResume` 与 `stopReason` 联动 |
| `workspace/ChatWorkspaceView.vue` / `stores/convs.ts` | 刷新恢复闭环：`initialSnapshot` 携带新字段 → `chat.apply(snapshot)` 重建任一 UI 态，无需新增 store 字段 |

> 管理台 `web/workbench/src/features/management/` **本期零改动**（配置表单与快照回溯属下期权限主题）。

### 2.5 事务边界与故障恢复

**五段式写流程（以「提交 Turn 并获取租约」为例）**
1. **校验**：`ChatService.send()` 校验 `ChatMessageDTO`、归属 `convs.require()`；纯内存 `Validator` 静态类。
2. **前置查询**：读 `sq_chat_conv`、发布快照（`AgentRuntimeRegistry`）、原生 `SessionTurns.read(session.log()).latest()`、当前活跃租约 T1。
3. **纯内存封装**：`TurnLeaseAssembler` 生成 `fenceToken=instanceId/UUID`、`leaseUntil`、中断票据 BO、`ChatReceiptVO`；封装层严禁 IO。
4. **短事务落库**：`@Transactional` 内 `TurnLeaseMapper.insertActive(...)`（唯一索引裁决）；影响行数不符预期 → `ApiCode.CONFLICT`，不默默覆盖；**全程无 `FOR UPDATE`**。
5. **事务提交后异步**：`@TransactionalEventListener(AFTER_COMMIT)`（范式见 `AgentRuntimeRegistry.java:151`）启动 `TurnLeaseHeartbeatRunner`（心跳 + 消费中断票据）、注册 `ActiveTurnRegistry` 句柄；同时调用 SDK `session.submit(interactionId, message)` 写原生 Inbox 命令。

**幂等键设计**

| 操作 | 幂等键 | 去重位置 |
| --- | --- | --- |
| 建档 | `convId`（`uk_chat_conv_user_conversation`） | 已具备 |
| 提交/插话 | `interactionId`（SDK `session.submit` + 前端 `pending`） | 已具备，保持 |
| 租约获取 | `fenceToken`（`uk_turn_lease_fence`）+ `uk_turn_lease_session_active` | 新增 |
| 中断 | `commandId`（`uk_turn_interrupt_command`，来自 `Idempotency-Key` 头） | 新增 |

**异常兜底语义矩阵**

| 场景 | 兜底 |
| --- | --- |
| 网络重试 | 前端 `pending` + 幂等键、后端 `acceptedInputIds` 核对；不确定结果只提示「核对会话记录，不要重复发送」 |
| 节点宕机 | Redis 租约 TTL 过期 + PG `lease_until` 过期；`TurnRecoveryPoller` 扫 `idx_turn_lease_expiry`，用 `SessionTurns.read`/原生 `RUN_END`/`TURN_CANCELLED` 核对终态；未结束标 `EXPIRED` + `CRASH_TAKEOVER`，**绝不自动重放工具** |
| 并发冲突 | 唯一索引/条件更新影响 0 行 → `CONFLICT` + `LEASE_HELD`；前端 `OCCUPIED` 引导 steer；旧 Turn 收尾 `fenceToken` 不匹配静默跳过 |
| 前端刷新重连 | `readSession` 全量快照 + `Last-Event-ID` + cursor 单调过滤；`initialSnapshot` 重建 UI 态；订阅失败不否认已接收输入 |
| Redis 不可用 | 降级纯 PG 条件更新 + 轮询消费中断票据；心跳失败且 `now>=leaseUntil` 触发 `LEASE_LOST` 本地 cancel；不得静默继续持有 |
| 中断票据过期/围栏不符 | `EXPIRED` / `REJECTED`，不取消任何执行；前端 `STOP_ACCEPTED` 超时保留提示，可刷新核对 |

---

## 3. 分阶段实施排期（3 个可独立验收的 Milestone，严格串行）

> 依赖关系：R2 依赖 R1 的 `fenceToken`/唯一索引；R3 依赖 R1 的租约账本与 R2 的事件协议，且三者同改 `ChatService`、`ChatSessionConverter`、SQL 基线，不并行。

### R1 — 租约准入 + 契约/存储基座（最小闭环）

**后端改动**
- 新增：`service/TurnLeaseService.java`、`mapper/TurnLeaseMapper.java` + `TurnLeaseMapper.xml`、`po/TurnLeasePO.java`、`bo/TurnLeaseBO.java`、`enums/TurnLeaseStatus.java` / `StopReason.java`、`config/properties/TurnLeaseProperties.java`、`config/TurnLeaseConfiguration.java`（`StringRedisTemplate` + Lua Bean）、`utils/TurnFenceGenerator.java` / `TurnLeaseLuaScripts.java`（顶层静态/常量类）、`TurnLeaseAssembler.java`（静态类）。
- 修改：`ChatService.java`（**去掉 `synchronized (session)`**，改为租约准入）、`ChatInteractionService.java`（去 `synchronized`）、`ChatRuntimeService.java`（`RuntimeContext` 携带 fence 上下文）、`ChatReceiptVO.java`、`ChatDisposition.java`、`AgentRuntimeRegistry.java`（顺手把 `ObjectProvider` 改 `@Resource`）、`pom.xml` + `application.yml`、`V1__baseline.sql` + 新增 `V2__turn_lease_interrupt.sql`（R1 只建 T1）+ `deploy/db/v2-init.sql`、`api/openapi.json`（含删除 `agentCode` 漂移）。
- 注意：本阶段**不启用**心跳与中断票据（R2 接）；但围栏三重条件、`TurnLeaseService` 接口形态一次做对。
- 真实流程验证补充（本地起服实测）：`ChatConvService.register` 原以 `mapper.insert` + `catch (DuplicateKeyException)` 重试查询，PG 事务一旦因唯一键冲突进入 aborted 状态，同事务内查询必然失败并返回 503；改为 `ChatConvMapper.insertIfAbsent`（`ON CONFLICT (user_id, conv_id) DO NOTHING`）幂等建档，冲突时回读并发成功的记录，业务冲突统一收敛为 HTTP 200 + `CONFLICT`。
- 真实流程验证补充：轮次正常结束后租约若一直保留到 TTL（30s），连续对话会被误挡 409。R1 增加「终态驱动释放」闭环——`submitNewTurn` 成功后 `TurnLeaseService.bindTurn` 回填真实 `turnId`（带围栏、version+1，作为「已启动」标记），下一次 `send`/`resume` 前 `ChatService.releaseCompletedLease` 用 `SessionTurns.read` 确认该轮次 `ended()` 才按围栏释放；刚获取尚未绑定的租约不受影响，避免并发窗口；日志终态未落盘时保持租约，交由过期清理兜底。

**前端改动**：`model/chatTypes.ts`、`composables/useChat.ts`（`OCCUPIED` + `BroadcastChannel`/`localStorage` 协调）、`workspace/WorkspaceComposer.vue`。

**核心要点**：PG 部分唯一索引裁决并发；「PG 插入成功 → 写 Redis」，失败按 fence 回滚；`LEASE_HELD` 三端同步；多标签页提交前协调 + 后端 409 兜底；租约释放由「原生日志终态」而非仅 TTL 驱动，保证连续对话可用。

**测试项**
- 后端单测：`TurnLeaseServiceTest`（获取/释放/围栏不匹配静默跳过/版本冲突）、`ChatReceiptVO` 枚举解析测试。
- 后端集成：两个 `instanceId` 并发 `send()` 只一个成功（PG 唯一索引）；`fenceToken` 唯一约束冲突；Redis 写失败时 PG 回滚为 `RELEASED`。
- 前端 Vitest：`useChat.test.ts` 增 `LEASE_HELD` → `OCCUPIED`、`BroadcastChannel` 协调（非持有标签页只读）；`chatState.test.ts` 回归。
- 静态检查：`vue-tsc --noEmit && vite build`、`vitest run src`、`python3 tools/check_sql_concurrency.py`、`python3 tools/check_runtime_safety.py`、openapi 三端枚举一致性脚本。

**端到端验收标准**：两个 v2-server 实例（不同端口、同 PG/Redis）对同一 `convId` 同时发送，仅一个返回 `NEW_TURN`，另一个返回 `CONFLICT/LEASE_HELD` 且携带 `holderInstanceId`；前端显示「会话占用 + 插话引导」，不自动重发；两个标签页打开同一会话，只有一个可提交；一个轮次 `COMPLETED` 后立刻再发可正常开启新轮次（旧租约 `RELEASED`、新租约 `ACTIVE`）；过期残留租约在下一次发送时按 DB 时钟迁移为 `EXPIRED` 后正常续用会话。

### R2 — 跨实例中断 + 停止异步过渡态

**后端改动**
- 新增：`service/TurnInterruptService.java`、`service/TurnLeaseHeartbeatRunner.java`（`runner/` 包）、`ActiveTurnRegistry.java`（本地执行句柄注册表，顶层类）、`mapper/TurnInterruptMapper.java` + XML、`po/TurnInterruptPO.java`、`bo/TurnInterruptTicketBO.java`、`enums/InterruptReason.java` / `InterruptTicketStatus.java` / `SseEventType.java`、`vo/ChatInterruptReceiptVO.java`。
- 修改：`ChatService.interrupt()`（写票据 + Pub/Sub + 返回 receipt）、`ChatController.java`、`ChatEventStreamService.java`（`version()` 加 `fenceToken`/`interruptSeq`、加 `event:`、读 `Last-Event-ID`）、`ChatConvService.delete()`（补 `expectedRunId`）、`V2__turn_lease_interrupt.sql`（追加 T2）+ 两处基线 + `deploy/db/v2-init.sql`、`api/openapi.json`。

**前端改动**：`api/chatApi.ts`（`event:`/`id:` 解析 + `Last-Event-ID` + receipt 类型）、`composables/useChat.ts`（`STOP_ACCEPTED` 终态事件落定、超时保留）、`workspace/WorkspaceComposer.vue`（停止文案）。

**核心要点**：Pub/Sub 即时 + 心跳（ttl/3）兜底双路径消费；消费前 `fenceToken` + `targetRunId` + `targetTurnId` 三重校验；`ActiveTurnRegistry.cancel(runId)` 精准取消本地 Flux；票据条件更新防重复消费。

**测试项**
- 后端单测：`TurnInterruptServiceTest`（围栏不符 `REJECTED`、过期 `EXPIRED`、`commandId` 重复返回原 receipt）、`ActiveTurnRegistryTest`（cancel 指定 runId、不影响另一 runId）、`ChatEventStreamServiceTest`（`version()` 含 fence/中断序号）。
- 后端集成：在**非持有实例**调用 `interrupt` → 持有实例 ≤ttl/3 内取消指定 `runId`；随后新开 Turn 再发同 `targetRunId` 的过期票据不得取消新 Turn；Pub/Sub 不可用时心跳兜底仍生效。
- 前端 Vitest：`consumeChatStream` 的 `event:`/`id:` 解析、`useChat.test.ts` 的 `STOP_ACCEPTED` 仅终态事件清除及超时保留、`http.test.ts` 回归。
- 静态检查：同 R1 全套。

**端到端验收标准**：两个实例下，向非持有实例发 `interrupt` 能取消持有实例正在执行的指定 `runId`，且**不误杀后续新 Turn**；点击停止显示「已受理，等待运行实例确认」，直到 TERMINAL 事件到达才落定，已生成正文未被覆盖；等待超时仅提示刷新核对，不自动恢复可发送态。

### R3 — 崩溃自愈 + 刷新恢复引导

**后端改动**
- 新增：`service/TurnRecoveryPoller.java`（`poller/` 包）、`service/TurnRecoveryService.java`（终态核对与写回）、`vo/ChatLeaseVO.java`、`config/properties/TurnRecoveryProperties.java`、`TurnRecoveryResultBO.java`。
- 修改：`ChatSessionConverter.java`（`stopReason`/`lease`/`interruptedHint` 投影，保留 `incomplete` 不覆盖正文）、`ChatSessionVO.java`、`ChatResumeDTO` 相关响应、`ChatService.resume()`（携带 `resumeReason`/`fenceToken`）、`ChatEventStreamService.java`（`TERMINAL`/`LEASE_CHANGED` 事件投递）、`api/openapi.json`（`StopReason` 补齐、快照字段）。

**前端改动**：`model/chatTypes.ts`（`ChatLease`）、`composables/useChat.ts`（`INTERRUPTED_RECOVERABLE`、`apply()` 处理 `stopReason`/`lease`）、`workspace/WorkspacePanel.vue`（原因说明块 + 未重放工具提示 + [继续本轮]/[发送新问题]）、`workspace/ChatWorkspaceView.vue`（刷新恢复闭环核对）。

**核心要点**：`TurnRecoveryPoller` 用 PG 条件更新领取扫描任务避免多实例重复扫描；对每个过期租约调用 `SessionTurns.read(session.log()).latest()` + 原生 `RUN_END`/`TURN_CANCELLED` 核对终态；**只写状态与原因，不调用任何工具、不重放结果未知的调用**；`resume` 仍走既有 `SessionRecovery` 语义。

**测试项**
- 后端单测：`TurnRecoveryPollerTest`（终态已存在 → `RELEASED`；终态缺失 → `EXPIRED` + `CRASH_TAKEOVER`；断言零工具重放调用）、`ChatSessionConverterTest`（`stopReason`/lease 投影、正文不覆盖）、`TurnRecoveryService` 多实例领取扫描任务的互斥测试。
- 后端集成：kill 持有实例（停心跳）后 ≤2×TTL 内快照出现 `INTERRUPTED` + `CRASH_TAKEOVER`；显式 `resume` 后新 `fenceToken` 生效，旧实例若复活其收尾被围栏静默跳过。
- 前端 Vitest：`ChatConvPanel` 中断原因/未重放工具说明/两个操作入口、`useChat.test.ts` 刷新恢复态重建、`ChatInteractionCard.test.ts` 回归。
- 静态检查：同 R1 全套 + 三处 SQL 基线与 `v2-init.sql` 一致性核对。

**端到端验收标准**：kill 持有实例后 ≤2×TTL 内快照出现 `INTERRUPTED` + `CRASH_TAKEOVER`，不出现任何重复工具调用；对话页与刷新恢复态都明确展示中断原因及「未自动重放有副作用的工具调用」，提供「继续本轮」与「发送新问题」入口；旧实例复活后不破坏新租约；本期全部静态检查与 `vue-tsc`/build/Vitest 通过。

---

## 4. 风险点与需要拍板的决策项（本期 8 项）

| # | 决策点 | 选项 | **推荐** | 理由 / 影响 |
| --- | --- | --- | --- | --- |
| D1 | 租约与中断信号：纯 Redis vs PG+Redis 混合 | A 纯 Redis（`SET NX EX`+Lua）；B PG 权威 + Redis 快路径/信号 | **B** | 崩溃自愈必须扫描原生日志核对终态，需要权威账本；参考 `CoordinationStore` 也是持久化抽象；纯 Redis 宕机/淘汰后无法核对。代价：v2-server 新增 Redis 依赖与配置 |
| D2 | 是否替换 SDK 原生 write lease | A 自建替换；B 只加准入层 | **B** | `ChatEventStreamService`/`ChatSessionConverter`/`ChatConvService.hasActiveRun()` 已在读 `head.owner()/leaseUntil()`，替换破坏既有中断投影 |
| D3 | 中断信号消费时机 | A 仅心跳（ttl/3）；B Redis Pub/Sub 即时 + 心跳兜底 | **B** | 目标要求「精准取消」，纯心跳有 ≤TTL/3 延迟；两条路径都做 fence 校验 |
| D4 | `stopReason` 表达方式 | A 扩 `ChatExecutionStatus`；B 保持 7 值 + 新增 `StopReason` | **B** | 避免 openapi enum 膨胀与前端 `ChatStatus` 分叉，且为下期预算/审批/风控原因预留扩展位 |
| D5 | SSE 协议演进 | A 继续全量快照仅加 `data` 字段；B 引入 `event:` + `Last-Event-ID` | **B** | 「停止已受理 / 租约变更 / 终态」需要类型化派发；仍保持首帧全量快照，刷新恢复闭环不变 |
| D6 | 多标签页冲突协调 | A 完全交给后端 409；B 前端 `BroadcastChannel` + `localStorage` 租约 + 后端 409 兜底 | **B** | 用户明确要求「多标签页/并发提交时清晰提示」；纯 409 无法在提交前避免重复请求与状态错乱 |
| D7 | 实施顺序 | A R1→R2→R3 严格串行；B R1 先行，R2/R3 并行 | **A** | R2/R3 都依赖 R1 的 fence/事件协议，且同改 `ChatService`、`ChatSessionConverter`、SQL 基线，并行冲突大 |
| D8 | 参考实现的内部类/注入方式 | 照搬 `TurnLeaseService.TurnLease` 内部类与构造器注入 vs 拆顶层类 + `@Resource` | **拆顶层类 + `@Resource`** | AGENTS.md 严禁内部类、禁用构造器注入与 `ObjectProvider`；参考实现仅借鉴「fenced owner id / 心跳消费中断 / 不盲目重放」思路 |

**额外风险提示（需一并确认是否纳入本期）**
1. `AgentRuntimeRegistry.java:100` 的 `ObjectProvider` 违反 AGENTS.md，R1 触碰该 Registry 时建议顺手改 `@Resource`。
2. `openapi.json` 的 `ChatMessageDTO.agentCode` 漂移，作为独立清理项纳入 R1。
3. **性能**：`ChatEventStreamService` 每实例 500ms 轮询，多实例 + 新增租约/中断序号后 PG 读放大明显；建议本期把 `POLL_INTERVAL` 适度放宽（如 1000ms）或改为「Redis 失效通知 + 快照重建」，需单独拍板。
4. **心跳与扫描的时钟**：`leaseUntil` 用 PG `now()` 而非实例本地时钟，避免多实例时钟漂移；`leaseTtl` 建议 30s、`TurnRecoveryPoller` 扫描间隔 ≤ttl/2。
5. **SQL 变更纪律**：本期只新增表与索引，不删表、不清库；按 AGENTS.md 未经明确要求严禁执行真实库删除/重建/清空，刷库 SQL 只生成与校验文件。

---

## 5. 下期衔接（不在本期验收，仅说明接口已备好）

下期「工具级安全审批 + 成本/风控熔断」从上位文档 `docs/runtime/concurrency-hitl-fullstack-plan.md` 的 M2~M4 继续：新增 `sq_tool_approval` / `sq_agent_budget` / `sq_session_usage` 三表与 `ApprovalPolicy` / `RiskLevel` 等枚举，复用本期已建成的 `SseEventType` 派发框架、`StopReason` 扩展位、`ChatSessionVO` 可选字段结构，以及 `TurnLeaseService` 的三重围栏条件；本期不做任何管理台改动，下期再统一处理配置表单与发布快照回溯。
