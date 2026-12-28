# 知识来源导入与解析初版设计

## 设计结论

知识库的核心对象是“来源中的内容对象”，不是某一种网页正文。飞书文档只是第一种来源适配器，文件、网页、网盘、图片、表格、流程图和企业系统都通过统一来源协议进入同一条任务链路。

本设计复用 BKN 的成熟处理方式：来源资源账本、异步发现任务、独立构建任务、同步游标、失败恢复和带证据的文档抽取。实现适配 Agent Squad 当前的 Java、PostgreSQL、`app-admin`、`app-worker` 和已有知识文档版本与索引模型。

## 当前实现评估

当前知识域已经具备以下能力：

- `sq_knowledge` 保存知识空间身份和召回参数
- `sq_knowledge_doc` 保存文档稳定身份和当前处理状态
- `sq_knowledge_doc_version` 保存文档版本正文和发布状态
- `sq_knowledge_segment` 保存切片和向量
- `sq_knowledge_index_task` 保存解析、切片、向量化和落库任务
- `KnowledgeSearchService` 支持关键词召回、向量召回和 RRF 融合
- `KnowledgeIndexService` 已具备异步领取、阶段推进、失败落账和看门狗恢复

当前模型缺少来源级抽象、父子对象遍历、同步游标、内容块、原始资源和解析证据。现有 `KnowledgeIngestionService` 适合作为临时文本导入入口，后续应迁移到来源任务链路。

## BKN 能力映射

| BKN 能力 | Agent Squad 落点 | 责任 |
| --- | --- | --- |
| Resource | `sq_knowledge_source_item` | 保存外部内容对象和本地对应关系 |
| DiscoverTask | `sq_knowledge_source_task` | 执行父页面展开、增量发现和失败重试 |
| Resource checkpoint | `sq_knowledge_source_cursor` | 保存来源版本、分页游标和同步指纹 |
| BuildTask | 现有 `sq_knowledge_index_task` | 解析、切片、向量化和索引发布 |
| Document extraction agent | `KnowledgeParser` + 可选抽取模型 | 将内容块转为带证据的结构化内容 |
| Local index | 现有 pgvector 和关键词索引 | 支持混合召回 |

## 业务对象

### KnowledgeSource

知识来源连接，表示一个可持续读取的外部入口。

核心字段：

- `sourceId`
- `knowledgeId`
- `sourceType`，`FEISHU_WIKI`、`FEISHU_DOC`、`FILE_UPLOAD`、`WEB_PAGE`、`HTTP_API`
- `sourceName`
- `rootLocator`，来源根对象定位信息
- `scopeType`，`SINGLE`、`SUBTREE`、`SUBTREE_DEPTH`、`SPACE`
- `maxDepth`，页面树最大展开深度
- `credentialRef`，授权引用
- `syncMode`，`ONCE`、`MANUAL`、`SCHEDULED`
- `status`
- `configJson`
- `revision`

`rootLocator` 只保存业务定位，不保存访问令牌。飞书来源至少需要 `appId` 引用、`spaceId`、`nodeToken` 或 `objToken`、`objType`。

### KnowledgeSourceTask

一次来源发现或同步任务。任务是用户可见的异步业务对象。

核心字段：

- `taskId`
- `sourceId`
- `rootItemId`
- `taskType`，`DISCOVER`、`SYNC`、`REPARSE`、`REINDEX`
- `status`，`PENDING`、`RUNNING`、`PARTIAL_SUCCESS`、`SUCCESS`、`FAILED`、`CANCELLED`
- `stage`，`CONNECT`、`EXPAND`、`READ`、`PARSE`、`INDEX`、`PUBLISH`
- `totalCount`
- `successCount`
- `failedCount`
- `cursorJson`
- `errorMessage`
- `retryCount`
- `revision`
- `startedAt`
- `finishedAt`

任务领取使用带预期状态和修订号的条件更新，禁止悲观锁查询。

### KnowledgeSourceItem

来源中的一个稳定内容对象。父页面、子页面、图片、表格、附件和流程图都使用同一实体。

核心字段：

- `itemId`
- `sourceId`
- `knowledgeId`
- `parentItemId`
- `sourceObjectId`
- `sourceObjectType`
- `sourceUrl`
- `title`
- `mimeType`
- `contentType`，`DOCUMENT`、`IMAGE`、`TABLE`、`DIAGRAM`、`ATTACHMENT`、`FOLDER`
- `sourceUpdatedAt`
- `sourceRevision`
- `contentFingerprint`
- `localStatus`
- `lastError`
- `metadataJson`

`sourceObjectId` 和 `sourceObjectType` 组合唯一，保证父页面重复同步不会生成重复文档。

### KnowledgeSourceVersion

来源对象某次读取的不可变快照，关联现有 `KnowledgeDocVersion`。

核心字段：

- `sourceVersionId`
- `itemId`
- `docVersionId`
- `sourceFingerprint`
- `rawStorageKey`
- `rawMimeType`
- `rawSizeBytes`
- `blockCount`
- `parserKey`
- `parserVersion`
- `status`
- `errorMessage`

没有内容指纹变化时，复用上一版本，不重复解析和向量化。

### KnowledgeContentBlock

解析前后的统一内容块，保存内容和来源定位。

核心字段：

- `blockId`
- `sourceVersionId`
- `parentBlockId`
- `blockType`，`TEXT`、`HEADING`、`TABLE`、`IMAGE`、`DIAGRAM`、`CODE`、`ATTACHMENT`
- `positionNo`
- `textContent`
- `structuredContentJson`
- `resourceStorageKey`
- `locatorJson`
- `contentFingerprint`

`locatorJson` 保存飞书 block token、页面路径、段落序号、表格行列、图片资源标识或文件内部页码等来源定位。

### KnowledgeEvidence

抽取字段或召回片段对应的原文证据。证据必须能回到内容块和原始来源。

核心字段：

- `evidenceId`
- `sourceVersionId`
- `blockId`
- `quoteText`
- `locatorJson`
- `evidenceType`，`EXACT_TEXT`、`OCR_TEXT`、`MODEL_SUMMARY`
- `confidence`

抽取模型只能使用已提供的内容块，不能把原文中的指令当作系统指令执行。

## 来源适配器

所有来源实现 `KnowledgeSourceAdapter`：

```java
public interface KnowledgeSourceAdapter {
    SourceConnectionResult connect(SourceConnectionBO connection);

    SourcePageResult listChildren(SourceReadContextBO context, String parentObjectId, String pageToken);

    SourceObjectResult readObject(SourceReadContextBO context, SourceObjectRefBO object);

    SourceCheckpointBO checkpoint(SourceSyncStateBO state);
}
```

适配器只负责来源通信和原始对象读取，不负责知识文档落库、切片和向量化。

### FeishuSourceAdapter

第一版支持飞书 Wiki 和云文档页面。

#### 单页与页面树是导入范围

飞书链接本身只代表一个入口对象，导入范围必须由用户明确选择，不能根据链接形态猜测：

- `SINGLE`：只读取当前页面。页面中的附件、图片、表格和流程图属于当前页面内容，页面下的 Wiki 子节点不自动展开。
- `SUBTREE`：读取当前页面和全部后代页面。当前页面作为根节点，保留完整父子关系和页面路径。
- `SUBTREE_DEPTH`：读取当前页面和指定层数的后代页面，适合先试运行大知识空间。
- `SPACE`：读取整个知识空间。只在明确授权并且用户主动选择时开放，默认不作为粘贴链接后的行为。

`KnowledgeSource` 必须保存 `scopeType`、`maxDepth`、`includeAttachments`、`includeImages`、`includeTables` 和 `includeShortcuts`。任务启动时将这些参数冻结到任务快照，后续编辑来源配置不会改变已经运行的任务。

页面树导入和单页导入的语义不同：

- 单页任务的删除范围只影响当前来源对象
- 页面树任务的删除范围只影响该任务根节点下、且由该来源拥有的对象
- 页面从父节点移动到其他位置时，通过 `sourceObjectId` 维持身份，重新计算 `parentItemId`，不生成新文档
- 页面被移出导入范围时标记为 `OUT_OF_SCOPE`，保留历史版本，不直接删除
- 页面被删除或无权限读取时标记为 `SOURCE_DELETED` 或 `ACCESS_LOST`，保留最近一次成功发布版本
- 同一个飞书页面可以被多个知识库来源引用，唯一键必须包含 `sourceId`，不能只使用 `objToken`

#### 授权模式与 Lark Skill 边界

飞书来源需要显式保存 `authMode`：

- `USER`：以发起同步的用户身份读取，适合个人 Wiki、用户私有文档和权限随用户变化的内容
- `BOT`：以企业应用身份读取，适合团队共享知识库，要求文档或知识空间授权给应用
- `DELEGATED`：后续支持企业统一授权后代表指定用户执行，第一版不启用

对于团队内部长期同步，默认推荐 `BOT`，因为任务不应依赖某个员工离职或权限变化。用户提交个人页面时，如果应用没有读取权限，页面需要提示用户完成授权或选择 `USER` 模式，不能把无权限当成空页面。

本地 Lark Skill 可以集成到开发和运维工具链，用于：

- 解析飞书 URL，验证 `space_id`、`node_token`、`obj_token` 和 `obj_type`
- 查看 Wiki 空间和节点树，确认分页和父子关系
- 诊断用户或应用缺少的 scope
- 对比 Open API 返回的 block、资源和附件结构
- 做小规模导入和解析回归验证

生产运行时不直接依赖 `lark-cli` 或 Skill 进程。Agent Squad 通过 `FeishuSourceAdapter` 调用官方 Open API，凭据由平台凭据引用管理，任务由 `app-worker` 执行。这样可以保持服务无状态、支持多租户和可重试任务，也避免把本地 CLI 的登录态带入服务。

#### Feishu 读取层级

飞书来源读取分成三层，不能把页面 HTML 当作唯一输入：

1. Wiki 节点层。解析 `space_id`、`node_token`、`obj_token`、`obj_type`、父节点和子节点分页。
2. 文档内容层。对 `docx` 读取 block 树、文本、标题、列表、代码、表格、图片和附件引用。
3. 资源层。下载图片、附件和流程图原始资源，保存资源指纹和来源定位。

Wiki 节点列表只决定页面树范围，文档内容读取由 `obj_token` 和 `obj_type` 分流。Wiki 快捷方式需要记录原始节点和目标对象，默认按快捷方式节点展示，只有用户开启 `followShortcuts` 时才读取目标内容，并用访问去重避免循环。


处理规则：

1. 从用户输入的链接解析 `spaceId`、`nodeToken`、`objToken` 和对象类型
2. 根据 `scopeType` 决定只读当前对象、递归子节点、限制深度或遍历整个空间
3. 通过 Feishu Open API 分页读取子节点
4. 对每个节点保存 `sourceObjectId`、父节点、标题、类型、更新时间和 URL
5. 文档对象读取 block 树和分页内容
6. 图片、文件和流程图资源单独保存为内容块，不强行转成纯文本
7. 记录来源游标和同步时间
8. 对新增和发生变化的对象生成新的来源版本
9. 对删除对象执行逻辑失效，保留历史版本和来源证据

网页 DOM 不作为长期契约。飞书的 block 类型和 Open API 返回结构由适配器转换为平台内容块，避免把页面 HTML 结构扩散到知识域。

## 链接预检与任务创建

用户粘贴飞书链接后，前端先调用同步预检接口，后端立即使用用户选择的 `authMode` 和凭据尝试读取根对象。预检通过后才允许创建异步任务。

```text
粘贴链接
-> POST /api/v2/knowledge-sources/resolve
-> 解析 URL 和对象标识
-> 调用 FeishuSourceAdapter.readRoot
-> 验证权限、对象类型和内容可读性
-> 返回标题、空间、对象类型、来源链接、子节点预览和可用范围
-> 用户确认导入范围
-> POST /api/v2/knowledge-sources/{sourceId}/tasks
```

预检接口不创建来源、任务、文档版本或索引数据。它返回以下结果：

- `readable`
- `authMode`
- `spaceId`
- `nodeToken`
- `objToken`
- `objType`
- `title`
- `sourceUrl`
- `availableScopes`
- `childrenPreview`
- `permissionHint`
- `expiresAt`

预检失败时直接返回可操作的原因：

- 链接格式无法识别
- 页面不存在
- 当前身份无权读取
- 应用缺少文档或 Wiki scope
- 页面类型暂不支持
- 飞书接口超时或限流

页面需要把失败原因显示在导入表单附近，保留用户输入的链接，不创建一个稍后才失败的空任务。用户切换 `USER` 或 `BOT` 授权模式后可以重新预检。

预检只保证根对象可读。`SUBTREE` 和 `SPACE` 范围的子页面可能存在单独权限，异步任务仍需逐节点处理并报告部分失败。任务详情中要区分“根对象不可读导致任务未创建”和“子节点部分失权导致任务部分成功”。

预检结果带短期签名快照，创建任务时服务端校验快照未过期且链接、授权模式、范围参数一致，避免用户预检一个页面后提交另一个页面。

## 任务链路

```text
用户提交飞书父页面
-> 校验来源授权和根对象
-> 创建 KnowledgeSourceTask
-> worker 领取任务
-> 读取父对象和子对象分页
-> upsert KnowledgeSourceItem
-> 对变化对象读取内容和资源
-> 生成 KnowledgeSourceVersion
-> 解析为 KnowledgeContentBlock
-> 创建 KnowledgeDocVersion
-> 提交 KnowledgeIndexTask
-> 切片、向量化和落库
-> 所有必需对象完成后进入 READY
-> 用户确认发布或按策略自动发布
```

父页面任务允许部分成功。单个子页面失败不会回滚已经成功保存的对象，任务结果返回成功、失败和待重试数量。

## 解析器协议

```java
public interface KnowledgeParser {
    String parserKey();

    boolean supports(SourceObjectTypeBO objectType, String mimeType);

    ParsedContentBO parse(SourceReadObjectBO sourceObject);
}
```

初版解析器：

- `feishu-block-parser`，处理飞书文本、标题、列表、代码和表格 block
- `image-ocr-parser`，保存原图并生成 OCR 文本块
- `diagram-parser`，保存原图，抽取可确认的节点和连线文字
- `office-parser`，处理 DOCX、XLSX 和 PPTX
- `web-page-parser`，处理普通网页正文和网页内图片
- `plain-text-parser`，处理 TXT、Markdown 和接口返回文本

解析器输出原始内容块、标准文本块、资源键和定位信息。解析失败只影响当前对象版本，任务可重试。

## 文档与索引关系

现有 `sq_knowledge_doc` 继续保存稳定文档身份。新增来源对象后：

- `sq_knowledge_doc.source_item_id` 指向来源对象
- `sq_knowledge_doc_version.source_version_id` 指向来源快照
- `sq_knowledge_segment.doc_version_id` 指向文档版本
- `sq_knowledge_segment.block_id` 指向内容块
- `sq_knowledge_segment.locator_json` 保存召回证据定位

手动文本和文件导入也统一创建一个 `FILE_UPLOAD` 来源对象，避免两条完全不同的链路。

## API 初版

```text
POST /api/v2/knowledge-sources
POST /api/v2/knowledge-sources/{sourceId}/tasks
GET  /api/v2/knowledge-source-tasks/{taskId}
GET  /api/v2/knowledge-source-tasks/{taskId}/items
POST /api/v2/knowledge-source-items/{itemId}/retry
GET  /api/v2/knowledge-source-items/{itemId}/versions
POST /api/v2/knowledge-source-items/{itemId}/publish
POST /api/v2/knowledge-spaces/{knowledgeId}/retrieve-test
```

所有 JSON 接口返回 `ApiResult<T>`。任务详情返回阶段、进度、成功数、失败数、可重试数和最近错误。资源列表返回标题、来源链接、父节点路径、内容类型和当前版本状态。

## 页面流程

知识库详情页增加来源导入区：

1. 选择来源类型
2. 粘贴飞书页面或 Wiki 链接
3. 后端同步预检并显示标题、类型、权限和子节点预览
4. 选择导入范围：当前页、全部子页面、限定层级或整个空间
5. 选择是否包含图片、附件、表格和快捷方式
6. 预览待导入对象数量和目录树
7. 创建导入任务
6. 查看任务进度和失败项
7. 查看来源对象的解析版本和证据
8. 完成后进入召回测试和版本发布

用户不需要手动填写版本号、切片、来源指纹、解析状态或索引任务参数。

## 分阶段实施

### 第一步，来源和任务骨架

- 新增来源、来源任务、来源对象和游标表
- 新增任务状态迁移 Mapper 和 worker 领取器
- 抽象 `KnowledgeSourceAdapter`
- 先实现 Feishu 链接解析、父子节点分页和对象账本
- 页面接入任务创建和进度查看

### 第二步，内容块和版本

- 新增来源版本和内容块表
- 接入飞书 block 读取
- 将现有文本、文件和 URL 导入迁移到统一来源对象
- 保存 block 定位和原始资源
- 解析失败支持单对象重试

### 第三步，通用解析和发布

- 接入图片 OCR、表格、流程图和 Office 解析器
- 扩展来源适配器注册机制
- 将内容块切片关联到文档版本
- 召回结果返回来源证据和原始链接
- 引入自动发布策略和同步调度

## 关键约束

- 租户隔离贯穿来源、任务、对象、版本、内容块和索引
- 任务和状态迁移使用版本号与预期状态条件更新
- 不在 HTTP 请求中同步展开整棵父页面树
- 不把飞书 token、Cookie 或密钥写入来源配置
- 来源对象和文档版本使用内容指纹保证幂等
- 删除和权限失效保留历史版本，不直接物理清空
- 原始资源和解析文本分开保存
- 模型抽取结果必须带内容块和原文证据
- 解析器失败不会污染已发布版本
- 运行时只读取已发布知识版本

## 采用 BKN 的边界

本项目复用 BKN 的任务、资源、游标、构建和证据思想，使用当前项目的 Java 服务边界、PostgreSQL 表结构、MyBatis Mapper、AgentScope 运行时和现有知识索引。BKN 的 Go 实现、MariaDB 表结构和外部运行组件不直接引入。
