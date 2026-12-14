# 文件解析（多模态）支持调研与落地设计

状态：2026-12-14 本地调研结论。范围：基于本地 LM Studio 多模态模型，梳理「文件解析 → 模型配置 → 发布定格 → 页面功能初始化」的完整链路与差异设计。本文只做调研与设计，不改代码。

> **唯一权威落地设计已升级（同日追加）**：`docs/research/image-upload-baseline-design.md` 已重写为 **v2 统一文件能力落地设计**（格式注册表 + 企业格式白名单 + 上传/下载/预览统一控件），取代本文的分期方案与「仅图片」收敛版。本文保留为**本地实测与 SDK 能力边界的调研记录**，其硬约束结论（LM Studio 只收 `text`/`image_url`、SDK 对非 image MIME 静默降级、发布快照与热更新、文件必须平台侧先解析）继续有效，被 v2 设计引用为依据。
>
> **方案废弃**：本文第五节的「能力自动探测」方案（含 `capability_source` / `capability_checked_at` / `AUTO|MANUAL` 覆盖、`/api/v1/models` 自动回填、探测图片兜底）**已废弃**。能力与参数由模型接入时显式声明；`/api/v1/models` 的能力元数据仅作运维核对声明的参考，不进主链路。
>
> **抽象变更**：本文按「图片 / PDF / Office」分阶段展开的方案，已被 v2 设计的 `FileFormat` 注册表统一取代——格式是配置条目而非代码分支，新增格式不改表、接口、控件与能力契约。本文第四节的分流表仍可作为各格式 `delivery` 策略的参考。

---

## 一、结论摘要

1. **本地模型来源确认是 LM Studio**（`127.0.0.1:1234`，`LM_STUDIO` 供应商默认地址即为该端口），不是 Ollama；Ollama 11434 虽在监听但只有 `qwen3.8-local:27b-8bit`，与本项目静态兜底配置无关。后端 `application.yml` 兜底模型为 `qwen/qwen3.6-35b-a3b`。
2. **LM Studio 已提供权威能力元数据**：`GET http://127.0.0.1:1234/api/v1/models` 返回 `capabilities.vision / trained_for_tool_use / reasoning`，可供应运维在接入模型时核对所声明的能力（不进运行时主链路，见下方方案废弃说明）。
3. **文件不能原样丢给模型**：实测 `/v1/chat/completions` 的 `content` 只接受 `text` 与 `image_url`，传 `type=file` 直接 400。AgentScope Java 的 `OpenAIMessageConverter` 也只把 `DataBlock` 按 `image/*`、`video/*`、`audio/*` 路由，其他 MIME 会退化成文本 `[Media - unsupported MIME type: ...]`。因此 PDF/Word/Excel 等必须**在平台侧先解析**为文本或页图，再以 `TextBlock` / `DataBlock(image/png)` 进 Agent。
4. **SDK 侧无需改源码**：`AgentSession.submit(String idempotencyKey, List<Msg> input)` 与 `steer(List<Msg>)` 已支持多模态 `Msg` 列表；`UserMessage` 支持 `ContentBlock...`。当前 `ChatService` 只用了 String 重载，改造点在业务层。
5. **「发布配置不同模型，页面功能初始化也要有差异」的落点已定位**：
   - 发布时 `sq_agent_release.model_snapshot` 定格的是 `ResolvedModelSpecBO`（连接参数），**没有能力字段**；
   - `AgentRuntimeRegistry.resolveRuntimeModelSpec` 优先读模型最新启用配置以支持热更新，**运行时模型可能与发布快照不一致**；
   - 页面初始化契约 `GET /api/v2/chat/agents` 已在 `api/openapi.json` 定义（`ChatAgentOptionVO`），但**后端 Controller 与前端调用均未实现**，且 VO 无能力字段。
   - 因此应把能力**在后端编译进运行时快照**（`CompiledMasterReleaseBO`），由后端统一下发，前端不得自行按模型名推断。

---

## 二、本地环境实测事实

### 1. LM Studio 模型清单（`lms ls` / `/api/v1/models`）

| 模型标识                                   | 架构          | vision | tool use | reasoning             | 备注                                                                                        |
| -------------------------------------- | ----------- | ------ | -------- | --------------------- | ----------------------------------------------------------------------------------------- |
| `qwen/qwen4-35b-a3b`                   | qwen4_moe   | ✅      | ✅        | off/low/high/xhigh/on | 当前已加载（IDLE，4bit，max_context 1048576）                                                      |
| `qwen/qwen3.6-35b-a3b`                 | qwen3_5_moe | ✅      | ✅        | off/on                | `application.yml` 静态兜底模型                                                                  |
| `qwen3.8-27b`                          | qwen3_5     | ✅      | ✅        | —                     | 8bit，本地 `Qwen3.8-27B-8bit` 目录含 `processor_config.json` / `video_preprocessor_config.json` |
| `qwen3-4b-instruct-2507-mlx`           | qwen3       | ❌      | ✅        | —                     | **纯文本模型，可作为「能力差异」对照组**                                                                    |
| `text-embedding-nomic-embed-text-v1.5` | Nomic BERT  | —      | —        | —                     | 嵌入模型，非对话模型                                                                                |

> 结论：本地同时存在 vision 与非 vision 模型，天然具备「发布配置不同模型 → 页面功能初始化有差异」的验证条件。

### 2. 视觉输入实测（已通过）

向 `POST http://127.0.0.1:1234/v1/chat/completions` 发送 8×8 纯红 PNG 的 `data:image/png;base64,...`，配合 `image_url` content part，`qwen/qwen4-35b-a3b` 正确回答「红色」（HTTP 200，prompt_tokens=36，completion_tokens=52，含 reasoning_tokens=49）。

```json
{"model":"qwen/qwen4-35b-a3b","max_tokens":64,"messages":[{"role":"user","content":[
  {"type":"text","text":"这张图片的主色是什么？只回答颜色名。"},
  {"type":"image_url","image_url":{"url":"data:image/png;base64,<...>"}}]}]}
```

### 3. 文件直传实测（被拒）

传 `{"type":"file","file":{"filename":"a.pdf","file_data":"data:application/pdf;base64,..."}}` 返回：

```
HTTP 400 {"error":"Invalid 'content': 'content' objects must have a 'type' field that is either 'text' or 'image_url'."}
```

官方文档亦说明 Chat Completions 仅支持「文本和图像」；base64 图片在 `/v1/responses` 端点自 LM Studio 0.3.32 起支持。本项目统一走 `/v1/chat/completions`（`OpenAIChatModel`），因此**图像 base64 是唯一可用的非文本输入通道**。

---

## 三、现有代码链路盘点与缺口

### 1. 链路现状

```
模型配置 sq_model_config (ModelConfigPO/VO/ModelSaveDTO)
   ↓ GET /agents/management/agents/model-options (ModelOptionVO)
Agent 版本 sq_agent_version.model_id (AgentSaveDTO.modelId、AgentEditView 运行模型下拉)
   ↓ 发布预检 /agents/{id}/publish-preview → POST /publish
发布定格 sq_agent_release.model_id + model_snapshot(JSONB, ResolvedModelSpecBO)
   ↓ AgentRuntimeRegistry.compileRelease() / resolveRuntimeModelSpec()
运行时 CompiledMasterReleaseBO.modelSpec → ChatAgentFactory.buildModel() → OpenAIChatModel
   ↓ ChatService.send() → AgentSession.submit(idempotencyKey, String)
页面 /chat → ChatWorkspaceView → WorkspacePanel → WorkspaceComposer（纯文本 textarea + 装饰性 paperclip 图标）
```

### 2. 关键缺口

| #  | 缺口                                                                  | 位置                                                                                               |
| -- | ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------ |
| G1 | 模型配置无「能力」字段，`readiness` 只判定 baseUrl + modelIdentifier 是否合法          | `ModelConfigPO` / `ModelSaveDTO` / `ModelConfigVO` / `ModelConfigMapper.xml` / `sq_model_config` |
| G2 | 连通性探测只发纯文本 `"hi"`（本期确认保持现状，只测连通、不碰能力）                          | `ModelConfigService.sendProbeRequest()` / `ModelProbeVO`                                         |
| G3 | 发布快照不含能力，且运行时优先热更新到最新模型配置                                           | `ModelConfigConverter.toSnapshot()` / `AgentRuntimeRegistry.resolveRuntimeModelSpec()`           |
| G4 | 聊天入口只接 String，`ChatMessageDTO.message` 无附件字段                        | `ChatService.submitNewTurn()` / `ChatMessageDTO` / `SubmitChatInput`                             |
| G5 | 无文件上传/解析/存储的任何后端接口与前端组件                                             | 全仓无 `multipart` / `attachment` 实现                                                                |
| G6 | 页面初始化契约 `ChatAgentOptionVO` 无能力字段，且 `/api/v2/chat/agents` 未实现、前端未调用 | `api/openapi.json` / `AgentConfigController` / `chatApi.ts`                                      |
| G7 | `WorkspaceComposer` 的 paperclip 是 `aria-hidden` 装饰图标，无交互            | `WorkspaceComposer.vue`                                                                          |
| G8 | 发布预检/发布不校验「所选模型能力是否支撑页面已开启的功能」                                      | `AgentConfigService.buildPublishPlan()` / `freezeMasterModel()`                                  |

### 3. SDK 能力边界（本地 jar 源码核实，2.1.0-BETA1）

- `agentscope-core`：`DataBlock`（统一二进制块，推荐）、`Base64Source(mediaType, data)`、`URLSource`、`TextBlock`、`UserMessage(ContentBlock...)`。
- `agentscope-extensions-model-openai`：`OpenAIMessageConverter.convertContentBlocks()` 映射 `TextBlock→text`、`ImageBlock/DataBlock(image/*)→image_url`、`VideoBlock→video_url`、`AudioBlock→input_audio`；**PDF/Office 等 MIME 直接输出占位文本且不报错**，属于静默降级，必须在平台侧拦截。
- `agentscope-harness`：`AgentSession.submit(String, List<Msg>)`、`steer(Task, String)`、`steer(List<Msg>)`；`List<Msg>` 会经 `freeze()` 持久化进 SessionInbox，因此多模态消息与现有 SSE / 租约 / 恢复链路兼容。
- `ChatSessionConverter.addUserMessages()` 目前只从 `TextBlock` 取文本渲染历史消息，多模态消息需要补充「附件摘要」展示，否则用户看不到自己传了什么。

---

## 四、文件解析可行方案

### 1. 分层原则

**解析在平台侧，理解在模型侧。** 上传的文件不直接进模型，按 MIME 分流：

| 文件类别                         | 处理策略                                              | 进入 Agent 的内容块                                           |
| ---------------------------- | ------------------------------------------------- | ------------------------------------------------------- |
| 图片 `image/png,jpeg,webp,gif` | 直接 base64                                         | `DataBlock(Base64Source(mediaType, b64))` → `image_url` |
| PDF（文本型）                     | 本地抽文本（PDFBox），按页拼接并限长                             | `TextBlock`（带文件名/页码标注）                                  |
| PDF（扫描/图文混排）                 | 渲染页图为 PNG（PDFBox + `BufferedImage`），最多 N 页        | 每页一个 `DataBlock(image/png)`                             |
| Word/Excel/PPT/CSV/TXT/MD    | POI / 纯文本读取，转结构化文本                                | `TextBlock`                                             |
| 音频 `audio/*`                 | 可选第二阶段；LM Studio 当前只收 `text`/`image_url`，**先不开放** | —                                                       |
| 其他                           | 拒绝上传并给出明确中文原因                                     | —                                                       |

> 硬约束来自 LM Studio：`content` 只允许 `text` / `image_url`；来自 SDK：非 image/video/audio 的 `DataBlock` 会被静默替换成占位文本。两处共同决定「必须先解析」。

### 2. 建议链路（五段式，符合项目写操作规范）

```
① 校验：文件类型/大小/页数/租户归属/当前生效发布能力（对齐 HttpTracingFilter 的 traceId）
② 前置查询：读取 conv → tenant → 当前生效 Release → 运行时能力（capabilities）
③ 纯内存封装：FileParseAssembler 静态类，把解析结果封成 List<ContentBlock>，不做 IO
④ 短事务落库：附件元数据表 sq_chat_attachment（业务ID + convId + 解析状态 + 内容摘要/图片页引用 + 审计字段）
⑤ 提交后：ChatService 按 interactionId 构造 UserMessage(List<ContentBlock>) 调用 submit(idempotencyKey, List<Msg>)
```

- 上传接口建议 `POST /api/v2/chat/attachments`（`multipart/form-data`，返回 `ApiResult<ChatAttachmentVO>`），解析与发送解耦：页面先上传拿到 `attachmentId`，发送消息时 `ChatMessageDTO` 增加 `attachmentIds: List<String>`，由后端在 `ChatService.send()` 内装配 `List<Msg>`。
- `ChatMessageDTO.message` 的 `@NotBlank` 需放宽为「正文与附件至少有一个」，否则纯图片提问被拒；`openapi.json` 的 `ChatMessageDTO` 同步。
- 幂等：沿用 `interactionId` 作为 `submit` 的 `idempotencyKey`，与现有网络重试语义一致；附件行用 `(convId, attachmentId)` 唯一约束防止重复解析。
- 存储：图片 base64 只进入本次 `Msg` 与持久化 SessionInbox，不落大字段到业务表；附件表只存元数据与大小，原始文件按租户/会话键放在受控目录或对象存储（项目已有 Langfuse MinIO 但不宜复用）。

### 3. 需要同步的既有代码

- `ChatService.submitNewTurn()` / `steer()` 分支改为 `List<Msg>` 重载；`ChatInteractionService.answer()` 若允许追问带附件，同步评估。
- `ChatSessionConverter` 增加多模态块的展示投影（`ChatHistoryMessageVO` 增加 `attachments` 摘要字段，只回传文件名/类型/页数/大小，不回传 base64）。
- `ModelIoTracingMiddleware` / `LangfuseTraceSerializer` 现有只取 `TextBlock`，需按项目规范「日志不输出完整 Prompt/上下文」控制：多模态只记录块类型与大小，禁止打印 base64。

---

## 五、模型配置侧设计（页面 + 配置）

### 1. 能力模型（三端同步枚举）

新增 `ModelCapability` 枚举（`common` 或 `v2.enums`），至少含中文 `desc` 与解析方法：

- `TEXT`：文本对话（所有模型默认具备）
- `VISION`：图片/页图输入（决定「图片上传、扫描 PDF 转页图」是否可用）
- `TOOL_USE`：工具调用（现有 Agent 工具链路事实依赖，建议显式化）
- `REASONING`：深度思考（与现有 `enable_thinking` 字段呼应，由接入时声明）

Java 枚举 / TypeScript 字面量联合 / `api/openapi.json` 的 `enum` 三端同步（AGENTS.md 第四节要求）。

> 以下第 2～4 点中涉及能力探测的字段与交互已按上述说明废弃，仅保留作为调研记录；本期落地字段见新设计文档第四节。

### 2. 数据库与配置字段

`sq_model_config` 增加：

- `capabilities VARCHAR(256) NOT NULL DEFAULT 'TEXT'`（逗号分隔枚举编码，避免新增关联表；或 JSONB）
- `capability_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL'`（`AUTO` 自动探测 / `MANUAL` 手工指定）
- `capability_checked_at TIMESTAMPTZ(3)`（最近探测时间）

同步点（AGENTS.md 第五节）：`deploy/db/v2-init.sql`、`server/v2-server/src/main/resources/db/migration/V1__baseline.sql`、`ModelConfigMapper.xml` 的列清单与 resultMap，并跑 `python3 tools/check_sql_concurrency.py`。`ModelConfigPO` / `ModelSaveDTO` / `ModelConfigVO` / `ModelOptionVO` 增加对应字段（每字段中文注释）。

### 3. 能力探测（`ModelConfigService.probe` 扩展，已废弃）

- **LM_STUDIO 优先自动探测**：从 `baseUrl`（`http://127.0.0.1:1234/v1`）推导自有 API 根 `http://127.0.0.1:1234/api/v1/models`，按 `modelIdentifier` 匹配 `key`，读取 `capabilities.vision / trained_for_tool_use / reasoning`，回填 `capabilities`、`capability_source=AUTO`。
- **通用兜底**：其他供应商发一张极小 base64 PNG + `image_url` 的探测请求（复用 `sendProbeRequest` 的 HttpClient，超时沿用 `PROBE_MAX_TIMEOUT_SECONDS=15`），2xx 且回复非空则判定 `VISION`；失败不改已有能力，只在 `ModelProbeVO` 增加 `capabilities` 与 `capabilityMessage` 字段说明。
- **手工覆盖**：`ModelEditView.vue` 增加「模型能力」多选（勾选 `VISION` 等）与「重新探测能力」按钮，勾选后 `capability_source=MANUAL`，自动探测不再覆盖。
- 密钥/Token 仍不进日志；探测结果只记录 `modelId`、`provider`、能力集合与耗时。

### 4. 页面差异（模型配置）

- `ModelEditView.vue`：新增「能力与推理参数」分区，能力由接入时勾选声明；不再展示探测来源与探测时间。
- `ModelListView.vue`：列表增加能力标签列，`VISION` 显式标识，便于发布选模型时识别。
- `ModelOptionVO` 带上 `capabilities`，`AgentEditView.vue` 的「运行模型」下拉按能力标注（如 `· 支持图像`），并在选中不支持 VISION 的模型时提示「该模型不支持图片/扫描件解析」。

---

## 六、发布配置与能力定格11

### 1. 快照扩展

`ResolvedModelSpecBO` 增加 `capabilities`（`Set<ModelCapability>` 或 `List<String>`），`ModelConfigConverter.toSnapshot()` 一并序列化进 `sq_agent_release.model_snapshot` 与 `sq_agent_release_subagent.model_snapshot`。Sub 的模型能力也要定格（Sub 可能有独立的 `model_id`）。

`CompiledMasterReleaseBO` 增加 `capabilities`，在 `compileRelease()` 中从**实际运行时模型**（`resolveRuntimeModelSpec` 的结果）计算，而不是从发布快照盲取——原因见下。

### 2. 热更新一致性（关键设计点）

`AgentRuntimeRegistry.resolveRuntimeModelSpec()` 目前优先读 `modelConfigService.resolveLiveModelOrNull(frozen.modelId, tenantId)`，即「发布定格模型 ID，连接参数允许热更新」。这意味着：

- 发布快照的 `capabilities` 是**基线**，运行时能力应取 `live` 模型当前能力，与运行实例保持一致；
- 若模型被改为非 VISION 或被停用，运行时能力立即降级，页面初始化必须跟着降级，不能只信发布时快照；
- 建议能力随 `TenantModelChangedEvent`（现有事件）触发 `AgentRuntimeRegistry` 对相关 `(agentCode, releaseId)` 缓存项的失效/重建，与现有「agentCode 或 releaseId 变化即热重建」逻辑合流。


### 3. 发布预检与发布

- `publish-preview` 增加能力清单：`masterCapabilities` 与各 Sub 能力，前端确认弹窗展示「本次发布后页面将开启/关闭哪些功能」。
- 发布事务内在 `freezeMasterModel()` / `freezeSubagentModels()` 写入能力快照；`dependencyDigest` 已覆盖版本 ID 与 revision，能力字段属模型配置变更，会经 `TenantModelChangedEvent` 与 revision 反映，无需另改指纹算法（但需在文档说明「能力变更不产生新 Release，属热更新」）。
- `ReleaseInspectorDrawer` 树形快照浏览器在 Master / Sub 节点展示定格能力标签，只读穿透读取 `model_snapshot.capabilities`。

---

## 七、页面功能初始化差异（核心诉求）

### 1. 后端统一能力下发

补齐 `GET /api/v2/chat/agents`（`api/openapi.json` 已定义但未实现），在 `ChatAgentOptionVO` 增加：

- `capabilities: array of ModelCapability`（生效发布对应**运行时**模型能力）
- `fileParsing` 对象：`enabled`、`accept`（MIME 列表）、`maxFileSizeMb`、`maxImageCount`、`maxPdfPages`（由能力 + 平台配置计算，不由前端硬编码）
- `releaseId`（便于前端判断能力是否随发布切换而变化）

同时新增 `GET /api/v2/chat/convs/{convId}/capabilities`（或在 `ChatSessionVO` 增加 `capabilities`），用于**已建档会话**的页面初始化。原因：`ChatConvService.resolveAgent()` 按租户当前生效 Master 取运行时，历史会话也跟随最新 `current_release_id`，所以能力必须在每次打开会话时重新读取，不能只在「新建对话」时取一次。

> 内置兜底 `squad-master`（`builtIn=true`）的能力取 `application.yml` 静态配置的 `capabilities`（默认 `TEXT`），避免无发布配置时页面出现「可上传但后端回落纯文本模型」的错配。

### 2. 前端初始化与开关矩阵

`ChatWorkspaceView.vue` 在 `onMounted` / `watch(routeId)` 时拉取能力并注入 `WorkspacePanel` → `WorkspaceComposer`；`WorkspaceComposer` 的 `paperclip` 从装饰图标改为受控上传按钮：

| 运行时能力                          | 页面初始化差异                                                                      |
| ------------------------------ | ---------------------------------------------------------------------------- |
| 仅 `TEXT`                       | 上传按钮隐藏（或禁用并提示「当前模型不支持文件解析」）；`accept` 为空；composer 提示语保持纯文本                    |
| `TEXT` + `VISION`              | 显示上传按钮；`accept` 为图片 + PDF（PDF 走页图/文本解析）；显示「支持图片与 PDF」提示与页数/大小上限；消息气泡展示附件摘要卡片 |
| `TEXT` + `VISION` + `TOOL_USE` | 同上，另在「智能模式」标签展示模型名/能力标签                                                      |
| 能力在会话中途变化                      | SSE 事件或 `/capabilities` 轮询感知，动态收敛上传入口并给出中文降级提示，已排队的附件按 `ApiCode` 业务拒绝        |

前端类型：`chatTypes.ts` 增加 `ChatCapabilities`、`ChatAttachment`；`SubmitChatInput` 增加 `attachmentIds`；`chatApi.ts` 增加 `listChatAgents()`、`readCapabilities(convId)`、`uploadAttachment()`；`WorkspaceMessage.vue` 渲染附件摘要（不渲染 base64）。

### 3. 管理台页面差异

- 模型编辑页、模型列表页：如第五节第 4 点。
- Agent 编辑页「运行模型」下拉：能力标注 + 不支持 VISION 时的提示。
- 发布确认弹窗（`PublishConfirmDialog.vue`）：展示本次发布能力清单与页面功能影响。
- `ReleaseInspectorDrawer`：定格能力只读展示。
- 若新增「文件解析」菜单/权限，按 `management-bootstrap.sql` 显式授予，不在服务启动时自动覆盖。

---

## 八、落地步骤建议（分阶段）

**阶段 1 · 能力可配置（无文件链路）**  
`ModelCapability` 枚举 → 数据库字段与三份基线同步 → PO/DTO/VO/Mapper → `ModelEditView.vue` 能力多选与 `ModelListView.vue` 标签（接入时显式声明，不探测）→ `ModelOptionVO` 与 `AgentEditView.vue` 标注。

**阶段 2 · 能力定格与下发**  
`ResolvedModelSpecBO` 快照扩展 → `CompiledMasterReleaseBO.capabilities` 与热更新一致性 → 实现 `/api/v2/chat/agents` 并扩展 `ChatAgentOptionVO` → 前端读取能力与上传入口开关矩阵 → 发布预检/快照浏览器展示能力。

**阶段 3 · 文件解析链路**  
附件表与上传接口 → `FileParseAssembler`（静态类，纯内存封装）+ 解析器（PDFBox/POI）→ `ChatMessageDTO.attachmentIds` 与 `List<Msg>` 提交 → `ChatSessionConverter` 附件摘要投影 → 追踪中间件按大小记录、禁止输出 base64 → 前端上传组件与消息卡片。

每阶段结束执行：`mvn -f server/pom.xml -B -ntp test`、`npm --prefix web/workbench test`、`npm --prefix web/workbench run build`、`python3 tools/check_sql_concurrency.py`、`python3 tools/check_runtime_safety.py`。

### 主要改动文件清单（预估）

- 后端：`enums/ModelCapability.java`、`po/ModelConfigPO.java`、`dto/ModelSaveDTO.java`、`dto/ModelProbeDTO.java`、`dto/ChatMessageDTO.java`、`vo/ModelConfigVO.java`、`vo/ModelOptionVO.java`、`vo/ModelProbeVO.java`、`vo/ChatAgentOptionVO.java`(新增)、`vo/ChatSessionVO.java`、`bo/ResolvedModelSpecBO.java`、`bo/CompiledMasterReleaseBO.java`、`converter/ModelConfigConverter.java`、`converter/ChatSessionConverter.java`、`service/ModelConfigService.java`、`service/AgentConfigService.java`、`service/AgentRuntimeRegistry.java`、`service/ChatService.java`、`controller/ChatController.java`、`controller/AgentConfigController.java`、`mapper/ModelConfigMapper.xml`、新增附件相关 Controller/Service/Mapper/PO/VO/DTO/Assembler。
- 前端：`ModelEditView.vue`、`ModelListView.vue`、`AgentEditView.vue`、`PublishConfirmDialog.vue`、`ReleaseInspectorDrawer.vue`、`ChatWorkspaceView.vue`、`WorkspacePanel.vue`、`WorkspaceComposer.vue`、`WorkspaceMessage.vue`、`chatApi.ts`、`convApi.ts`、`agentConfigApi.ts`、`chatTypes.ts`、`model/management.ts`。
- 契约与数据库：`api/openapi.json`、`deploy/db/v2-init.sql`、`server/v2-server/src/main/resources/db/migration/V1__baseline.sql`、`deploy/db/management-bootstrap.sql`（如新增权限）。

---

## 九、风险与边界

1. **能力声明不可依赖模型名**：同样 `qwen3.5` 架构的不同量化版本 vision 不同，接入时必须如实声明；不按模型名推断、不做自动探测，声明冲突靠发布预检暴露。
2. **静默降级风险**：SDK 对不支持 MIME 的 `DataBlock` 只打 warn 并替换占位文本；平台侧必须在上传/装配环节白名单校验，不能把 PDF 直接包成 `DataBlock`。
3. **热更新与快照漂移**：能力以运行时模型为准，页面初始化要每次读取；发布快照能力仅作发布基线、只读展示与历史追溯。
4. **上下文与内存**：vision 模型 `qwen/qwen4-35b-a3b` 加载实例 `context_length=8192`，页图/长文本解析需限页数、限字符、限图片数量，避免 8192 上下文被打满（模型声明 `max_context_length=1048576` 但实例配置只有 8192）。
5. **观测合规**：Langfuse 现有 `capture-content: true`、`max-content-chars: 32768`，多模态 base64 绝不能进入追踪正文，只记录块类型、MIME、大小与数量。
6. **本地开发配置豁免**：`application.yml` 的本地 LM Studio 地址与 `lm-studio` api-key 可保留；本期不新增能力探测链路，无需推导 LM Studio 自有 API 地址，不新增硬编码凭据。
