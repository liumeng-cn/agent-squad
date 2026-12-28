# 知识能力与智能体装配一期设计

## 目标

一期形成企业配置智能体的最小闭环。企业可以创建智能体，绑定模型和知识能力，录入文档，完成索引，测试召回并发布版本。运行时只读取已发布版本，编辑过程不影响线上执行。

## 业务边界

- 企业是所有配置和知识资产的租户边界。
- 智能体通过能力绑定使用模型、知识、工具、MCP 和技能。
- 知识空间可以被多个智能体复用。
- 文档身份与文档版本分离。
- 发布版本保存完整配置快照。
- app-admin 负责配置、测试和发布。
- app-worker 负责解析、分段、向量化和索引。
- app-runtime 只负责加载发布快照和在线召回。

## 核心实体

### 智能体

`AgentPO` 保存企业智能体的稳定身份和基础信息。核心字段包括 `tenantId`、`agentId`、`agentCode`、`agentName`、`description`、`status` 和 `revision`。

### 能力定义

`CapabilityDefinitionPO` 描述平台能力类型。一期支持 `MODEL`、`KNOWLEDGE`、`TOOL`、`MCP` 和 `SKILL`。

### 能力实例

`CapabilityInstancePO` 保存企业对某项能力的实际配置。实例内容由能力类型决定，动态配置保存在边界 JSON 中。

### 智能体能力绑定

`AgentCapabilityBindingPO` 记录智能体使用的能力实例、优先级、启用状态和运行参数。唯一约束为租户、智能体、能力实例组合。

### 知识空间

`KnowledgeSpacePO` 由当前知识库实体演进而来，保存租户内唯一的 `knowledgeCode`、召回策略引用和当前发布版本引用。`knowledgeCode` 使用 `(tenant_id, knowledge_code)` 唯一约束。

### 文档和文档版本

`KnowledgeDocumentPO` 保存文档稳定身份、来源类型和所属知识空间。`KnowledgeDocumentVersionPO` 保存正文、来源指纹、解析结果、分段配置、索引状态和版本号。

### 文档切片

`KnowledgeSegmentPO` 归属于文档版本，保存顺序、正文摘要、向量、向量模型和来源定位信息。来源定位至少包括标题路径、页码或段落序号中的可用字段。

### 索引任务

`KnowledgeIndexTaskPO` 记录解析、分段、向量化和落库阶段。任务领取与状态迁移使用预期状态条件更新。

### 智能体发布版本

`AgentReleasePO` 保存一次完整发布快照，包括智能体配置、能力绑定、权限范围和知识版本引用。运行时通过 `releaseId` 读取快照。

## 状态流转

### 智能体发布

```text
DRAFT -> TESTING -> READY -> PUBLISHED -> RETIRED
```

### 文档版本

```text
DRAFT -> PARSING -> INDEXING -> READY -> PUBLISHED
                         \-> FAILED
```

### 索引任务

```text
PENDING -> RUNNING -> SUCCEEDED
                  \-> FAILED
                  \-> CANCELLED
```

发布失败或新版本未完成时，继续使用上一份已发布快照。

## 一期接口

### 智能体装配

- `GET /api/v2/agents/{agentId}/workspace`
- `POST /api/v2/agents/{agentId}/capabilities`
- `POST /api/v2/agents/{agentId}/test`
- `POST /api/v2/agents/{agentId}/releases`
- `GET /api/v2/agents/{agentId}/releases`
- `POST /api/v2/agents/{agentId}/releases/{releaseId}/publish`

### 知识能力

- `GET /api/v2/knowledge-spaces`
- `POST /api/v2/knowledge-spaces`
- `GET /api/v2/knowledge-spaces/{knowledgeId}/sources`
- `POST /api/v2/knowledge-spaces/{knowledgeId}/documents`
- `POST /api/v2/knowledge-documents/{documentId}/versions`
- `POST /api/v2/knowledge-document-versions/{versionId}/index`
- `GET /api/v2/knowledge-document-versions/{versionId}/status`
- `POST /api/v2/knowledge-spaces/{knowledgeId}/retrieve-test`

所有业务 JSON 接口返回 `ApiResult<T>`。SSE 和文件下载保持原始响应结构。

## 运行时链路

```text
请求身份
-> 租户和智能体解析
-> 加载已发布 AgentRelease
-> 获取知识能力绑定
-> 应用权限和召回策略
-> 混合召回
-> 来源证据封装
-> 模型生成
```

召回结果必须带有知识空间、文档版本、文档名称和来源定位，供回答引用和调试使用。

## 页面骨架

### 智能体工作台

页面分为概览、能力、权限、测试和版本五个区域。概览展示模型、知识、工具、MCP、技能的配置状态和当前发布版本。

### 能力配置

使用能力卡片展示当前配置。卡片只显示摘要、状态和一个主操作。添加能力使用抽屉，先选能力类型，再完成配置和测试。

### 知识能力

使用来源、解析、召回、发布四步导航。普通用户先看到来源和处理状态，高级分段参数放在折叠设置中。

### 召回测试

输入问题后展示关键词命中、向量命中、融合结果、最终片段和来源定位。测试结果可以标记为有效或无效，用于后续评测数据积累。

### 发布中心

发布前展示配置差异、权限差异、知识版本变化和未完成项。发布成功后显示生效版本和发布时间。

## 一期验收

- 企业可以创建一个智能体并完成模型、知识能力绑定。
- 文本和文件文档可以产生可查询的已发布版本。
- 索引任务失败后可以看到阶段和原因，并支持重试。
- 召回测试可以展示来源证据。
- 发布后的运行请求只读取已发布快照。
- 新草稿和新索引不会影响当前线上版本。

# 二期 企业连接器与检索质量

## 二期目标

二期让知识空间可以接入企业已有业务系统，并形成可持续同步、可诊断、可评估的检索链路。

## 二期实体

### 知识来源

`KnowledgeSourcePO` 描述文档的外部来源。核心字段包括 `sourceId`、`knowledgeId`、`sourceType`、`sourceName`、`connectorKey`、`syncMode`、`status` 和 `configJson`。连接配置只保存凭据引用，不保存明文密钥。

### 来源连接

`KnowledgeSourceConnectionPO` 保存来源授权和连接健康状态。核心字段包括 `connectionId`、`tenantId`、`sourceId`、`credentialRef`、`lastCheckedAt`、`healthStatus` 和 `errorMessage`。

### 同步游标

`KnowledgeSyncCursorPO` 保存每个来源的同步位置、来源版本、内容指纹和最近同步结果。同步任务依靠游标和幂等键处理重复事件。

### 检索策略

`RetrievalPolicyPO` 保存召回条数、分数阈值、关键词召回开关、向量召回开关、重排模型、上下文窗口、相邻切片数量和去重规则。

### 召回评测

`RetrievalEvaluationSetPO`、`RetrievalEvaluationCasePO` 和 `RetrievalEvaluationRunPO` 保存评测集、测试问题、期望来源、实际命中和评分结果。

## 二期来源插件接口

来源插件统一实现以下能力：

- `connect` 验证连接配置
- `listChanges` 获取新增、修改和删除的来源对象
- `readObject` 读取对象内容和元数据
- `checkpoint` 保存同步游标
- `healthCheck` 返回来源健康状态

平台内置文件、URL、HTTP API、企业网盘和数据库来源。企业专用系统通过 `connectorKey` 注册插件，不修改知识索引主流程。

## 二期同步链路

```text
定时任务或事件触发
-> 读取来源连接
-> 根据同步游标拉取变更
-> 计算内容指纹
-> 创建或复用文档版本
-> 提交解析和索引任务
-> 更新同步游标
-> 记录同步结果
```

内容没有变化时只更新同步游标，不重复生成文档版本和向量。

## 二期召回链路

```text
加载租户和智能体权限
-> 解析知识空间和检索策略
-> 关键词召回
-> 向量召回
-> RRF 融合
-> 重排
-> 相邻切片扩展
-> 结果去重
-> 生成来源证据
```

每个召回结果必须返回知识空间、文档、文档版本、标题路径、页码或段落位置、召回分数和证据摘要。

## 二期接口

- `POST /api/v2/knowledge-spaces/{knowledgeId}/sources`
- `GET /api/v2/knowledge-sources/{sourceId}`
- `POST /api/v2/knowledge-sources/{sourceId}/connect`
- `POST /api/v2/knowledge-sources/{sourceId}/sync`
- `GET /api/v2/knowledge-sources/{sourceId}/sync-runs`
- `GET /api/v2/knowledge-spaces/{knowledgeId}/retrieval-policy`
- `POST /api/v2/knowledge-spaces/{knowledgeId}/retrieval-policy`
- `POST /api/v2/retrieval-evaluations`
- `GET /api/v2/retrieval-evaluations/{evaluationId}`

## 二期页面

### 来源接入

采用五步向导。选择来源、填写连接、测试授权、选择同步范围、预览并开始同步。

### 同步监控

展示最近同步时间、新增数量、修改数量、删除数量、失败数量、当前阶段和重试入口。

### 召回调试

展示关键词结果、向量结果、融合分数、重排结果、过滤原因、最终上下文和来源证据。

### 质量评测

支持创建测试集、批量运行、查看命中率、查看失败案例和导出结果。

## 二期验收

- 企业可以接入至少一种外部来源并完成增量同步。
- 重复同步不会产生重复文档版本和重复切片。
- 来源失效时保留上一份已发布知识版本。
- 召回结果可以追溯到文档版本和来源位置。
- 检索策略可以按知识空间配置并通过测试问题验证。
- 同步失败、解析失败和向量化失败都可以独立重试。

# 三期 本体工程与业务智能体

## 三期目标

三期让智能体理解企业业务对象、属性和关系，在文档证据之外使用结构化业务事实完成回答、判断和流程协作。

## 三期实体

### 本体模型

`OntologySchemaPO` 保存企业本体的稳定身份、版本和发布状态。一个企业可以维护多套业务本体，智能体绑定其中一套已发布版本。

### 实体类型

`OntologyEntityTypePO` 描述客户、产品、车辆、合同、工单和服务政策等业务对象类型。字段包括名称、编码、描述、主键规则和状态。

### 实体属性

`OntologyAttributePO` 描述实体属性的名称、数据类型、必填规则、枚举来源、敏感等级和展示方式。

### 关系类型

`OntologyRelationTypePO` 描述实体之间的关系、方向、基数和约束。例如客户拥有车辆、合同约束产品、工单属于客户。

### 实体实例

`OntologyEntityPO` 保存企业业务对象的标准化实例，记录来源系统、来源主键、属性 JSON、有效时间和当前状态。

### 实体关系

`OntologyRelationPO` 保存实体之间的关系、来源系统、有效时间和证据引用。

### 证据引用

`OntologyEvidencePO` 将实体或关系关联到知识文档版本、文档切片、业务来源对象和抽取任务，保证结构化事实可以追溯。

### 抽取任务

`OntologyExtractionTaskPO` 记录实体识别、属性抽取、关系抽取、实体归一化和人工确认任务。

## 三期本体流程

```text
配置实体类型和关系
-> 接入业务数据或知识文档
-> 抽取实体和属性
-> 归一化和实体合并
-> 抽取关系并绑定证据
-> 人工审核高风险结果
-> 发布本体版本
-> 绑定智能体
```

抽取结果进入草稿状态，发布前必须通过字段校验、关系约束和证据完整性检查。

## 三期运行时链路

```text
识别用户问题中的业务对象
-> 查询已发布本体
-> 查询结构化实体和关系
-> 查询文档证据
-> 合并业务事实与文档上下文
-> 应用企业规则
-> 生成带来源的回答或动作建议
```

涉及写操作时，必须进入工具权限和用户确认流程，不能由本体查询直接产生外部副作用。

## 三期接口

- `GET /api/v2/ontology-schemas`
- `POST /api/v2/ontology-schemas`
- `POST /api/v2/ontology-schemas/{schemaId}/entity-types`
- `POST /api/v2/ontology-schemas/{schemaId}/relation-types`
- `POST /api/v2/ontology-schemas/{schemaId}/publish`
- `POST /api/v2/ontology-extraction-tasks`
- `GET /api/v2/ontology-entities`
- `GET /api/v2/ontology-entities/{entityId}`
- `GET /api/v2/ontology-entities/{entityId}/relations`
- `POST /api/v2/ontology/query-test`

## 三期页面

### 本体工作台

左侧展示实体类型和关系目录，中间展示结构关系，右侧编辑属性、枚举和校验规则。普通配置和高级结构分层展示。

### 实体详情

展示实体属性、关联实体、来源系统、证据文档、变更记录和当前生效版本。

### 抽取审核

展示待确认实体、关系、来源片段和冲突项。审核操作支持通过、修改、忽略和回退。

### 业务智能体测试

支持查询客户车辆、合同政策、工单归属和产品关系，并同时展示结构化事实、文档证据和规则命中情况。

## 三期验收

- 企业可以定义实体类型、属性和关系。
- 文档和业务数据可以生成带证据的实体与关系。
- 本体版本可以独立发布、回退和绑定智能体。
- 智能体可以联合查询结构化事实和文档内容。
- 高风险抽取结果支持人工审核。
- 运行时仍然保持无状态，业务权威数据来自持久化存储和已发布版本。

# 三期共用工程约束

## 配置和发布

配置修改统一经过草稿、校验、测试、版本和发布流程。发布版本保存完整快照，运行时只读取当前生效快照。

## 多租户

所有配置、知识、来源、索引、实体和评测数据必须带 `tenant_id`。企业编码、知识编码、来源编码和智能体编码在企业范围内唯一。

## 服务归属

- `app-admin` 写配置、权限、本体定义和发布记录。
- `app-worker` 执行同步、解析、索引和抽取任务。
- `app-runtime` 读取已发布快照并完成在线召回和智能体执行。
- `domain-shared` 提供跨服务契约和共享业务模型。

## 异步任务

任务采用任务账本、条件状态更新、实例标识、重试次数和失败原因。任务执行过程不持有长事务，完成状态以持久化记录为准。

## 页面体验

所有页面使用统一管理外壳、卡片、抽屉、分步向导、状态标签和操作反馈。一个页面只保留一个主要任务，复杂设置放入折叠区域，异步任务始终显示阶段、进度和失败原因。

## 交付顺序

一期先交付智能体装配和知识版本闭环。二期在一期发布模型稳定后接入来源插件和召回评测。三期在企业来源和检索证据稳定后建设本体和业务事实层。
