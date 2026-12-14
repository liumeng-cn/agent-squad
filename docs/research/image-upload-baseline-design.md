# 统一文件能力落地设计（配置 · 格式注册表 · 统一控件）

状态：2026-12-14 设计稿 v2，不改代码。**本文件是唯一权威落地设计**，取代同文件早期的「仅图片上传收敛版」与 `docs/research/file-parsing-support.md` 中的分期方案；原调研文档的 LM Studio 实测、SDK 能力边界、发布快照与热更新结论继续有效，作为事实依据引用。

**累积设计原则**（前几轮已确认，继续遵守）：
1. 模型能力与参数由接入时**显式声明**，不做任何运行时能力探测；连通性测试只测连通。
2. 文件**必须落库**，且分三层各归其位；base64 不进业务表大字段、日志、SSE 与追踪。
3. **图片和其他文件都是「文件」**：配置骨架、格式注册表、存储、接口、控件一次做成通用件；后续新增格式只加一条声明（+ 可选解析器 / 预览视图），不改页面、表、接口、控件。
4. 能力由后端统一下发，前端不硬编码格式、上限与开关。
5. 展示形态为**附件形式 + 「粘贴即附件」**，不做 MD 内联 base64。

---

## 一、核心抽象：一次到位的三个通用件

| 通用件 | 位置 | 职责 | 后续新增格式时 |
| ---- | ---- | ---- | ---------- |
| **格式注册表** `FileFormat` | `v2/config/properties/FilePolicyProperties` | 唯一事实来源：MIME、扩展名、魔数、大小上限、所需模型能力、投递方式、预览方式、是否可下载 | 加 1 条配置声明 |
| **企业格式白名单** | `squad_user.sq_tenant` | 是否允许上传文件 + 允许哪些格式 | 只改数据 |
| **统一控件族** `FileAttachment*` | `web/workbench/src/shared/components/file/` | 上传、附件条、预览、下载，全部由后端下发的格式描述符驱动 | 零改动 |

**层级**：企业总开关 `file_upload_enabled` → 格式族 `FileKind`（IMAGE / DOCUMENT / AUDIO / VIDEO / OTHER）→ 具体格式 `FileFormat`（`IMAGE_PNG` 等）。企业配「是否支持上传文件」，文件里再细分「支持哪些格式」，正是这两层。

**为什么这样就不会有变数**（对比旧「仅图片」收敛版）：

| 后续变化 | 按文件类型写死控件/配置 | 描述符驱动的统一抽象 |
| ------ | ---------------- | ------------ |
| 加一种图片格式 | 改 `accept`、图标映射、预览分支、魔数校验、前端类型 | 加 1 条格式声明 |
| 放开 PDF | 改上传控件、附件条、预览器、下载、表字段、能力契约、发布预检 | 加 1 条声明 + 1 个解析器 + 1 个 Preview 视图 |
| 放开音频/视频 | 以上再重来一遍 | 同上 |
| 临时关掉某格式 | 前端发版 + 后端发版 | 配置 `enabled=false`，页面能力即时收敛 |
| 某格式改大小上限 | 前端提示 + 后端校验双改 | 改 `maxSizeMb`，前后端同源 |

> 「一次做到位」的准确边界：**骨架、配置模型、表结构、接口、契约、控件一次定型**；具体格式的解析器按启用节奏逐个补，但不再引起骨架变更。这既消除后续变数，也不违背已核实的硬约束（LM Studio 当前只收 `text` / `image_url`）。

---

## 二、格式注册表（平台级，唯一事实来源）

新增 `v2/config/properties/FilePolicyProperties.java`（前缀 `agentsquad.v2.file`，替换原设计中的 `ImagePolicyProperties`），字段带中文注释：

```
enabled               平台文件能力总开关（本地开发默认 true）
formats               List<FileFormatProperties>   格式注册表，见下
maxFileCount          4      单次最多附件数（跨格式统一）
maxTotalSizeMb        10     单次总量上限
maxSidePx             4096   长边上限，仅 IMAGE 族生效
storageMode           LOCAL（本地） / OBJECT（生产对象存储）
storageRoot           本地受控目录（.local/attachments，需 .gitignore）
orphanTtlHours        24     未发送附件的孤儿清理阈值
tenantQuotaMb         1024   单租户附件容量上限
```

`FileFormatProperties`（放在同一 `config.properties` 包，独立顶层类，禁内部类）：

```
code                 格式编码，唯一（IMAGE_PNG），作为全链路引用键
kind                 FileKind：IMAGE / DOCUMENT / AUDIO / VIDEO / OTHER
mime                 精确 MIME（image/png）
extensions           [".png"]
magic                魔数签名，十六进制串；用于防改后缀
maxSizeMb            该格式单文件上限（按格式可不同）
requireCapabilities  List<ModelCapability>，送进模型所需能力，如 ["VISION"]
delivery             FileDelivery：INLINE_IMAGE / EXTRACTED_TEXT / PAGE_IMAGES / DISABLED
previewMode          PreviewMode：THUMBNAIL / PDF_VIEWER / TEXT / AUDIO_PLAYER / NONE
downloadable         true
enabled              是否启用（false 的条目只进管理台目录，不进页面能力）
```

新增三端同步枚举（Java 枚举含中文 `desc` 与 `parse`、TS 字面量联合、`api/openapi.json` 的 `enum`）：`FileKind`、`FileDelivery`、`PreviewMode`、`AttachmentStatus`、`ParseStatus`；`ModelCapability` 扩为 `TEXT` / `VISION`（图像输入）/ `AUDIO`（预留）/ `TOOL_USE` / `REASONING`。

**本期启用条目**（全部 `requireCapabilities=["VISION"]`、`delivery=INLINE_IMAGE`、`previewMode=THUMBNAIL`）：

| code | mime | 扩展名 | magic | maxSizeMb |
| ---- | ---- | ---- | ---- | ---- |
| `IMAGE_PNG` | `image/png` | `.png` | `89504E470D0A1A0A` | 5 |
| `IMAGE_JPEG` | `image/jpeg` | `.jpg` `.jpeg` | `FFD8FF` | 5 |
| `IMAGE_WEBP` | `image/webp` | `.webp` | `RIFF....WEBP` | 5 |

**预置但 `enabled=false` 的条目**（骨架已容纳，放开时只改开关 + 补解析器）：

| code | kind | requireCapabilities | delivery | previewMode | 备注 |
| ---- | ---- | ------------------ | -------- | ----------- | ---- |
| `DOC_PDF_TEXT` | DOCUMENT | `TEXT` | `EXTRACTED_TEXT` | `PDF_VIEWER` | PDFBox 抽文本，限页限字符 |
| `DOC_PDF_PAGES` | DOCUMENT | `VISION` | `PAGE_IMAGES` | `PDF_VIEWER` | 扫描件渲染页图，最多 N 页 |
| `DOC_TXT` / `DOC_MD` / `DOC_CSV` | DOCUMENT | `TEXT` | `EXTRACTED_TEXT` | `TEXT` | 纯文本读取 |
| `DOC_DOCX` / `DOC_XLSX` | DOCUMENT | `TEXT` | `EXTRACTED_TEXT` | `TEXT` | POI 转结构化文本 |
| `AUDIO_WAV` / `AUDIO_MP3` | AUDIO | `AUDIO` | `DISABLED` | `AUDIO_PLAYER` | LM Studio 当前只收 text/image_url，明确不开放 |

**硬约束来源**（不改）：
1. LM Studio `/v1/chat/completions` 实测 `content` 只接受 `text` / `image_url`，`type=file` 返回 400；
2. AgentScope `OpenAIMessageConverter` 只把 `DataBlock` 按 `image/*`、`video/*`、`audio/*` 路由，其他 MIME **静默降级**成占位文本，必须平台侧按 `delivery` 白名单拦截；
3. 已加载 `qwen/qwen4-35b-a3b` 实例 `context_length=8192`；
4. `AgentSession.submit(List<Msg>)` 会把 `Msg` freeze 进 SessionInbox；`JdbcDistributedStore` 已把会话日志写进 `squad_chat.agentscope_store`（`value_json TEXT`）等表，**框架已悄悄落一份 base64 副本**，大小与张数必须收紧；
5. Langfuse `capture-content: true` + `max-content-chars: 32768`，base64 不能进追踪正文。

`formats` 是**配置而非代码分支**：`/chat/capabilities` 只下发 `enabled=true` 且与能力匹配的条目，前端 `accept` 由 `extensions` + `mime` 拼出，不写死字符串。

---

## 三、企业配置：是否支持上传文件 + 格式白名单

### 1. 数据模型

`squad_user.sq_tenant` 增加三列（带中文注释，沿用 `revision` 乐观锁，不新建配置表）：

```sql
file_upload_enabled  BOOLEAN      NOT NULL DEFAULT FALSE,  -- 企业是否允许上传文件
allowed_formats      VARCHAR(512) NOT NULL DEFAULT '',     -- 允许的格式编码，逗号分隔
tenant_profile       VARCHAR(32)  NOT NULL DEFAULT 'GENERAL'  -- 企业类型软标签，非强制分类
```

`allowed_formats` 语义（避免二义）：
- **空串（推荐默认）** = 跟随平台默认启用集；平台上线新格式后企业自动可用，不用逐企业改数据；
- **非空** = 企业显式子集，只允许其中且平台仍 `enabled=true` 的格式；
- 企业白名单**只能收窄、不能放宽**：服务端取交集时始终以平台 `enabled` 为先决条件。

`TenantProfile` 枚举（跨模块共享，含中文 `desc` 与 `parse`）：`GENERAL` / `CUSTOMER_SERVICE` / `ASSISTANT` / `KNOWLEDGE` / `ANALYSIS` / `OTHER`。仍是**软标签**，只影响占位文案、快捷提问建议与创建时的开关建议默认值，不参与权限、路由、强校验。

三端同步：Java 枚举、TS 字面量联合、`openapi.json` 的 `enum`；数据库用 `VARCHAR` 存编码，加画像值不改表结构。

### 2. 接口与代码

- `TenantSaveDTO` 增加 `fileUploadEnabled`、`allowedFormats: Set<String>`（校验编码必须存在于平台格式目录）、`tenantProfile`；`TenantVO` / `TenantBO` / `TenantPO` / `TenantConverter` 同步补字段与中文注释。
- `TenantMapper.xml`：`tenantProjection` / `tenantOptions` / `tenantDetail` 补列；`updateTenant` 扩参后仍是带 `revision` 的条件更新（**禁 `FOR UPDATE`**）。
- 新增 `GET /v2-server/api/v2/file-formats`：返回**全量格式目录**（含 `enabled=false`），供管理台「允许的格式」多选渲染，选项按 `FileKind` 分组、带中文描述与大小上限；管理台与聊天页共用同一份 TS 类型，不各自硬编码。
- 权限沿用 `management:tenant:update/create/query`，不新增权限码。

### 3. 页面

`TenantListView.vue` 弹窗在「企业名称/企业编码」下依次放：**「支持文件上传」总开关** → **「允许的格式」多选**（由 `/file-formats` 驱动，按格式族分组，留空提示「跟随平台默认」）→ **「企业类型」下拉**；列表加「文件上传」状态列与「企业类型」标签列。`tenantApi.ts` 的 `TenantItem` / `TenantSaveInput` 同步。创建企业时按画像给 `fileUploadEnabled` 一个**建议默认值**（客服/助手默认开），始终可改。

### 4. 跨模块读取

v2-server 与企业目录权威 user-server 同库 `agent_squad`、仅 `currentSchema` 不同。**沿用跨 schema 只读 Mapper**：`TenantFeatureMapper.xml` 只读 `SELECT file_upload_enabled, allowed_formats, tenant_profile FROM squad_user.sq_tenant WHERE tenant_id = #{tenantId}`，不写、不建事务、不引入 Feign。服务真正拆分时再换 `user-api` 内部接口 + 短缓存。

### 5. 数据库基线同步

`deploy/db/v2-init.sql`、`server/user/user-server/src/main/resources/db/schema.sql`、`server/user/user-server/src/main/resources/db/migration/V1__baseline.sql` 三处同时加列与注释；改完执行 `python3 tools/check_sql_concurrency.py`。未经要求不执行真实库删除/重建/清空。

---

## 四、能力判定：格式级四维交集

页面「是否有上传按钮、能选哪些格式」由后端逐格式计算，不是单一布尔：

```
① 企业 file_upload_enabled
② 企业 allowed_formats（空 = 平台默认启用集）
③ 平台 FilePolicyProperties.enabled + formats[].enabled
④ 运行时模型 capabilities ⊇ formats[].requireCapabilities
        ↓ 逐格式求交
ChatCapabilityVO.fileUploadEnabled + enabledFormats[] + accept[] + filePolicy
```

**为什么比原来的三级布尔交集更通用**：`requireCapabilities` 是格式自己的声明——图片要 `VISION`、PDF 抽文本只要 `TEXT`、扫描件页图要 `VISION`、音频要 `AUDIO`。模型切成非 vision 时，图片格式自动从 `enabledFormats` 消失，而 TEXT 类格式（若已启用）仍可保留；「发布配置不同模型 → 页面功能初始化有差异」由此自然表达，不用为每种格式加一段开关代码。

> **热更新一致性不变**：Agent 运行模型来自 `sq_agent_version.model_id` → 发布定格 `model_snapshot` → `AgentRuntimeRegistry.resolveRuntimeModelSpec()` 优先读最新启用模型。能力必须在**每次打开会话时重算**，不能只在保存 Agent 或新建对话时取一次；发布快照能力只作基线/只读追溯。

`ModelCapability` 声明仍由 `sq_model_config.capabilities VARCHAR(128) DEFAULT 'TEXT'`（`revision` 条件更新）承载，`ModelSaveDTO.capabilities` 校验非空且必含 `TEXT`；`ModelEditView` 的「03 能力与推理参数」多选、`ModelListView` 能力标签列、`ModelOptionVO.parameterHints` 只读投影都不变。`publish-preview` 的冲突校验升级为**格式级**：企业允许了某格式但模型缺 `requireCapabilities` 时，中文提示列出具体格式名与缺失能力，把声明错配挡在发布前。

`AgentEditView.vue` 的能力摘要卡改为展示「该模型可接收的格式族」：由 `capabilities` × 格式目录算出 `supportedFormats`，选非 vision 模型时提示「图片类格式将不可用，页面上传入口自动收敛」，比写死「不会显示上传按钮」更通用。

---

## 五、统一控件：上传 / 下载 / 预览

**核心约定：控件只认 `FileFormatDescriptor`，不认具体格式。** 前端不出现 `mime === 'image/png'` 之类分支；所有差异由后端描述符的 `kind` / `previewMode` / `downloadable` 驱动。

### 1. 组件族（`shared/components/file/`，独立顶层文件）

| 文件 | 职责 |
| ---- | ---- |
| `FileUploadButton.vue` | 由描述符拼出 `:accept`，`multiple`；统一拦截 `paste` / `drop`（读 `clipboardData.files` / `dataTransfer.files`）走同一上传流程 |
| `FileAttachmentBar.vue` | composer 上方附件条，逐项渲染，超 `maxFileCount` 禁用并提示 |
| `FileAttachmentChip.vue` | 单个附件：图标按 `previewMode` 映射、文件名、大小、进度、失败重试、删除；不渲染 base64 |
| `FilePreviewDialog.vue` | 统一预览器，按 `previewMode` 分派到独立视图 `ThumbnailPreview.vue` / `TextPreview.vue` / `PdfPreview.vue` / `AudioPreview.vue` / `NonePreview.vue`；未实现的 mode 降级 `NonePreview` + 下载按钮，不报错 |
| `useFileAttachments.ts` | composable，统一状态机（上传中/就绪/失败）与上传、预览、下载、删除 API 调用 |
| `fileTypes.ts` | `FileFormatDescriptor`、`ChatAttachment`、`FileKind` / `PreviewMode` 等字面量联合 |

`WorkspaceComposer.vue` 只挂载 `FileUploadButton` + `FileAttachmentBar`，通过 `v-if="capability.fileUploadEnabled"` 控制；`WorkspaceMessage.vue` 渲染附件摘要卡（`ChatHistoryMessageVO.attachments`）。上传中用 `URL.createObjectURL` 本地预览，历史走独立鉴权接口。

### 2. 与格式无关的统一接口

| 接口 | 用途 | 响应 |
| ---- | ---- | ---- |
| `GET /v2-server/api/v2/file-formats` | 全量格式目录（管理台配置用） | `ApiResult<List<FileFormatVO>>` |
| `GET /v2-server/api/v2/chat/capabilities?convId=` | 页面初始化能力（企业+平台+格式+运行时模型） | `ApiResult<ChatCapabilityVO>` |
| `GET /v2-server/api/v2/chat/agents` | 补齐已有 openapi 契约，选型标注能力 | `ApiResult<List<ChatAgentOptionVO>>` |
| `POST /v2-server/api/v2/chat/attachments` | `multipart/form-data` 上传 | `ApiResult<ChatAttachmentVO>` |
| `GET /v2-server/api/v2/chat/attachments/{id}/preview` | 按 `previewMode` 返回缩略图/文本/原文件片段 | 原始结构（文件下载豁免，不走 `ApiResult`） |
| `GET /v2-server/api/v2/chat/attachments/{id}/download` | 下载原文件，`Content-Disposition: attachment; filename*=UTF-8''...` | 原始结构 |
| `DELETE /v2-server/api/v2/chat/attachments/{id}` | 软删未发送附件，二进制延迟清理 | `ApiResult<Boolean>` |
| `PUT /user-server/api/v2/users/management/tenants/{tenantId}`（扩展） | 企业开关、格式白名单、画像 | 沿用 `revision` 条件更新 |

`ChatAttachmentVO` 只回摘要（`attachmentId`、`fileName`、`formatCode`、`kind`、`mime`、`sizeBytes`、`status`、`parseStatus`、`previewMode`、`previewUrl`、`downloadUrl`、`metadata` 摘要），**绝不回 `storage_key` 与二进制**；控件直接用 `previewUrl` / `downloadUrl`，不自行拼 URL。预览与下载共用 `tenant_id + conv_id + user_id` 三重鉴权，`Cache-Control: private`。

### 3. 展示形态（结论保留）

**附件形式 + 「粘贴即附件」**，不做 MD 内联 base64、不做外链图片。理由：`text` part 不会解析 MD 里的图片（等于两套链路）；`ChatMessageDTO.message` 上限 20000 字符，5MB 图 base64 直接爆掉；还会污染 SSE、历史、SessionInbox、Langfuse 追踪。文本中出现的 MD 图片语法按字面量文本传给模型，并在上传提示中说明，避免「用户以为传了图、模型只看到字符串」的静默语义错配。

---

## 六、存储与生命周期（通用化）

### 1. 三层持久化（不变）

| 层 | 内容 | 落点 |
| -- | ---- | ---- |
| 元数据 | 业务ID、归属、格式、大小、状态、校验和、存储键 | `squad_chat.sq_chat_attachment` |
| 原始二进制 | 文件本体 | `LOCAL` 受控目录 / `OBJECT` 独立 bucket |
| 送模型 base64 | `Msg` 里的 `DataBlock` | AgentScope `agentscope_*` 表（框架行为，不可控、不可删） |

`ChatAgentFactory` 用 `JdbcDistributedStore.create(dataSource, dialect)` 构造 `RemoteFilesystem` 与 `WorkspaceSessionLogStore`，`v2-init.sql` 已建 `squad_chat.agentscope_store`（`value_json TEXT`）、`agentscope_sessions`、`agentscope_snapshots`（`data BYTEA`）。框架副本无业务ID、无租户/会话索引、无预览鉴权、无清理策略，且 `ChatSessionConverter.addUserMessages()` 只调 `getTextContent()`，多模态消息在历史投影里会丢失——必须另建**权威附件存储**，同时把框架副本当作体积成本，用大小/张数/配额压住。

### 2. 通用附件表

```
id, attachment_id, tenant_id, conv_id, user_id, interaction_id,
file_name, format_code, file_kind, mime, size_bytes,
checksum_sha256, storage_mode, storage_key,
delivery_mode, parse_status (NONE/PARSING/READY/FAILED),
status (UPLOADING/READY/ATTACHED/ORPHAN/DELETED),
metadata JSONB,        -- 图片宽高、PDF 页数、音频时长等按格式扩展
parsed_at, attached_at, 公共审计字段, deleted_at
UNIQUE (conv_id, attachment_id)
INDEX (tenant_id, conv_id, interaction_id)
INDEX (tenant_id, status, create_time)
```

- 相对早期方案的变化：`width` / `height` 等**图片专用列移入 `metadata` JSONB**（固定结构用强类型、动态扩展在边界用 JSON，符合项目模型约定）；新增 `format_code`、`file_kind`、`delivery_mode`、`parse_status`，使表不随格式种类改结构。
- `format_code` 引用格式注册表的 `code`（应用层校验，不建物理外键）；`checksum_sha256` 做完整性校验与同会话去重，不做跨租户全局去重。
- **二进制不进 `BYTEA` / `TEXT`**：5MB × 4 张会放大 WAL、备份、复制、Vacuum 压力，且与框架副本重复。
- `LOCAL` 目录 `{storageRoot}/{tenantId}/{convId}/{attachmentId}.{ext}`，生产/多实例切 `OBJECT` 独立 bucket；不复用 Langfuse 的 `langfuse` bucket（观测系统私有），可同 MinIO 实例另建 bucket 与凭据。

### 3. 生命周期状态机

| 阶段 | 动作 |
| ---- | ---- |
| 上传完成 | 短事务写元数据 `status=READY`，二进制落存储；唯一约束防重复 |
| 需解析的格式 | 提交后异步解析，`parse_status=PARSING → READY/FAILED`，失败给中文原因并允许重试/删除 |
| 未发送 | 超 `orphanTtlHours` 由 `scheduler` 标记 `ORPHAN` 并清理二进制与元数据行 |
| 发送成功 | 回填 `interaction_id`、`attached_at`、`status=ATTACHED`，随会话长期保留供历史回看 |
| 删除 / 会话归档 | 软删 `deleted_at`，二进制延迟清理，不做即时删除 |
| 预览 / 下载 | 三重鉴权，只认 `storage_key` |

清理任务入口放 `scheduler`、配置归 `config.properties`、事务留 `ChatAttachmentService`（AGENTS.md 第三节）。配额按 `tenant_id` 汇总 `size_bytes` 校验。元数据在业务库、二进制在目录/对象存储，需同一备份窗口并用 `checksum_sha256` 校验；框架 `agentscope_*` 表随会话备份，不单独清理（删了会破坏会话恢复）。

### 4. 提交链路（五段式）

```
① 校验：企业开关/白名单/平台策略/格式魔数与大小/张数/尺寸/配额/运行时能力
② 前置查询：conv、tenant feature、格式描述符、运行时能力、附件元数据
③ 纯内存封装：FileContentAssembler 静态类，按 delivery 分派，不做 IO
④ 短事务落库：附件元数据状态迁移 + 发送
⑤ 提交后异步：解析（如需）、孤儿清理、观测
```

`FileContentAssembler`（替换 `ImageContentAssembler`）按 `FileDelivery` 分派静态纯内存方法：`INLINE_IMAGE → DataBlock(Base64Source)`、`EXTRACTED_TEXT → TextBlock`（带文件名/页码标注）、`PAGE_IMAGES → 多个 DataBlock(image/png)`；`DISABLED` 或未实现的 delivery **抛明确业务拒绝**，绝不包成 `DataBlock` 让 SDK 静默降级。本期只落地 `INLINE_IMAGE` 分支，其余分支预留签名但返回 `ApiCode` 拒绝，保证加解析器时不动骨架。

`ChatService` 用 `UserMessage(List<ContentBlock>)` 调 `AgentSession.submit(idempotencyKey, List<Msg>)`，`interactionId` 继续作幂等键。`ChatMessageDTO.message` 的 `@NotBlank` 放宽为「正文与附件至少有一个」，增加 `attachmentIds`，openapi 同步去掉 `minLength` 与 `required.message`。历史关联靠 `interaction_id` 批量查附件摘要附到 `ChatHistoryMessageVO.attachments`，**不往 Prompt 塞结构化标记**。`ModelIoTracingMiddleware` / `LangfuseTraceSerializer` 按块类型、格式编码、MIME、大小、数量记录，禁止输出 base64。

---

## 七、能力契约

`GET /chat/capabilities` 返回 `ChatCapabilityVO`（`ApiResult` 包装），新建/已建档会话都调，是前端唯一能力来源：

```jsonc
{
  "tenantProfile": "CUSTOMER_SERVICE",
  "tenantProfileDesc": "客服",
  "tenantFileUploadEnabled": true,
  "fileUploadEnabled": true,          // 四维交集后的最终结论
  "disabledReasons": [],              // TENANT_DISABLED / PLATFORM_DISABLED / NO_ENABLED_FORMAT / MODEL_CAPABILITY_MISSING
  "agentCode": "...", "releaseId": "...",
  "modelCapabilities": ["TEXT", "VISION", "REASONING"],
  "filePolicy": {
    "maxFileCount": 4, "maxTotalSizeMb": 10, "maxSidePx": 4096,
    "accept": [".png", ".jpg", ".jpeg", ".webp", "image/png", "image/jpeg", "image/webp"]
  },
  "formats": [                        // 已生效的格式描述符，驱动统一控件
    {
      "code": "IMAGE_PNG", "kind": "IMAGE", "mime": "image/png",
      "extensions": [".png"], "maxSizeMb": 5,
      "requireCapabilities": ["VISION"], "delivery": "INLINE_IMAGE",
      "previewMode": "THUMBNAIL", "downloadable": true, "label": "PNG 图片"
    }
  ],
  "placeholder": "描述你遇到的问题，可附上截图…"   // 按企业类型给出，不 hardcode 在前端
}
```

前端初始化时序与按钮矩阵：`ChatWorkspaceView.vue` 在 `onMounted` 与 `watch(convId)` 调 `readCapabilities(convId)` 注入 `WorkspacePanel` → `WorkspaceComposer`；**已建档会话每次打开都重读**。

| `fileUploadEnabled` | 上传按钮 | composer 提示 | 其他 |
| ------------------- | ------- | ----------- | ---- |
| `false` | 隐藏（`v-if`，非仅禁用） | `placeholder` 纯文本文案 + 中文原因（`disabledReasons`） | `attachmentIds` 一律不下发 |
| `true` | 显示，`accept` 由 `filePolicy.accept` 驱动 | 按画像文案 + 格式/大小/张数提示（从 `formats` 生成） | 附件条、消息附件卡片 |
| 会话中途能力降级 | 立即收敛 | 中文降级提示 | 已排队附件按 `ApiCode` 业务拒绝 |

上传与发送接口按**同一份四维规则**做服务端二次校验：任一不满足返回 HTTP 200 + `ApiCode` 中文原因；`attachmentIds` 中的附件必须属于当前 `convId` 与租户，且 `format_code` 仍在生效集合内。前端隐藏按钮只影响体验，不构成安全边界。

`chatApi.ts` 增加 `readCapabilities()` / `listChatAgents()` / `uploadAttachment()` / `downloadAttachment()`；`chatTypes.ts` 增加 `ChatCapability`、`ChatAttachment`、`FileFormatDescriptor`；`fileTypes.ts` 放共享枚举与类型。

OpenAPI 新增/修改 schema：`ChatCapabilityVO`、`ChatAttachmentVO`、`FileFormatVO`、`ChatAgentOptionVO`（扩展）、`ChatMessageDTO`（扩展）、`ChatHistoryMessageVO`（扩展）、`ModelOptionVO` / `ModelConfigVO` / `ModelSaveDTO`（扩展）、`TenantSaveDTO` / `TenantVO`（user-server 契约，若未收录则补齐）、枚举 `FileKind` / `FileDelivery` / `PreviewMode` / `ModelCapability` / `TenantProfile` / `AttachmentStatus` / `ParseStatus`。

---

## 八、改动文件清单（预估）

**common / user-server / user-api**：`enums/TenantProfile.java`（新增）、`TenantPO.java`、`TenantSaveDTO.java`、`TenantVO.java`、`TenantBO.java`、`TenantConverter.java`、`TenantMapper.java` / `TenantMapper.xml`、`TenantManagementService.java`、三份 SQL 基线。

**v2-server**：`config/properties/FilePolicyProperties.java` + `FileFormatProperties.java`（新增）、`enums/`（`ModelCapability`、`FileKind`、`FileDelivery`、`PreviewMode`、`AttachmentStatus`、`ParseStatus` 新增）、`config/FileFormatCatalog.java`（可选：格式目录只读聚合，静态类）、`po/ModelConfigPO.java`、`po/ChatAttachmentPO.java`（新增）、`dto/ModelSaveDTO.java`、`dto/ChatMessageDTO.java`、`vo/ModelConfigVO.java`、`vo/ModelOptionVO.java`、`vo/ChatAgentOptionVO.java` + `ChatCapabilityVO.java` + `ChatAttachmentVO.java` + `FileFormatVO.java`（新增）、`vo/ChatHistoryMessageVO.java`、`bo/ResolvedModelSpecBO.java`、`bo/CompiledMasterReleaseBO.java`、`converter/ModelConfigConverter.java`、`converter/ChatSessionConverter.java`、`service/ModelConfigService.java`、`service/AgentConfigService.java`、`service/AgentRuntimeRegistry.java`、`service/ChatService.java`、`service/ChatAttachmentService.java`（新增）、`scheduler/AttachmentCleanupScheduler.java`（新增）、`utils/FileContentAssembler.java`（新增静态类）、`controller/ChatController.java`、`controller/ChatAttachmentController.java` + `FileFormatController.java`（新增）、`controller/AgentConfigController.java`、`mapper/ModelConfigMapper.xml`、`mapper/TenantFeatureMapper.xml` + `ChatAttachmentMapper.xml`（新增）、`db/migration/V1__baseline.sql`。

**前端**：`views/TenantListView.vue`、`views/ModelEditView.vue`、`views/ModelListView.vue`、`views/AgentEditView.vue`、`components/agent-config/PublishConfirmDialog.vue`、`ReleaseInspectorDrawer.vue`、`api/tenantApi.ts`、`api/agentConfigApi.ts`、`api/fileFormatApi.ts`（新增）、`model/agentConfig.ts`、`model/management.ts`、`shared/components/file/`（组件族 7 个文件 + composable + 类型）、`features/chat/workspace/ChatWorkspaceView.vue`、`WorkspacePanel.vue`、`WorkspaceComposer.vue`、`WorkspaceMessage.vue`、`api/chatApi.ts`、`model/chatTypes.ts`。

**契约与脚本**：`api/openapi.json`、`deploy/db/v2-init.sql`、`tools/check_sql_concurrency.py`（验证，不修改）、`.gitignore`（`.local/attachments`）。

> 明确不动：`ModelProbeDTO` / `ModelProbeVO` / `ModelConfigService.probe()` / `sendProbeRequest()` 与「测试连通性」按钮保持原样，只测连通、不碰能力。

---

## 九、实施阶段（骨架一次定型，格式按节奏放开）

**阶段 1 · 通用骨架与配置（一次性做完，后续不再改结构）**
`FileKind` / `FileDelivery` / `PreviewMode` 等枚举三端同步 → `FilePolicyProperties` 格式注册表与 `/file-formats` 目录接口 → 企业三列 + PO/DTO/VO/Mapper/三份基线 + `TenantListView` 总开关与格式多选 → `ModelCapability` 与 `sq_model_config.capabilities` + `ModelEditView` 能力多选 → `ModelOptionVO.parameterHints` 与 `AgentEditView` 格式族摘要卡 → 发布快照能力与发布预检**格式级**冲突校验 → 四维交集计算与 `GET /chat/capabilities`、`/chat/agents` → 前端能力读取与上传按钮 `v-if`。

**阶段 2 · 首批格式启用 + 统一控件全链路**
`sq_chat_attachment`（通用字段、`metadata` JSONB）与 V2 基线同步并跑 `check_sql_concurrency.py` → 本地受控目录与 `.gitignore` → 上传/**预览**/**下载**/软删接口与三重鉴权 → 孤儿清理与租户配额 → `FileContentAssembler` 的 `INLINE_IMAGE` 分支 → `ChatMessageDTO.attachmentIds` 与 `List<Msg>` 提交 → `ChatSessionConverter` 附件摘要投影 → 追踪中间件按格式与大小记录 → `shared/components/file/` 组件族全量落地，`WorkspaceComposer` / `WorkspaceMessage` 接入 → 启用 3 条图片格式声明。

**后续 · 新增格式**（不改骨架）
配置里加/启用一条 `FileFormatProperties` → 若 `delivery` 非 `INLINE_IMAGE`，补一个解析器（PDFBox / POI）与 `FileContentAssembler` 对应静态分支 → 若 `previewMode` 未实现，补一个独立 Preview 视图 → 企业按需调整 `allowed_formats`。表、接口、契约、控件、页面能力计算**均不改动**。

每阶段结束执行：`mvn -f server/pom.xml -B -ntp test`、`npm --prefix web/workbench test`、`npm --prefix web/workbench run build`、`python3 tools/check_sql_concurrency.py`、`python3 tools/check_runtime_safety.py`；并用本地 `qwen/qwen4-35b-a3b`（vision）与 `qwen3-4b-instruct-2507-mlx`（无 vision）验证「不同模型 → 生效格式集合 → 页面功能差异」。

---

## 十、风险与边界

1. **声明即事实，运维对声明负责**：模型能力与参数由接入时如实声明，不按模型名推断、不做自动探测；格式所需能力由格式注册表声明。填错的后果是页面功能错配，靠发布预检的格式级冲突校验与连通性结果人工核对暴露。
2. **格式注册表是配置的单点权威**：任何 MIME / 扩展名 / 魔数 / 大小 / 能力依赖 / 投递 / 预览方式只在 `FilePolicyProperties` 定义一次；前后端、管理台、校验、契约都由它派生，禁止在别处复制字符串常量。
3. **静默降级**：`DISABLED` 或未实现的 `delivery` 一律在上传/装配环节拒绝，绝不包成 `DataBlock` 让 SDK 替换成占位文本；`previewMode` 未实现时降级 `NonePreview` + 下载，不抛错。
4. **热更新漂移**：能力以运行时模型为准，页面初始化每次重读；发布快照能力只作基线与只读追溯。
5. **跨 schema 只读边界**：`TenantFeatureMapper` 只读 `squad_user.sq_tenant` 三列，不写不建事务；服务拆分时替换为内部接口。
6. **上下文与内存**：5MB × 4 张是上限而非目标值；`context_length=8192` 下如需按模型收敛 `maxFileCount`，后续在模型配置里显式增加 `contextLength` 声明字段，不通过运行时探测获取。
7. **观测合规**：base64 绝不进入日志、SSE 正文、Langfuse 追踪与业务表大字段。
8. **企业类型是软标签**：不参与权限、路由、强校验；只做文案与默认值锚点。
9. **存储与元数据一致性**：二进制与元数据分处两套存储，需同一备份窗口并用 `checksum_sha256` 校验；框架 `agentscope_*` 表里的 base64 副本不可清理（会破坏会话恢复），只能靠大小/张数/租户配额压住体积；`LOCAL` 模式仅限本地开发，多实例部署必须切 `OBJECT`。
10. **新增格式不改骨架是本设计的验收标准**：若放开 PDF 或音频时需要改表结构、接口、控件分支或能力契约，说明抽象没做到位，应先回到格式注册表补声明能力，而不是加特例代码。
