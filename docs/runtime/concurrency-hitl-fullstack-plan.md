# agent-squad 生产级能力缺口：前后端现状核查与全栈执行计划

> 生成时间：2026-12-12
> 本轮性质：**只读核查 + 方案设计**，未修改任何业务代码、未执行任何数据库变更。
> 核查基线：`AGENTS.md`（2026-12-09）、`api/openapi.json`（v0.2.1）、`V1__baseline.sql`、`deploy/db/v2-init.sql`、`tools/check_sql_concurrency.py`、`tools/check_runtime_safety.py`；参考实现 `/Users/liumeng/work/pWork/agentscope-java/agentscope-service` 下 `TurnLeaseService` / `SessionTurnInbox` / `SessionTurnRunner` / `CoordinationStore`；SDK 源码 `agentscope-core` / `agentscope-harness`（2.1.0-BETA1）。

---

## 一、前后端现状核查结论（基于真实文件与代码位置）

### 1.1 主题一 · 后端现状：多实例并发控制与故障接管

#### 已有能力

| 能力 | 代码位置 | 说明 |
| --- | --- | --- |
| 原生持久会话与分布式日志 | `ChatAgentFactory.java:66-68,120-123`（`JdbcDistributedStore` + `WorkspaceSessionLogStore`）；`ChatConvService.java:238-243` | 消息、执行事实、Inbox 全部落 PG，`agentscope_store` / `agentscope_sessions` / `agentscope_snapshots`（`V1__baseline.sql:49-100`） |
| 原生写租约可读取 | `ChatEventStreamService.java:71-75`、`ChatSessionConverter.java:113-120`、`ChatConvService.java:237-243` | 已读 `head.owner()` / `head.leaseUntil()`，SDK 原生 lease 由 PG 维护 |
| 执行与订阅解耦 | `ChatEventStreamService.java:33-69`、`ChatService.java:20-22` | SSE 订阅取消不取消 SDK 执行；提交走原生持久命令 |
| 幂等建档/提交 | `ChatConvService.java:57-91`（唯一约束 `uk_chat_conv_user_conversation`）、`ChatService.java:58-70`（`session.submit(interactionId, ...)`） | 网络重试沿用同一 `convId`/`interactionId` |
| 插话（steer）与拒绝回退 | `ChatService.java:43-56`、`SteeringRejection` | 优先补充 `observedTurnId`，失败后核对终态再决定是否新开轮次 |
| 停止带围栏 | `ChatService.java:77-82` → `AgentSession.interrupt(expectedRunId)`（`AgentSession.java:311`） | `runId` 防止停止后来的执行；Inbox 为持久化命令 |
| 显式恢复 | `ChatService.java:87-92`、`SessionRecovery`、`ChatResumeDTO` 注释 | `resume(turnId)` 不自动重放结果未知的工具调用 |
| 被动中断投影 | `ChatSessionConverter.java:113-120` | `RUNNING` 且 `head.owner()==null \|\| leaseUntil<=now` 时投影为 `INTERRUPTED`，并同步标记回复段 |
| 中断兜底正文不覆盖 | `ChatSessionConverter.java:166-176` | `TURN_OUTPUT` 的 `status=incomplete` 不覆盖已流式展示的正文 |
| 删除前请求停止 | `ChatConvService.java:184-206` | 软删除前 `interrupt()`，但**不传 expectedRunId** |

#### 缺失项与漏洞（重点）

**V1-1（`synchronized (session)` 实质无效，最严重）**
- `ChatService.java:59`、`ChatService.java:89`、`ChatInteractionService.java:43` 均使用 `synchronized (session)`。
- `session` 来自 `ChatRuntimeService.open()` → `openNative()`（`ChatRuntimeService.java:68-74`），每次请求都执行 `convs.resolveAgent(conv).session(context)` 新建 `AgentSession` 对象。
- 结论：**锁对象每次请求都不同**，`synchronized` 只在同一请求的对象上生效，既不能跨实例、也不能跨请求串行化。注释「本进程内串行处理旧轮次收尾和新任务提交」（`ChatService.java:58`）与实现不符。`hasAcceptedTask`/`SessionTurns.read`/`cancelPending` 这段复合判断与 `session.submit()` 之间无互斥，多实例/多请求并发可重复取消、重复提交。

**V1-2（无准入层 Fenced Turn Lease）**
- 全仓无 `TurnLeaseService` 类、无 `coord`/`lease` 包；`AgentRuntimeRegistry.java:61` 的 `ConcurrentMap` 只缓存编译后的 `HarnessAgent`，不是执行租约。
- 项目层没有 `instanceId` / `fenceToken` / `leaseOwnerId` 概念；SDK 原生 write lease 只保护日志写入，不构成「同一 Session 同一时刻只有一个 Turn 执行」的准入约束。`AgentSession.start()` 是对象级 `synchronized`（`AgentSession.java:117`），跨实例无效。

**V1-3（无本地执行句柄注册表，中断无法精准取消）**
- `ChatService.interrupt()` 仅调用 `sessionService.open(...).interrupt(runId)` 并返回 `boolean accepted`；全仓没有类似参考实现的 `AgentRunRegistry` / `activeTurns` / `activeTurnLeases` / `interruptedTurns`。
- 中断依赖 SDK Inbox 持久命令被持有实例消费（`AgentSession.start()` 轮询），**无法精准 cancel 正在跑的 `Mono/Flux` 模型流与工具流**，也无法在心跳周期里消费跨实例中断票据。参考实现的 `CoordinationStore.requestFencedTurnInterrupt(sessionId, reason, fenceToken)` / `consumeTurnInterruptRequest()`（`CoordinationStore.java:55-72`）在本项目完全缺席。

**V1-4（崩溃自愈被绑定在「下一次发送请求」路径，无后台扫描）**
- 唯一的终态核对/清理在 `ChatService.send()` 的 `:60-67`：`SessionTurns.read(session.log()).latest()`，若 `INTERRUPTED`/`FAILED` 则 `SessionRecovery.cancelPending()`，**只在用户再发一条消息时触发**。
- 无 `scheduler` / `poller` / `runner` 包（AGENTS.md 已预留命名），无 `listExpiredTurnLeases` 式扫描、无「扫描原生日志核对终态」的恢复器；`ChatSessionConverter.java:113-120` 只是读时被动投影，不写回任何终态。
- 后果：实例宕机后租约过期、无终态事件、无 `interrupted` 原因说明，前端只能靠 `leaseUntil` 被动推断，且不会提示「未自动重放有副作用的工具调用」。

**V1-5（SSE 共享流为 JVM 内存态，跨实例各轮询一份）**
- `ChatEventStreamService.java:24` `private final ConcurrentMap<String, Flux<ChatSessionVO>> streams`；`:46-56` 按 `userId:convId` `computeIfAbsent`，`DISCONNECT_GRACE=Duration.ZERO`，`:61-69` 每 500ms 读一次 `log.head()` 并用 `distinctUntilChanged` 去重。
- 每个实例各自持有一份轮询流，多实例下 PG 轮询压力 ×N；`version()` 由 `seq + inbox.seq + leaseActive` 组成，**不含租约持有人/fence/中断票据**，版本变化不能驱动「停止已受理」「租约冲突」等新事件。

**V1-6（SSE 协议无事件类型、无游标续传语义）**
- `ChatEventStreamService.java:77-84`：`snapshotEvent` 只设置 `data` 与 `id(cursor:inputCursor)`；`heartbeatEvent` 是 SSE comment。没有 `event:` 行、没有读取 `Last-Event-ID`、没有增量事件，每次连接都推**完整快照**。
- 所谓「双游标续传」实际是「全量快照 + 客户端单调丢弃旧快照」（前端 `useChat.ts` `apply()` 中 `snapshot.cursor < current.cursor` 即 return）。

**V1-7（契约与响应缺口）**
- `ChatSessionVO` 无 `stopReason`、无租约/持有人、无用量字段；`ChatReceiptVO` 只有 `disposition`（`NEW_TURN`/`STEERING`），无法表达「被占用/已被拒绝」。
- `ApiCode` 有 `CONFLICT(409)`、`GONE(410)`、`TOO_MANY_REQUESTS(429)` 可复用，但没有任何租约冲突的细分语义；`ChatExecutionStatus` 枚举为 `IDLE/QUEUED/RUNNING/COMPLETED/FAILED/WAITING/INTERRUPTED`，`INTERRUPTED` 不区分「人工停止 / 崩溃接管 / 预算超限 / 审批拒绝」。

### 1.2 主题二 · 后端现状：HITL 审批、预算熔断、工具安全

#### 已有能力

| 能力 | 代码位置 | 说明 |
| --- | --- | --- |
| Prompt 驱动的用户问答（ask_user） | `AskUserTool.java:23-43`（抛 `ToolSuspendException`）、`ChatAgentFactory.java:45-46,77,131`（`ASK_USER_PROTOCOL` 提示词拼接）、`ChatInteractionService.java:40-75` | 依赖模型「自觉调用」，非框架层强制 |
| 原生交互协议识别 | `NativeChatInteractionKind.java` 含 `EXTERNAL_EXECUTION` **与 `CONFIRMATION("confirmation","工具操作审批")** | 枚举已预留审批类型 |
| 交互投影与刷新恢复 | `ChatSessionConverter.java:239-293`（`addQuestion`/`resolveQuestion`）、`ChatInteractionService.acceptedAnswer()` | 按 `requestId` 去重，幂等答案核对 |
| 幂等答复 | `ChatInteractionService.java:77-93`；前端 `useChat.ts` `pendingAnswer` + `answeredRequestIds` | 相同答案重试返回原命令，不同答案拒绝覆盖 |
| maxIters | `AgentVersionPO` / `ChatAgentFactory.java:146-148,178`、`AgentSaveDTO.java:69` | 唯一现有「步数」上限 |
| HTTP 工具已有基础防护 | `HttpConfiguredTool.java:35-37,91-104,119-128,130-145,164-195`：1MiB 响应、`MAX_OUTPUT_CHARS=8000` 截断、`spec.getTimeoutMs()` 请求超时、凭据脱敏、非 2xx 转错误；`ToolRuntimeConfiguration.java:22-28`：`followRedirects(NEVER)` + `connectTimeout(10s)` | 无重试、失败转 `ToolResultBlock.error` |
| 主机不可被模型参数篡改 | `HttpToolTemplate.java:156-184`（`validateUrl`）：仅 http/https、禁止 host/port 占位符、禁用户信息/片段；`:39-40` 禁配 `host`/`content-length` 等头 | 防「参数改目标」但不防「配置即内网」 |
| MCP 连接超时 | `McpClientFactory.java:32-55`（`timeout` + `initializationTimeout`）、`McpConnectionBO.timeoutMs`、前端 `McpServerEditView` 1000~120000ms | 仅建连/初始化/发现超时 |
| 观测中间件识别审批事件 | `ToolCallTracingMiddleware.java:109-113` 识别 `RequireUserConfirmEvent` / `AllToolsDeniedEvent` 打 status=`awaiting_confirmation`/`denied` | **只打追踪标签，不驱动业务** |
| 发布快照定格 | `AgentConfigService.java:337-420`、`collectToolForRelease():758-805`、`ToolConfigService.releaseDefinition():285-309` | 版本图 + `dependencyDigest` 不可变快照 |

#### 缺失项与漏洞

**V2-1（框架层 Confirmation 通道完全未接入，最关键）**
- SDK 已提供完整公开 API：`AgentSession.respond(String requestId, boolean approved)` / `respond(String, SessionAnswer)`（`AgentSession.java:187-200`），内部对 `kind=confirmation` 构造 `ConfirmResult` 并写 `UserMessage` + `Msg.METADATA_CONFIRM_RESULTS`（`AgentSession.java:195-255`）；`session.pending()` 返回含 confirmation 的 `Map<String, SessionEvent>`；SDK 有 `PermissionEngine` / `PermissionRule` / `PermissionContextState` / `PermissionMode` / `PermissionDecision` / `RequireUserConfirmEvent`，且 `HarnessAgent.Builder.permissionContext(...)`（`HarnessAgent.java:1891`）可注入。
- 但项目侧主动关闭/拒绝该通道：
  - `ChatSessionConverter.addQuestion()`（`:239-244`）只保留 `EXTERNAL_EXECUTION` 且 `call.getName().equals(AskUserTool.NAME)`，**confirmation 事件被过滤掉，前端永远看不到**；
  - `ChatInteractionService.answer()`（`:55-60`）遇到 `data.containsKey("protocol")` 或 `kind != EXTERNAL_EXECUTION` 或工具名非 `ask_user` 即抛「该待答事项不支持通过问题答案处理」，**显式拒绝 confirmation**；
  - `ChatAgentFactory` 从未调用 `builder.permissionContext(...)`，`chatTracingMiddlewares`（`ChatAgentConfiguration.java:40-55`）只含观测中间件。
- 结论：`NativeChatInteractionKind.CONFIRMATION` 是「死代码」，SDK 原生审批挂起/续跑能力 100% 未用；当前唯一 HITL 是 Prompt 驱动的 `ask_user`。

**V2-2（无审批策略配置层）**
- `ToolSaveDTO.java:19-93`、`HttpToolSpecBO.java`、`ToolDefinitionBO.java`、`ToolVersionPO`（`sq_tool_version` DDL `V1__baseline.sql:240-273`）均无 `approvalPolicy` / 风险等级字段；`sq_agent_version_tool` / `sq_agent_release_tool`（`:456-479,613-636`）也无绑定级策略列。
- `ConfiguredToolFactory.create()`（`:35-44`）、`ChatAgentFactory:114-118` 注册工具时无任何权限规则注入。

**V2-3（无预算/成本熔断）**
- 无 `SessionModelPolicy` 实现；SDK 官方挂点存在：`SessionModels.java:72-73,131-132` 在模型调用前后读 `SessionModelPolicy.CONTEXT_KEY` 并调用 `beforeCall`/`afterCall(callId, model, status, ChatUsage, context)`；`RuntimeContext.Builder.put(String, Object)`（`RuntimeContext.java:411-418`）可注入；参考实现 `SessionBudgetService.policy(session)` 即如此挂接（`SessionTurnRunner.java:782`）。
- 本项目 `ChatRuntimeService.openNative():68-74` 只用 `userId`/`sessionId` 构造 `RuntimeContext`，**未 put 任何 policy**；无 Token/调用次数/费用/单轮超时的统计与拦截，无中止原因回传。

**V2-4（SSRF 防护缺失）**
- `HttpToolTemplate.validateUrl()`（`:156-184`）只校验 scheme/host 结构，`HttpConfiguredTool.toHttpRequest()`（`:119-128`）直接 `HttpRequest.newBuilder(request.getUri())` 发起请求；**不解析 DNS、不拒绝环回/私网/链路本地/云元数据地址（169.254.169.254 等）、不校验重定向目标**（虽有 NEVER 跟随）、无本地开发白名单。
- 配置层 `ToolConfigService.fillHttp():402-436` 保存时只跑 `HttpToolTemplate.validate`，无 SSRF 校验；试运行 `ConfiguredToolRunner.run():53-78` 与运行时同一路径，管理台试运行同样可被用于探测内网。

**V2-5（MCP 工具调用侧超时/熔断缺失）**
- `LazyMcpTool.callAsync()`（`:54-68`）只做 `Mono.defer` + `subscribeOn(boundedElastic)` + `onErrorResume` 脱敏，**没有 `timeout()`、没有响应体截断、没有熔断计数**；`McpClientFactory.connect()` 的 timeout 只覆盖建连/初始化/`listTools`，不覆盖单次 `tools/call`。
- `SharedMcpClientHandle` 失效后 `invalidate(client)` 有基础重连，但无连续失败熔断。

**V2-6（配置/快照/契约缺字段）**
- `AgentSaveDTO` / `AgentVersionPO` / `AgentReleasePO` / `CompiledMasterReleaseBO` 只有 `maxIters`；无预算阈值、无审批策略定格。
- `ToolDetailVO` / `ToolVersionVO` / `AgentReleaseToolDetailVO` / `AgentToolBindingVO` 无风险标识与审批策略回显。
- `api/openapi.json`：`HttpToolSpec` 仅 7 字段、`AgentVersion`/`AgentReleaseDetail` 仅 `maxIters`、`ToolVersion` 无 `approvalPolicy`；且 `ChatMessageDTO` 仍含后端已删除的 `agentCode`（`:ChatMessageDTO.properties.agentCode`）——**契约已有漂移**，三端同步需先治理。

### 1.3 前端 · 对话工作台（`web/workbench/src/features/chat/`）现状

#### 已有能力
- **状态与刷新恢复**：`useChat.ts` 模块级 `controllers = new Map<string, controller>()`（单标签页单例）；`sessionStorage` 保存 `draft` / `pending`(SubmitChatInput) / `answer` / `answerDrafts`，`apply()` 用 `acceptedInputIds`、`answeredRequestIds` 核对提交结果；`ChatView.vue` 路由切换时先 `readSession(id)` 拿 `initialSnapshot` 再 `chat.apply(snapshot)`。
- **SSE 断线重连**：`connect()` 用 `AbortController` + `RECONNECT_DELAY_MS=1500` 退避；4xx 终止重试并展示错误；观察失败不重发消息；`consumeChatStream()`（`chatApi.ts:6-32`）按 SSE 行协议解析，兼容跨块 CRLF、中文、多行 data，且「连接中途截断的帧不当作完整事件」。
- **发送/插话/停止/恢复**：`send()` 用 `observedTurnId: busy ? turnId : undefined` 引导 steer；`unresolvedInput` 只允许同内容重试；`stop()` 置 `stopping` 后 `interruptChat` 再 `readSession`；`canResume` = 非 sending 且状态 `INTERRUPTED`/`FAILED` 且 `turnId !== replacedTurnId`；`ChatConvPanel.vue` 已有「继续本轮」按钮。
- **ask_user 卡片**：`ChatInteractionCard.vue` 展示问题/建议选项/输入框，`submitting`/`disabled`/`locked` 三态，文案「原答案已保留，可重试提交」「提交后将继续本轮任务」；`useChat.answer()` 先本地移除卡片再读快照，5xx/网络不确定时保留原答案。
- **停止过渡态雏形**：`ChatComposer.vue` 文案「正在停止，已生成内容会保留」；`apply()` 中 `snapshot.status !== 'RUNNING'` 清除 `stopping`。
- **统一 HTTP 出口**：`shared/http/http.ts` `apiGet/apiPost/...` 解包 `ApiResult.data`、按 `code` 抛 `ApiError`，支持 `Idempotency-Key` / `If-Match` 头、30s 超时、401 回调。

#### 缺失项与漏洞
**VF-1（多标签页/并发提交无协调）**：`controllers` 与 `sessionStorage` 均为**单标签页**作用域；多标签同时打开同一 `convId` 各自持 controller、各自 `subscribeSession`、各自允许 `send()`，无 `BroadcastChannel` / `localStorage` 租约协调；后端 409 租约冲突在 `send()` catch 中只做通用 `errorMessage(cause)`，**没有「会话被占用 / 引导走插话」的分支**（`useChat.ts` send catch）。

**VF-2（停止过渡态语义不足）**：`stopping` 在 `apply()` 中只要 `snapshot.status !== 'RUNNING'` 就清除（含 `QUEUED`/`WAITING`），不是「收到终态事件再落定」；无「已受理，等待运行实例确认」文案，无超时兜底，`interruptChat` 返回 `boolean` 前端也未区分 true/false。

**VF-3（中断原因与恢复引导缺失）**：`ChatConvPanel.vue` 的 `canResume` 提示是「本轮已停止，可直接发送新消息 [继续本轮]」，**没有中断原因、没有「未自动重放工具调用」说明**；`ChatExecutionStatus` 只有 `INTERRUPTED`，前端 `ChatStatus` 为 `'RUNNING'|'COMPLETED'|'FAILED'|'WAITING'|'INTERRUPTED'`，无 `stopReason` 联合类型。刷新恢复态（`ChatView.vue` + `initialSnapshot`）同样不展示原因。

**VF-4（无审批卡片）**：`ChatSession.interactions` 类型是 `ChatInteraction[]`（ask_user 专用：question/options），`ChatInteractionCard` 与 `ask_user` 强绑定；无工具名/参数摘要/风险提示/「允许执行」「拒绝并填写原因」、无幂等键字段、无「等待续跑」态。

**VF-5（无预算/风控反馈）**：`ChatSession` 无 `usage`/`budget`/`stopReason`；`ChatMessageItem.vue` 只在 `message.error` 展示错误，`agui.ts` 的 `projectAgui` 仍保留旧 AG-UI 事件映射（`RUN_FINISHED` 的 waiting 文案「当前页面暂不支持恢复」），与当前全量快照 SSE 已不同源。

**VF-6（SSE 无 `Last-Event-ID`、无 `event:` 解析）**：`chatApi.ts` `subscribeSession()` 只传 `signal` + `Accept`；`consumeChatStream` 只处理 `data:` 与空行，**忽略 `id:` 与 `event:`**；服务端 `.id()` 设置的游标完全未被利用，无法承载新增的审批/停止确认/预算事件类型。

**VF-7（文案与状态口径）**：`ChatComposer.vue` busy 时提示「运行中发送，将作为补充要求」已隐含 steer 引导，但没有冲突态/占用态/审批挂起态的文案与按钮禁用矩阵。

### 1.4 前端 · 管理台（`web/workbench/src/features/management/`）现状

| 页面/文件 | 已有 | 缺口 |
| --- | --- | --- |
| `views/ToolEditView.vue` | `httpSpec.timeoutMs`（默认 15000，1000~60000，`:590-591`）、`readOnly` 开关（`:563`）、`credentialRef`、`url`、`bodyTemplate`、`resultPointer`、cURL 导入、就绪检查 | **无审批策略选择、无风险标识、无 SSRF 拦截错误提示**；无「响应体上限」配置 |
| `views/McpServerEditView.vue` | `timeoutMs`（默认 30000，1000~120000，`:484-485`）、endpoint、transport、headers、credential | 无「单次工具调用执行超时」、无风控/SSRF 拦截提示；endpoint 未做地址安全校验 |
| `views/AgentEditView.vue` | `maxIters`（`:582`，`MAX_ITERS_LIMIT`）、`promptSections`、`modelId`、`toolIds`、`subagents`、`ToolBindingCard`、`ConfigReadonlyCards` | **无预算阈值表单**（最大模型调用次数/累计 Token/单轮超时/费用）、无校验提示 |
| `components/agent-config/ToolBindingCard.vue` | 工具类型/版本/可用状态/模型工具名冲突 Tag | 无审批策略 Tag、无风险等级标识 |
| `components/agent-config/ConfigReadonlyCards.vue` | 工具读写属性（`:170`）、超时/结果提取（`:221`）、Agent「运行模式与步数上限」（`:298-304`）、直接工具/Sub 委派清单 | 无审批策略、无预算定格值展示 |
| `components/agent-config/PublishConfirmDialog.vue` | 依赖版本清单、`dependencyDigest`、发布校验错误、独立对话模式提示 | 未展示将定格的审批策略/预算摘要 |
| `components/agent-config/ReleaseInspectorDrawer.vue` | release 详情、工具版本、MCP 版本（`:225-287`） | 无审批策略/预算快照展示 |
| `model/agentConfig.ts` | 完整 TS 传输模型，含 `ToolSave`/`HttpToolSpec`/`AgentSave`/`AgentReleaseDetail`/`AgentPublishPreview` 等；字面量联合类型已成体系 | 无 `ApprovalPolicy` / `BudgetPolicy` / `StopReason` / `RiskLevel` 联合类型 |
| `api/agentConfigApi.ts` | 全量管理台接口客户端，统一经 `http.ts` | 无需新增接口（复用 save/preview/release 详情），但字段需扩展 |

### 1.5 基础设施与规范现状

- **v2-server 无 Redis**：`server/v2-server/pom.xml` 无 `spring-boot-starter-data-redis`；`application.yml` 只有 datasource / observation / agent 配置。Redis 目前仅 gateway（`application.yml:7-11`，`127.0.0.1:16379`）与 user-server（`PermissionCacheInvalidationService`、`LoginSessionService`、`PermissionCacheKeyGenerator`）使用，且 v2-server 是 `servlet` 应用（`spring.main.web-application-type: servlet`）。
- **无调度入口**：无 `scheduler`/`poller`/`runner` 包；`AgentRuntimeRegistry` 用 `@TransactionalEventListener(AFTER_COMMIT)`（`AgentRuntimeRegistry.java:151-157`）做缓存驱逐，可作为「事务提交后异步」范式参考。
- **规范既有偏差（本轮只记录，不修改）**：`AgentRuntimeRegistry.java:100` 使用 `ObjectProvider<HarnessAgent>`（AGENTS.md 明确全局禁用）；`AgentRuntimeRegistry.java:162,199` 使用 `synchronized` 方法（非 `synchronized(session)`，为缓存构建，可接受）；`TurnLeaseService` 参考实现含内部类 `TurnLease` 与匿名 `SessionModelPolicy`，**本项目严禁内部类，必须拆顶层类**。
- **静态检查**：`tools/check_sql_concurrency.py` 正则扫 `.java/.xml/.sql/.py/.sh` 的 `for (no key) update`（含字符串拼接绕过）；`tools/check_runtime_safety.py` 禁 `java.sql.*` / `JdbcTemplate` / `DriverManager` / `prepareStatement` 等直接 JDBC（仅 `server/*/src/main/java`）。
- **三端同步基线**：`api/openapi.json` 中 `ChatExecutionStatus` enum 与 `ChatExecutionStatus.java` 一致；`ChatReceiptVO.disposition` enum 与 `ChatDisposition` 一致；但 `ChatMessageDTO.agentCode` 漂移、管理台若干 schema 与 TS 模型字段不完全一致。
- **前端测试链**：`web/workbench/package.json` → `build` = `vue-tsc --noEmit && vite build`；`test` = `node --test tests/*.test.mjs && vitest run src`；现有测试集中在 `useChat.test.ts`、`chatState.test.ts`、`ChatInteractionCard.test.ts`、`http.test.ts`、`AgentEditView.test.ts`、`ToolListView.test.ts` 等。

---

## 二、全栈详细技术方案设计

### 2.1 数据结构与存储设计

#### 2.1.1 PG 新增表（全部带中文注释，业务 ID 与存储主键分离，公共审计字段统一）

**T1 `squad_chat.sq_turn_lease`（准入层 Fenced Turn Lease 权威账本）**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY | 内部存储主键 |
| `session_id` | VARCHAR(64) NOT NULL | 原生会话 ID（= `sq_chat_conv.session_id`） |
| `conv_id` | VARCHAR(64) NOT NULL | 业务对话 ID |
| `tenant_id` | BIGINT NOT NULL DEFAULT 100001 | 企业 ID |
| `turn_id` | VARCHAR(64) NOT NULL | 目标轮次 |
| `run_id` | VARCHAR(200) | 目标执行标识（可空，提交时尚未生成） |
| `fence_token` | VARCHAR(128) NOT NULL | 唯一持有人标识 `instanceId/UUID`，防旧 Turn 收尾误删新 Turn 租约 |
| `instance_id` | VARCHAR(128) NOT NULL | 持有实例 |
| `status` | VARCHAR(16) NOT NULL | `ACTIVE`/`RELEASED`/`EXPIRED`/`TAKEN_OVER`（枚举 `TurnLeaseStatus`，三端同步） |
| `lease_until` | TIMESTAMPTZ(3) NOT NULL | 租约到期时刻（PG 权威，Redis 仅加速） |
| `heartbeat_at` | TIMESTAMPTZ(3) | 最近心跳时刻 |
| `version` | BIGINT NOT NULL DEFAULT 0 | 乐观版本号，所有变更走带预期状态的条件更新 |
| `create_time` / `last_update_time` / `creator_id` / `last_updater_id` 等 | 公共审计字段 | 与其它表一致 |

索引/约束：
- `uk_turn_lease_session_active` **部分唯一索引** `UNIQUE (session_id) WHERE status = 'ACTIVE'` —— 一个会话同时只允许一个活跃租约（唯一约束裁决并发，不用 `FOR UPDATE`）。
- `uk_turn_lease_fence UNIQUE (fence_token)`。
- `idx_turn_lease_expiry ON (status, lease_until)` —— 供后台扫描过期租约。
- `idx_turn_lease_conv ON (conv_id, create_time DESC)` —— 快照/排障查询。

**T2 `squad_chat.sq_turn_interrupt`（跨实例带围栏中断票据）**

| 列 | 说明 |
| --- | --- |
| `id` / `session_id` / `conv_id` / `tenant_id` | 同上 |
| `target_run_id` VARCHAR(200) NOT NULL | 目标执行，禁止误杀后续新 Turn |
| `target_turn_id` VARCHAR(64) NOT NULL | 目标轮次 |
| `fence_token` VARCHAR(128) NOT NULL | 必须与 T1 当前活跃租约一致才生效 |
| `reason` VARCHAR(32) NOT NULL | `USER_STOP`/`LEASE_LOST`/`BUDGET_EXCEEDED`/`APPROVAL_DENIED`/`TOOL_RISK`（枚举 `InterruptReason`） |
| `status` VARCHAR(16) NOT NULL | `PENDING`/`CONSUMED`/`EXPIRED`/`REJECTED` |
| `command_id` VARCHAR(128) | 幂等键（客户端 `Idempotency-Key` 或服务端派生） |
| `expire_at` TIMESTAMPTZ(3) NOT NULL | 票据过期时刻 |
| `version` + 公共审计字段 | 同上 |

索引：`uk_turn_interrupt_command UNIQUE (command_id)`；`idx_turn_interrupt_pending ON (session_id, status, expire_at)`。

**T3 `squad_chat.sq_tool_approval`（工具审批策略，挂在工具定义层 + 绑定层可覆盖）**
- `id` / `tool_id` / `tool_version_id` / `agent_id`（可空，绑定级覆盖时填）/ `tenant_id` / `policy`（枚举 `ApprovalPolicy`：`AUTO_ALLOW`/`EVERY_TIME`/`DENY`）/ `risk_level`（`LOW`/`MEDIUM`/`HIGH`）/ `risk_note` / `version` / 审计字段。
- `uk_tool_approval_scope UNIQUE (tool_id, tool_version_id, agent_id)`（`agent_id` 用 `COALESCE` 表达式唯一索引或存 0 表示定义层）。
- **定格方式**：发布时把生效策略写入 `sq_agent_release_tool` 新列 `approval_policy` / `risk_level` / `risk_note`（不可变快照），避免回溯时依赖当前配置。

**T4 `squad_chat.sq_agent_budget`（Agent 预算策略，配置在 Agent 版本层）**
- `id` / `agent_id` / `agent_version_id` / `tenant_id` / `max_model_calls` INTEGER / `max_total_tokens` BIGINT / `max_cost_micros` BIGINT（预留费用，整数微单位避免浮点）/ `currency` CHAR(3) / `max_turn_duration_ms` BIGINT / `version` / 审计字段；`uk_agent_budget_version UNIQUE (agent_version_id)`。
- 发布定格：`sq_agent_release` 新增 `budget_snapshot JSONB`（定格后的完整阈值），`sq_agent_release_subagent` 同理按需定格子 Agent 预算。

**T5 `squad_chat.sq_session_usage`（会话/轮次用量账本，供熔断与前端进度展示）**
- `id` / `conv_id` / `session_id` / `tenant_id` / `turn_id` / `model_calls` INTEGER / `total_tokens` BIGINT / `estimated_cost_micros` BIGINT / `last_model` VARCHAR(128) / `status`（`ACCOUNTING`/`SETTLED`）/ `version` / 审计字段。
- `uk_session_usage_turn UNIQUE (session_id, turn_id)`；`idx_session_usage_conv ON (conv_id)`。
- 统计口径：`SessionModelPolicy.beforeCall` 预留/校验、`afterCall(callId, model, status, ChatUsage, context)` 结算；崩溃后 `reconcile` 用原生 `model/*` 事件补齐「reserved/unknown」后缀（参考 `SessionBudgetService.reconcile()`）。

**DDL 同步清单（AGENTS.md 强制）**
1. `server/v2-server/src/main/resources/db/migration/V1__baseline.sql`（基线）
2. `server/v2-server/src/main/resources/db/migration/V2__turn_lease_hitl_budget.sql`（**新增增量迁移**）
3. `deploy/db/v2-init.sql`（整库全量脚本，连同 Mapper XML 与验证一并更新）
4. `server/user/user-server/.../db/schema.sql` 与 `migration/V1__baseline.sql`：本次无用户域表变更，**无需改动**（仅记录核对结果）
5. 新增 `mapper/TurnLeaseMapper.xml`、`TurnInterruptMapper.xml`、`ToolApprovalMapper.xml`、`AgentBudgetMapper.xml`、`SessionUsageMapper.xml`；`<foreach>` 入参先判空，数值条件禁 `!= ''`，SQL 按子句纵向对齐。
6. 写完必须执行 `python3 tools/check_sql_concurrency.py` 与 `python3 tools/check_runtime_safety.py`。

#### 2.1.2 Redis Key 结构与 TTL 策略（v2-server 需新增 `spring-boot-starter-data-redis` + `application.yml` 的 `spring.data.redis`，复用 gateway 同实例 `127.0.0.1:16379`；servlet 应用推荐 `StringRedisTemplate` + Lua 原子脚本）

| Key | 结构 | 值 / TTL | 用途 |
| --- | --- | --- | --- |
| `squad:v2:lease:{sessionId}` | String(Hash 亦可) | JSON `{fenceToken, instanceId, turnId, runId, leaseUntil, version}`；**TTL = leaseTtl(建议 30s)** | 租约快速判定与心跳续租（`SET NX EX` 获取；Lua 比对 `fenceToken` 后 `EXPIRE` 续租 / `DEL` 释放） |
| `squad:v2:interrupt:{sessionId}` | List/Stream | `{commandId, targetRunId, targetTurnId, fenceToken, reason, expireAt}`；**TTL = 2×leaseTtl**，消费后保留 `commandId` 去重 `squad:v2:interrupt:done:{sessionId}`（SET，TTL 同） | 跨实例中断信号；心跳周期 `consumeTurnInterruptRequest()` 消费（对齐 `CoordinationStore.java:55-72`） |
| `squad:v2:approval:{convId}:{requestId}` | String | `{decision, reason, commandId, turnId}`；**TTL = 审批超时(建议 30min)** | 审批决定幂等去重 + 刷新恢复核对 |
| `squad:v2:budget:{sessionId}:{turnId}` | Hash | `modelCalls / totalTokens / costMicros / startedAt`；**TTL = 单轮超时 × 2** | 预算快速计数（PG T5 为权威，Redis 仅加速；`HINCRBY` 原子） |
| `squad:v2:instance:{instanceId}` | String | 心跳时间戳；**TTL = 15s** | 实例存活观测（可选，便于排障） |

**一致性原则**：PG 为权威账本（T1/T2/T5 带 `version` 条件更新），Redis 为加速与信号通道；Redis 不可用时不阻塞提交（降级为纯 PG 条件更新 + 500ms 轮询消费中断票据），但**不得**把「Redis 获取成功」当作「PG 租约已建立」——顺序固定为「PG 条件插入成功 → 写 Redis 快路径」，任一失败按 `fenceToken` 回滚 PG 状态为 `RELEASED`。

### 2.2 状态机与状态转换

#### 2.2.1 Turn 租约生命周期（后端）

```
[无活跃租约]
   --send/steer/resume 准入--> ACQUIRE(fenceToken=instanceId/UUID)
      | PG: INSERT status=ACTIVE, version=0, lease_until=now+30s（唯一索引 uk_turn_lease_session_active 裁决）
      | 失败(唯一冲突) -> ApiCode.CONFLICT + ChatDisposition.LEASE_HELD + holderInstanceId（前端引导 steer）
   [ACTIVE]
      |-- 心跳(每 ttl/3，Lua 比对 fenceToken 后续租) --> ACTIVE(lease_until 顺延, version+1)
      |-- 心跳同时消费 interrupt 票据 --> 校验 targetRunId/targetTurnId/fenceToken
      |      命中 -> 调用本地执行句柄 cancel（精准取消 Flux），写终态事件后 RELEASE
      |      不命中 -> 标记 REJECTED（禁止误杀后续新 Turn）
      |-- 心跳失败且 now>=lease_until --> LEASE_LOST 回调（本地 cancel），PG 条件更新 EXPIRED
      |-- Turn 正常结束(RUN_END/TURN_CANCELLED) --> RELEASE（条件更新 status ACTIVE->RELEASED 且 fenceToken 匹配、version 匹配）
      |-- 后台扫描器发现 lease_until<now 且 status=ACTIVE --> 扫描原生日志核对终态
             终态已存在 -> RELEASED（补记）
             终态缺失   -> EXPIRED + 写 interrupted(原因 CRASH_TAKEOVER) + 要求显式 resume，绝不自动重放工具
```

**关键围栏规则**：`release/heartbeat/consume` 全部带 `fenceToken` + 预期 `status` + `version` 三重条件；旧 Turn 的 `finally` 收尾若发现 `fenceToken` 不匹配则静默跳过（对齐参考实现 `TurnLeaseService.java` 注释「Fence every turn with its own owner id so teardown from an older turn can never delete or heartbeat the lease of a newer one」）。

**与 SDK 原生 lease 的关系（重要）**：不替换 `head.owner()/leaseUntil()`（SDK `JdbcDistributedStore` 原生写租约），项目层 T1 只做**执行准入 + 中断信号 + 崩溃接管**；`ChatEventStreamService.version()` 扩展为 `seq : inboxSeq : leaseActive : fenceToken : interruptSeq`，让租约变化也能触发快照推送。

#### 2.2.2 审批挂起/恢复状态流转（基于 SDK 官方 Confirmation 通道）

```
工具配置 approvalPolicy = EVERY_TIME
  -> ChatAgentFactory 装配时按定格策略构造 PermissionRule(toolName, null, ASK, "releaseSnapshot")
     并 builder.permissionContext(PermissionContextState)（HarnessAgent.java:1891 公开 API）
  -> 模型发起工具调用 -> PermissionEngine 判定 ASK -> SDK 发 RequireUserConfirmEvent
     -> 原生日志 interaction/requested(kind=confirmation, call=ToolUseBlock, requestId)
  -> ChatSessionConverter 新增 addApproval()：仅公开工具名/参数摘要/风险提示（绝不公开完整参数或凭据）
     => ChatSessionVO.approvals: List<ChatApprovalVO>，status = WAITING
  -> 用户提交决定 -> POST /api/v2/chat/approvals
     校验：conv 归属、requestId 存在于 session.pending()、turnId 匹配、fenceToken 匹配当前租约、幂等键 commandId
     调用 session.respond(requestId, approved)（AgentSession.java:191）或 SessionAnswer.Approval(approved, reason)
     SDK 写 respond 命令并 start() 断点续跑
  -> 幂等：相同 commandId+decision 返回原 commandId；不同 decision 抛 CONFLICT「该审批已提交其他决定」
  -> RESOLVED 后卡片移除（与现有 answeredRequestIds 对称新增 resolvedApprovalIds），展示「等待续跑」
  -> 超时未决：票据 expire_at 到期后拒绝继续，轮次进入 interrupted(reason=APPROVAL_TIMEOUT)，不自动重放工具
```

`ask_user` 与审批**明确区分**：`ChatInteractionVO`（question/options）保持原样，`ChatApprovalVO` 新增 `requestId/turnId/toolName/toolTitle/argumentDigest/riskLevel/riskNote/policy`；`ChatInteractionService.answer()` 继续拒绝 confirmation，审批走独立 `ChatApprovalService`（避免混淆两种通道）。

#### 2.2.3 预算触发终态定义

- 挂点：`ChatRuntimeService.openNative()` 构造 `RuntimeContext` 时 `builder.put(SessionModelPolicy.CONTEXT_KEY, budgetPolicy)`（SDK `SessionModels.java:72-73,131-132`），`budgetPolicy` 为**顶层类** `SessionBudgetPolicy implements SessionModelPolicy`（严禁内部类/匿名类），由 `SessionBudgetService` 按发布快照 `budget_snapshot` 创建。
- `beforeCall`：核对 `max_model_calls` / `max_total_tokens` / `max_cost_micros` / `max_turn_duration_ms`，超限抛**SDK 可识别的优雅终止信号**（不抛裸异常），由 Middleware 记录 `stopReason=BUDGET_EXCEEDED` 并写 `TURN_OUTPUT`/`RUN_END`，返回明确停止原因；`afterCall` 结算 `ChatUsage`。
- 终态枚举（`StopReason`，三端同步）：`NORMAL` / `USER_STOP` / `CRASH_TAKEOVER` / `LEASE_CONFLICT` / `BUDGET_MODEL_CALLS` / `BUDGET_TOTAL_TOKENS` / `BUDGET_COST` / `BUDGET_TURN_TIMEOUT` / `APPROVAL_DENIED` / `APPROVAL_TIMEOUT` / `TOOL_SSRF_BLOCKED` / `TOOL_TIMEOUT` / `TOOL_RISK_DENIED`。
- `ChatExecutionStatus` 不新增值（保持 7 值），**用 `stopReason` 细化 `INTERRUPTED`/`FAILED`**，避免 openapi enum 膨胀与前端状态机分叉。

#### 2.2.4 前端 UI 状态机流转

```
IDLE / COMPLETED
  --send--> SUBMITTING(sending) --> WAIT_RECEIPT
      成功 NEW_TURN --> RUNNING(busy)
      成功 STEERING --> RUNNING(busy) + inputs 补充项
      409 LEASE_HELD --> OCCUPIED（新状态：明确「会话正被其他实例/标签页占用」+ 引导「插话补充」/「稍后重试」）
RUNNING
  --stop--> STOP_ACCEPTED（新状态：「正在停止（已受理，等待运行实例确认）」；仅在收到终态事件 stopReason=USER_STOP 或 status 进入终态时落定）
     超时未确认 --> STOP_ACCEPTED 保持 + 提示「运行实例暂未确认，可刷新核对」，不自动恢复可发送态
  --interrupt 事件(CRASH_TAKEOVER/LEASE_LOST)--> INTERRUPTED_RECOVERABLE（展示原因 + 「未自动重放工具」+ [继续本轮]/[发送新问题]）
  --approval 事件--> APPROVAL_PENDING（审批卡片，与 ask_user 卡片互斥分区渲染）
      提交决定 --> APPROVAL_SUBMITTING（幂等键防重）--> APPROVAL_WAIT_RESUME（等待续跑）
      终态事件 --> 落定并移除卡片
  --budget/risk 事件--> TERMINAL_WITH_REASON（分色提示 + 用量/预算进度条）
任意态 --刷新/重进会话--> readSession 快照 + SSE 全量快照 -> 从 stopReason / approvals / usage / lease 字段重建上述任一状态（不重复渲染卡片）
```

### 2.3 前后端契约与事件协议

#### 2.3.1 新增/变更 `/api/v2/*`（全部 `ApiResult<T>`，业务拒绝 HTTP 200 + `ApiCode`）

| 接口 | 变更 | 关键字段 |
| --- | --- | --- |
| `POST /api/v2/chat/messages` | 响应扩展 | `ChatReceiptVO` 增 `disposition` 枚举值 `LEASE_HELD`（冲突时走 `ApiResult.error(CONFLICT, ...)` + `data` 携带 `holderInstanceId` / `activeTurnId` / `suggestSteer`）；请求增可选 `idempotencyKey`（复用 `Idempotency-Key` 头，`http.ts` 已支持） |
| `POST /api/v2/chat/interruptions` | 响应由 `Boolean` 改为 `ChatInterruptReceiptVO` | `accepted`、`commandId`、`fenceToken`、`status`（`ACCEPTED`/`REJECTED_STALE`/`REJECTED_FENCE`）、`targetRunId` |
| `POST /api/v2/chat/approvals` | **新增** | `ChatApprovalDTO`: `convId` / `turnId` / `requestId` / `decision`（`ALLOW`/`DENY`）/ `reason`（DENY 必填 ≤ 500）/ `commandId`（幂等键）；响应 `ChatApprovalReceiptVO`: `commandId` / `status` |
| `GET /api/v2/chat/convs/{convId}/session` | 响应扩展 | `ChatSessionVO` 增 `stopReason`、`lease`（`ChatLeaseVO`: `status`/`fenceToken`/`holderInstanceId`/`leaseUntil`）、`approvals`、`resolvedApprovalIds`、`usage`（`ChatUsageVO`: `modelCalls`/`totalTokens`/`limits`）、`budget`（阈值）、`interruptedHint` |
| `GET /api/v2/chat/convs/{convId}/events` | SSE 扩展 | 支持 `event:` 行与 `Last-Event-ID`；事件类型 `SNAPSHOT` / `LEASE_CHANGED` / `INTERRUPT_ACCEPTED` / `APPROVAL_REQUESTED` / `APPROVAL_RESOLVED` / `BUDGET_EXCEEDED` / `TOOL_RISK_BLOCKED` / `TERMINAL` / `HEARTBEAT`；`id` 仍为 `cursor:inputCursor`，新增 `leaseVersion` 参与版本串 |
| `POST /api/v2/chat/resumptions` | 响应扩展 | 携带 `resumeReason` / `fenceToken`，前端展示「未自动重放有副作用工具」 |
| 管理台 `POST/PUT /api/v2/agents/management/tools` 等 | 字段扩展 | `ToolSaveDTO` / `ToolVersionVO` / `ToolDetailVO` 增 `approvalPolicy` / `riskLevel` / `riskNote` / `maxResponseBytes`；`HttpToolSpecBO` 增 `connectTimeoutMs` / `ssrfAllowLocal`（本地白名单） |
| `PUT /api/v2/agents/management/agents/{id}` | 字段扩展 | `AgentSaveDTO` 增 `budget`: `maxModelCalls` / `maxTotalTokens` / `maxCostMicros` / `currency` / `maxTurnDurationMs`，带范围校验 |
| `GET .../publish-preview`、`GET .../releases/{releaseId}`、release tool/subagent 详情 | 字段扩展 | `AgentPublishPreviewVO` / `AgentReleaseDetailVO` / `AgentReleaseToolDetailVO` 增 `approvalPolicy` / `riskLevel` / `budgetSnapshot` |

#### 2.3.2 枚举三端同步清单（Java 枚举 → TS 字面量联合 → `api/openapi.json` enum）

| Java 枚举（`v2/enums/`，至少含中文 `desc` + 解析方法） | TS（`model/chatTypes.ts` / `model/agentConfig.ts`） | openapi |
| --- | --- | --- |
| `TurnLeaseStatus`（ACTIVE/RELEASED/EXPIRED/TAKEN_OVER） | `TurnLeaseStatus` | `TurnLeaseStatus` |
| `InterruptReason`（USER_STOP/LEASE_LOST/BUDGET_*/APPROVAL_*/TOOL_RISK…） | 同 | 同 |
| `StopReason`（见 2.2.3） | `StopReason` | `StopReason` |
| `ApprovalPolicy`（AUTO_ALLOW/EVERY_TIME/DENY） | `ApprovalPolicy` | `ApprovalPolicy` |
| `RiskLevel`（LOW/MEDIUM/HIGH） | `RiskLevel` | `RiskLevel` |
| `ApprovalDecision`（ALLOW/DENY） | `ApprovalDecision` | `ApprovalDecision` |
| `ChatDisposition` 增 `LEASE_HELD` | `InputDisposition` 增 | `ChatReceiptVO.disposition` enum 增 |
| `SseEventType` | `SseEventType` | `ChatSseEvent` schema |

同时治理既有漂移：删除 `openapi.json` 里 `ChatMessageDTO.agentCode`，补齐 `ChatSessionVO` 的 `required`，对齐 `ToolVersion` 等 schema 与 TS 模型。

#### 2.3.3 SSE 事件协议与快照恢复字段
- 服务端 `ChatEventStreamService.snapshotEvent()` 增加 `.event(...)` 与 `.id(...)`；`consumeChatStream()` 解析 `event:` / `id:` / `data:`，`subscribeSession()` 重连时带 `Last-Event-ID`（服务端用于跳过已投递快照，仍保证首帧为完整快照）。
- **快照恢复字段**（`ChatSessionVO`）：`stopReason`、`lease`、`approvals`、`resolvedApprovalIds`、`usage`、`budget`、`interruptedHint`、`leaseVersion`；前端 `apply()` 保持 cursor 单调过滤，新增「按 `requestId` 幂等合并 approvals」，保证刷新/重进不重复渲染卡片。

### 2.4 前端页面与交互设计（逐页面）

**对话页**
- `model/chatTypes.ts`：新增 `StopReason` / `TurnLeaseStatus` / `ApprovalPolicy` / `RiskLevel` / `SseEventType` 联合类型；`ChatSession` 扩展 `stopReason` / `lease` / `approvals` / `resolvedApprovalIds` / `usage` / `budget`；`ChatApproval` 类型；`ChatInterruptReceipt` / `ChatApprovalReceipt`。
- `api/chatApi.ts`：`consumeChatStream` 支持 `event:` / `id:` 并派发事件类型；`subscribeSession` 带 `Last-Event-ID`；新增 `submitApproval()`；`interruptChat` 返回类型改为 receipt。
- `composables/useChat.ts`：
  - 新增 `uiPhase` 计算状态（`IDLE`/`SUBMITTING`/`RUNNING`/`OCCUPIED`/`STOP_ACCEPTED`/`APPROVAL_PENDING`/`APPROVAL_SUBMITTING`/`APPROVAL_WAIT_RESUME`/`INTERRUPTED_RECOVERABLE`/`TERMINAL_WITH_REASON`）；
  - `send()` catch 中识别 `ApiError.code===409 && data.disposition==='LEASE_HELD'` → 置 `OCCUPIED` 并给出「会话占用 + 插话」引导，禁止自动重发；
  - `stop()` 改为 receipt 驱动：`STOP_ACCEPTED` 只在终态事件（带 `stopReason`）到达时清除，超时保留并提示；
  - `approve()` 与 `answer()` 对称：`pendingApproval` + `sessionStorage` 幂等键、提交后本地移除卡片、按 `resolvedApprovalIds` 核对、`APPROVAL_WAIT_RESUME` 文案；
  - **多标签页协调**：用 `BroadcastChannel('squad.chat.{convId}')` 广播 `submit`/`stop`/`approval` 意图 + `localStorage` 租约标记（带 TTL 与 tabId），非持有标签页降级为只读订阅并提示「另一个标签页正在操作此会话」；
  - `apply()` 处理 `stopReason` / `lease` / `approvals` / `usage` 的幂等合并。
- `components/ChatApprovalCard.vue`（**新增**，顶层 SFC）：展示工具名/展示别称、参数摘要（后端 `argumentDigest`，不展示完整参数）、风险等级 Tag 与 `riskNote`、「允许执行」/「拒绝并填写原因」（DENY 时 reason 必填）、提交中禁用 + 幂等键、`APPROVAL_WAIT_RESUME` 态；**与 `ChatInteractionCard.vue`（ask_user）视觉与语义明确分区**。
- `components/ChatComposer.vue`：新增 `OCCUPIED` / `STOP_ACCEPTED` 文案与按钮禁用矩阵，文案改为「正在停止（已受理，等待运行实例确认），已生成内容会保留」。
- `components/ChatConvPanel.vue`：新增 `INTERRUPTED_RECOVERABLE` 说明块（原因 + 「未自动重放有副作用的工具调用」+ [继续本轮]/[发送新问题]）、审批卡片区、预算/风控中止提示条、用量/预算进度（`usage`/`budget`），`canResume` 与 `stopReason` 联动。
- `components/ChatMessageItem.vue` / `ChatExecution.vue`：终态原因分色展示（正常结束/人工停止/预算超限/审批拒绝/工具风控），不再只靠 `message.error`。
- `stores/convs.ts` / `views/ChatView.vue`：刷新恢复闭环——`initialSnapshot` 携带全部新字段，`ChatConvPanel` `watch(initialSnapshot)` → `chat.apply(snapshot)` 即可重建任一 UI 态。

**管理台**
- `views/ToolEditView.vue`：新增「审批策略」下拉（自动放行/每次人工审批/禁止调用）与风险等级、风险说明；HTTP 高级设置补 `connectTimeoutMs` / `maxResponseBytes`；地址/试运行失败时展示 SSRF/风控拦截错误提示（`ApiCode` 细分 msg）。
- `views/McpServerEditView.vue`：新增「单次工具调用执行超时」、endpoint 地址安全校验与风控提示。
- `views/AgentEditView.vue`：新增预算阈值表单（最大模型调用次数、累计 Token 上限、预留费用 + 币种、单轮超时）与范围/互斥校验；`AgentSave` 提交携带 `budget`。
- `components/agent-config/ToolBindingCard.vue`：审批策略 + 风险标识 Tag。
- `components/agent-config/ConfigReadonlyCards.vue`：工具卡增「审批策略 / 风险等级 / 响应体上限」，Agent 卡增「预算阈值」定格值。
- `components/agent-config/PublishConfirmDialog.vue`：依赖清单补「将定格的审批策略与预算摘要」。
- `components/agent-config/ReleaseInspectorDrawer.vue`：release 详情补审批策略与 `budgetSnapshot` 展示（含工具版本快照的审批列）。
- `model/agentConfig.ts` / `api/agentConfigApi.ts`：字段与类型同步（无需新增接口）。

### 2.5 事务边界与故障恢复

**五段式写流程（以「提交 Turn 并获取租约」为例）**
1. **校验**：`ChatService.send()` 前置校验 `ChatMessageDTO`、归属 `convs.require()`、`approvalPolicy`/`budget` 合法性；纯内存 `Validator` 静态类。
2. **前置查询**：读 `sq_chat_conv`、发布快照（`AgentRuntimeRegistry`）、原生 `SessionTurns.read(session.log()).latest()`、当前活跃租约 T1。
3. **纯内存封装**：`TurnLeaseAssembler` 生成 `fenceToken=instanceId/UUID`、`leaseUntil`、中断票据 BO、`ChatReceiptVO`；封装层严禁 IO。
4. **短事务落库**：`@Transactional` 内 `TurnLeaseMapper.insertActive(...)`（唯一索引裁决）+ `SessionUsageMapper.upsert(...)` + 必要快照写入；影响行数不符预期 → `ApiCode.CONFLICT`，不默默覆盖；**全程无 `FOR UPDATE`**。
5. **事务提交后异步**：`@TransactionalEventListener(AFTER_COMMIT)`（范式见 `AgentRuntimeRegistry.java:151`）触发 `TurnLeaseHeartbeatRunner` 启动心跳/消费中断票据、`SessionBudgetService.reconcile()`、`TurnRecoveryPoller` 注册；同时调用 SDK `session.submit(interactionId, message)` 写原生 Inbox 命令。

**幂等键设计**
| 操作 | 幂等键 | 去重位置 |
| --- | --- | --- |
| 建档 | `convId`（`uk_chat_conv_user_conversation`） | `ChatConvService.register()` 已具备 |
| 提交/插话 | `interactionId`（SDK `session.submit(idempotencyKey,...)` + 前端 `pending`） | 已具备，保持 |
| 租约获取 | `fenceToken`（`uk_turn_lease_fence`）+ `uk_turn_lease_session_active` | 新增 |
| 中断 | `commandId`（`uk_turn_interrupt_command`，来自 `Idempotency-Key` 头/前端生成） | 新增 |
| 审批决定 | `commandId` + `requestId` + `turnId` + `fenceToken` 四元组；相同返回原 receipt，不同决定 `CONFLICT` | 新增（对齐 `SessionTurnInbox.answer()` 的 `alreadyAccepted` 语义） |
| ask_user 答复 | 现有 `acceptedAnswer()` 机制 | 已具备，不动 |
| 发布 | `publishOperationId` + `dependencyDigest` | `AgentConfigService.publish()` 已具备 |

**异常兜底语义矩阵**

| 场景 | 兜底 |
| --- | --- |
| 网络重试 | 前端 `pending`/`pendingAnswer`/`pendingApproval` + 幂等键；后端 `acceptedInputIds`/`answeredRequestIds`/`resolvedApprovalIds` 核对；不确定结果只提示「核对会话记录，不要重复发送」 |
| 节点宕机 | Redis 租约 TTL 过期 + PG T1 `lease_until` 过期；`TurnRecoveryPoller` 扫描 `idx_turn_lease_expiry`，用 `SessionTurns.read` / 原生 `RUN_END`/`TURN_CANCELLED` 核对终态；未结束标 `EXPIRED` + `stopReason=CRASH_TAKEOVER`，**绝不自动重放工具** |
| 审批超时 | `sq_turn_interrupt` / `approval` 票据 `expire_at` 到期 → `APPROVAL_TIMEOUT`，卡片转为「已过期」并引导刷新；不继续推理 |
| 并发冲突 | 唯一索引/条件更新影响 0 行 → `CONFLICT` + `LEASE_HELD`；前端 `OCCUPIED` 引导 steer；旧 Turn 收尾 `fenceToken` 不匹配静默跳过 |
| 前端刷新重连 | `readSession` 全量快照 + `Last-Event-ID` + cursor 单调过滤 + 按 `requestId` 幂等合并 approvals；`initialSnapshot` 重建 UI 态；订阅失败不否认已接收输入 |
| Redis 不可用 | 降级纯 PG 条件更新 + 轮询消费中断票据；心跳失败且 `now>=leaseUntil` 触发 `LEASE_LOST` 本地 cancel；不得静默继续持有 |
| 工具风控拦截 | SSRF/超时/响应超限转 `ToolResultBlock.error` 并写 `stopReason=TOOL_*`；不重试、不把异常消息中的凭据外泄（`HttpToolTemplate.mask`） |

---

## 三、分阶段实施排期（可独立验收的 Milestone）

### M1 — 分布式 Turn 排他租约 + 跨实例中断 + 崩溃自愈（后端闭环）

**后端改动文件**
- 新增：`service/TurnLeaseService.java`、`service/TurnInterruptService.java`、`service/TurnRecoveryPoller.java`（放 `poller/`）、`service/TurnLeaseHeartbeatRunner.java`（放 `runner/`）、`mapper/TurnLeaseMapper.java` + `TurnInterruptMapper.java` + 对应 XML、`po/TurnLeasePO.java` / `TurnInterruptPO.java`、`bo/TurnLeaseBO.java` / `TurnInterruptTicketBO.java`、`enums/TurnLeaseStatus.java` / `InterruptReason.java` / `StopReason.java` / `SseEventType.java`、`config/properties/TurnLeaseProperties.java`、`config/TurnLeaseConfiguration.java`（`StringRedisTemplate` + Lua 脚本 Bean）、`utils/TurnFenceGenerator.java`（静态类）、`TurnLeaseLuaScripts.java`（顶层常量类）、`ActiveTurnRegistry.java`（本地执行句柄注册表，顶层类）。
- 修改：`ChatService.java`（去掉 `synchronized (session)`，改为租约准入 + 本地句柄注册）、`ChatRuntimeService.java`（`RuntimeContext` 携带 fence/租约上下文）、`ChatEventStreamService.java`（`version()` 加 fence/中断序号，事件加 `event:`）、`ChatSessionConverter.java`（`stopReason`/`lease` 投影）、`ChatConvService.java`（`delete()` 传 `expectedRunId`）、`ChatController.java`（interrupt 返回 receipt）、`ChatInterruptDTO` / `ChatReceiptVO` / `ChatSessionVO` / 新 VO、`application.yml` + `pom.xml`、`V1__baseline.sql` + 新增 `V2__turn_lease_hitl_budget.sql` + `deploy/db/v2-init.sql`、`api/openapi.json`。

**前端改动文件**：`model/chatTypes.ts`、`api/chatApi.ts`、`composables/useChat.ts`、`components/ChatComposer.vue`、`components/ChatConvPanel.vue`、`ChatInteractionCard.test.ts` 相关测试。

**核心实现要点**：PG 权威 + Redis 快路径；`fenceToken` 三重条件；心跳 `ttl/3`；`TurnRecoveryPoller` 扫描原生日志核对终态；`SseEventType` 事件化；`OCCUPIED` / `STOP_ACCEPTED` / `INTERRUPTED_RECOVERABLE` UI 态；`BroadcastChannel` 多标签协调。

**必须补充的测试项**
- 后端单测：`TurnLeaseServiceTest`（获取/心跳/释放/围栏/版本冲突）、`TurnInterruptServiceTest`（targetRunId + fence 误杀防护）、`TurnRecoveryPollerTest`（终态已存在 vs 未结束分支，断言不自动重放）、`ChatSessionConverterTest`（`stopReason`/lease 投影）。
- 后端集成测试：双 `instanceId` 并发 `send()` 只一个成功（PG 唯一索引）；心跳线程消费中断票据精准取消本地句柄；模拟宕机（停止心跳）后扫描器标记 `CRASH_TAKEOVER`。
- 前端 Vitest：`useChat.test.ts` 增 `LEASE_HELD` / `STOP_ACCEPTED` 终态确认 / 刷新恢复；`consumeChatStream` 的 `event:`/`id:` 解析测试；`BroadcastChannel` 协调测试。
- 静态检查：`vue-tsc --noEmit && vite build`、`vitest run src`、`python3 tools/check_sql_concurrency.py`、`python3 tools/check_runtime_safety.py`、openapi 三端枚举一致性脚本。

**端到端验收标准**：两个 v2-server 实例（不同端口、同 PG/Redis）对同一 `convId` 同时发送，仅一个 `NEW_TURN`，另一个返回 `CONFLICT/LEASE_HELD` 且前端显示「会话占用 + 插话引导」；在**非持有实例**上 `interrupt` 能取消持有实例正在执行的指定 `runId`（新 Turn 不受影响）；kill 持有实例后 ≤ 2×TTL 内快照出现 `INTERRUPTED` + `CRASH_TAKEOVER`，且不出现任何重复工具调用；点击停止显示异步过渡态、终态事件到达后才落定，已生成正文未被覆盖。

### M2 — 框架层工具审批（HITL）+ 前端审批卡片闭环

**后端改动文件**：新增 `service/ChatApprovalService.java`、`mapper/ToolApprovalMapper.java` + XML、`po/ToolApprovalPO.java`、`bo/ApprovalDecisionBO.java`、`enums/ApprovalPolicy.java` / `RiskLevel.java` / `ApprovalDecision.java`、`agent/middleware/ToolApprovalMiddleware.java`（顶层类，基于 `PermissionRule`/`permissionContext`，挂 `RequireUserConfirmEvent`）、`agent/tool/ToolPermissionRuleFactory.java`（静态类，按发布快照生成规则）、`dto/ChatApprovalDTO.java`、`vo/ChatApprovalVO.java` / `ChatApprovalReceiptVO.java`、`controller/ChatController.java` 新端点；修改 `ChatAgentFactory.java`（`builder.permissionContext(...)`）、`ChatSessionConverter.java`（`addApproval()`）、`ChatInteractionService.java`（保持拒绝 confirmation 的边界并补注释）、`AgentConfigService.collectToolForRelease()` / `ToolConfigService.releaseDefinition()` / `ToolConfigService.fillHttp()`、`ToolSaveDTO` / `ToolVersionPO` / `AgentReleaseToolPO` 及相关 VO/BO、SQL 三处同步、openapi。

**前端改动文件**：新增 `components/ChatApprovalCard.vue` 及其 `.test.ts`；修改 `model/chatTypes.ts`、`api/chatApi.ts`、`composables/useChat.ts`、`components/ChatConvPanel.vue`、`views/ToolEditView.vue`、`components/agent-config/ToolBindingCard.vue`、`ConfigReadonlyCards.vue`、`PublishConfirmDialog.vue`、`ReleaseInspectorDrawer.vue`、`model/agentConfig.ts`、`api/agentConfigApi.ts`。

**核心实现要点**：只用 SDK 公开 API（`PermissionEngine` / `HarnessAgent.Builder.permissionContext` / `AgentSession.respond(requestId, boolean)` / `SessionAnswer.Approval`）；`ChatApprovalVO` 只公开摘要；幂等四元组；审批超时终态；与 `ask_user` 分区渲染。

**必须补充的测试项**：`ToolApprovalMiddlewareTest`（SDK 契约测试，验证 confirmation 事件产生条件与 `data` 结构，可复用 `tools/research-archive/sdk-contract` 夹具）、`ChatApprovalServiceTest`（幂等/不同决定冲突/跨 turn 拒绝/fence 校验）、`AgentConfigService` 发布定格策略测试、`ChatApprovalCard.test.ts`（防重复点击、DENY reason 必填、等待续跑态、刷新恢复不重复渲染）、`useChat.test.ts` 审批态机、Vitest 全量 + `vue-tsc`/build + 静态检查。

**端到端验收标准**：工具策略设为 `EVERY_TIME` 后发布，模型发起该工具调用 → Turn 挂起、对话页出现结构化审批卡片（工具名 + 参数摘要 + 风险提示）、**不出现 ask_user 卡片**；点「允许执行」后断点续跑且不重复执行工具；点「拒绝并填写原因」后返回拒绝终态且带 `APPROVAL_DENIED`；提交过程重复点击只发一次请求；刷新/重进会话从快照准确恢复卡片且不重复渲染；发布预览与快照详情完整展示定格策略。

### M3 — 预算/成本熔断 + 用量反馈

**后端改动文件**：新增 `service/SessionBudgetService.java`、`agent/middleware/SessionBudgetPolicy.java`（顶层类 implements `SessionModelPolicy`）、`mapper/SessionUsageMapper.java` + XML、`po/SessionUsagePO.java`、`bo/BudgetPolicyBO.java` / `ChatUsageBO`、`vo/ChatUsageVO.java`、`enums/BudgetLimitKind.java`（可并入 `StopReason`）、`dto/AgentBudgetDTO.java`；修改 `ChatRuntimeService.openNative()`（`builder.put(SessionModelPolicy.CONTEXT_KEY, policy)`）、`ChatAgentFactory.java`（按 `budget_snapshot` 装配）、`AgentConfigService.publish()`（定格 `budget_snapshot`）、`AgentSaveDTO` / `AgentVersionPO` / `AgentReleasePO` / `CompiledMasterReleaseBO` / `AgentReleaseDetailVO` / `ChatSessionVO`、SQL 三处同步、openapi。

**前端改动文件**：`views/AgentEditView.vue`（预算表单 + 校验）、`model/agentConfig.ts`、`components/agent-config/ConfigReadonlyCards.vue`、`PublishConfirmDialog.vue`、`ReleaseInspectorDrawer.vue`、`model/chatTypes.ts`、`composables/useChat.ts`、`components/ChatConvPanel.vue`（用量/预算进度 + 中止原因）、`components/ChatMessageItem.vue`。

**核心实现要点**：`beforeCall` 准入拦截、`afterCall` 按 `ChatUsage` 结算、`reconcile()` 补齐崩溃账本；优雅终止而非抛裸异常；`stopReason` 区分预算/审批/工具风控/正常结束。

**必须补充的测试项**：`SessionBudgetPolicyTest`（各阈值边界、优雅终止、usage 精度）、`SessionBudgetServiceReconcileTest`（崩溃后补齐）、`AgentEditView.test.ts` 表单校验、`useChat.test.ts` 中止原因分色/进度条、Vitest + `vue-tsc`/build + 静态检查。

**端到端验收标准**：设置 `maxModelCalls=2` 后第 3 次推理前被拦截，返回明确 `BUDGET_MODEL_CALLS` 原因、无异常堆栈；Token/费用/单轮超时三类阈值各自可独立熔断；对话页区分展示「正常结束 / 人工停止 / 预算超限 / 审批拒绝 / 工具风控」，并展示已消耗用量/预算进度；发布快照详情展示定格阈值。

### M4 — 外部工具调用安全隔离（SSRF / 超时 / 截断 / 熔断）

**后端改动文件**：新增 `agent/tool/http/UrlSafetyValidator.java`（静态类：DNS 解析 + 私网/环回/链路本地/元数据地址拒绝 + 本地开发白名单）、`agent/tool/http/ToolRiskException.java`、`config/properties/ToolSecurityProperties.java`、`agent/tool/mcp/McpCallGuard.java`（超时/熔断/截断顶层类）；修改 `HttpToolTemplate.validate()` / `render()`（保存期与运行期双重校验）、`HttpConfiguredTool.java`（连接超时、执行超时、响应体上限、风控错误码）、`LazyMcpTool.java`（`timeout()` + 响应截断 + 连续失败熔断）、`ConfiguredToolRunner.java`（试运行同规则）、`ToolConfigService.fillHttp()`、`ToolRuntimeConfiguration.java`、`HttpToolSpecBO` / `HttpToolSpecDTO` / `HttpToolSpecVO`、SQL/openapi 三端字段。

**前端改动文件**：`views/ToolEditView.vue`（连接超时/响应上限/风控错误提示）、`views/McpServerEditView.vue`（执行超时/endpoint 校验）、`model/agentConfig.ts`、`ConfigReadonlyCards.vue`、`ChatConvPanel.vue`（工具风控中止提示）。

**核心实现要点**：保存期 + 渲染期 + 实际发起前三次地址校验（防 DNS rebinding）；`followRedirects(NEVER)` 保持；本地开发白名单仅显式配置的 `127.0.0.1/localhost` 与指定端口生效；错误转 `ToolResultBlock.error` 且脱敏。

**必须补充的测试项**：`UrlSafetyValidatorTest`（含 IPv6、十进制/八进制 IP、DNS 多地址、元数据地址、白名单）、`HttpConfiguredToolTest`（超时/截断/风控错误）、`LazyMcpToolTest`（执行超时/熔断）、`ToolEditView` 错误提示测试、Vitest + `vue-tsc`/build + `check_sql_concurrency.py` + `check_runtime_safety.py`。

**端到端验收标准**：配置内网/环回/元数据地址在保存与试运行阶段均被拒绝并给出可读提示；白名单内的本地服务可正常调用；HTTP/MCP 工具单次调用超时被熔断且响应体不超上限；风控拦截在对话页以「工具风控」原因明确展示，异常信息不含凭据。

---

## 四、风险点与需要拍板的决策项

| # | 决策点 | 选项 | **推荐** | 理由 / 影响 |
| --- | --- | --- | --- | --- |
| D1 | 租约与中断信号：纯 Redis vs PG+Redis 混合 | A 纯 Redis（`SET NX EX` + Lua）；B PG 权威 + Redis 快路径/信号 | **B（PG+Redis 混合）** | 项目已有 PG `JdbcDistributedStore` 原生日志与「终态核对」需求，参考实现 `CoordinationStore` 也是持久化抽象；纯 Redis 在宕机/淘汰后无法扫描核对原生终态，且崩溃自愈需要权威账本。代价：v2-server 需新增 Redis 依赖与配置 |
| D2 | 是否替换 SDK 原生 write lease | A 完全自建替换；B 只加准入层，SDK 原生 lease 保持 | **B** | `ChatEventStreamService` / `ChatSessionConverter` / `ChatConvService.hasActiveRun()` 已在读 `head.owner()/leaseUntil()`，替换会破坏既有中断投影；准入层解决「同时执行」，原生 lease 继续保护日志写入 |
| D3 | 中断信号消费时机 | A 心跳周期（ttl/3）消费；B Redis Pub/Sub 即时推送 + 心跳兜底 | **B（Pub/Sub + 心跳兜底）** | 目标要求「精准取消」；纯心跳有 ≤TTL/3 延迟。Pub/Sub 为即时信号，心跳保留 `consumeTurnInterruptRequest()` 兜底（对齐参考实现），且两者都做 fence 校验 |
| D4 | 审批策略挂在工具定义层 vs Agent 绑定层 | A 仅工具版本层；B 仅绑定层；C 定义层默认 + 绑定层可覆盖 | **C** | 用户要求「工具配置/绑定层声明」；定义层给默认风险基线，绑定层按 Master/Sub 场景覆盖，发布时定格到 `sq_agent_release_tool`，快照回溯不依赖当前配置 |
| D5 | 审批挂起机制 | A 自造 Middleware + 自造待办表；B SDK `PermissionEngine` + `AgentSession.respond` 官方 Confirmation 通道 | **B** | AGENTS.md 要求「仅通过 AgentScope 公开 SDK API 接入」；`NativeChatInteractionKind.CONFIRMATION` 已预留、`AgentSession.respond(requestId, boolean)` 已存在，改造量最小且天然幂等/可恢复 |
| D6 | 预算统计粒度与前端展示 | A 仅会话累计；B 会话 + 单轮 + 配置/租户维度；前端仅中止原因 vs 中止原因 + 进度条 | **B（会话+单轮双账本，配置/租户阈值来自发布快照；前端中止原因 + 进度条）** | 用户明确要求「按会话与配置/租户维度」；`ChatUsage` 由 SDK 提供，双账本可同时支撑熔断与进度展示。费用用整数微单位，避免浮点 |
| D7 | `stopReason` 表达方式 | A 扩展 `ChatExecutionStatus` 枚举；B 保持 7 状态 + 新增 `StopReason` 枚举 | **B** | 避免 openapi enum 膨胀与前端 `ChatStatus` 分叉；`INTERRUPTED`/`FAILED` 语义由 `stopReason` 细化，前端状态机更易维护 |
| D8 | SSE 协议演进 | A 继续全量快照 + 客户端防倒退，仅加 `data` 字段；B 引入 `event:` 类型 + `Last-Event-ID` | **B** | 审批/停止确认/预算事件需要类型化派发；`consumeChatStream` 与 `subscribeSession` 改动可控，且保持「首帧全量快照」的刷新恢复闭环 |
| D9 | 多标签页冲突协调 | A 完全交给后端 409；B 前端 `BroadcastChannel` + `localStorage` 租约标记 + 后端 409 兜底 | **B** | 用户明确要求「多标签页/并发提交触发租约冲突时清晰提示」；纯 409 无法在提交前避免重复请求与状态错乱 |
| D10 | SSRF 白名单范围 | A 全局禁私网，无例外；B 配置化本地开发白名单（仅显式 `127.0.0.1/localhost` + 端口） | **B** | 用户明确「兼顾本地开发白名单」；项目本地模型/MCP 均指向 `127.0.0.1`（`application.yml`），无例外会破坏本地验证 |
| D11 | 实施顺序与并行度 | A M1→M2→M3→M4 严格串行；B M1 先行，M2/M3/M4 并行 | **A（严格串行）** | M2/M3 都依赖 M1 的租约/fence/事件协议，且都改 `ChatSessionConverter`、`ChatAgentFactory`、SQL 基线，并行会产生大量冲突；每阶段独立验收后再进入下一阶段 |
| D12 | 参考实现的内部类/注入方式 | 照搬 `TurnLeaseService.TurnLease` 内部类与构造器注入 vs 拆顶层类 + `@Resource` | **拆顶层类 + `@Resource` 字段注入** | AGENTS.md 严禁任何内部类、禁用构造器注入与 `ObjectProvider`、全局禁 `ObjectProvider`；参考实现仅借鉴「fenced owner id / 心跳消费中断 / 不盲目重放」思路 |

**额外风险提示（非决策项）**
1. **SDK 契约验证前置**：M2 开工前必须先用 `tools/research-archive/sdk-contract` 同类夹具验证「`PermissionRule(ASK)` → `interaction/requested(kind=confirmation)` → `session.respond(requestId, approved)` → 续跑」在本项目 `HarnessAgent` 装配（含 `WorkspaceSessionLogStore`）下确实成立；若 SDK 版本行为不符，需退回「Middleware 自造挂起 + 原生 Inbox 命令」备选（仍属公开 API 范畴）。
2. **既有规范偏差**：`AgentRuntimeRegistry.java:100` 的 `ObjectProvider` 违反 AGENTS.md，M1 触碰该 Registry 时建议顺手改为 `@Resource`（需用户确认是否纳入本轮范围）。
3. **契约漂移**：`openapi.json` 的 `ChatMessageDTO.agentCode` 已与后端不一致，三端同步前应作为独立清理项纳入 M1。
4. **性能**：`ChatEventStreamService` 每实例 500ms 轮询，多实例 + 新增租约/中断序号后 PG 读放大明显；建议 M1 同时评估把 `POLL_INTERVAL` 与 `version()` 改为「Redis 失效通知 + 快照重建」或适度放宽轮询间隔（需单独拍板）。
5. **本地开发配置豁免**：新增 Redis 配置可按 AGENTS.md「本地开发配置豁免」直接写 `application.yml`；生产/共享环境凭据仍严禁入库。
