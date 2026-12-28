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
