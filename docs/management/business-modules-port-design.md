# 业务配套模块移植设计（知识库 / 模型监控 / 技能管理）

> 分支：`feat/knowledge-skill-model-monitor`。借鉴 LangChat（`LangChat/langchat`，Apache-2.0）的业务层实现与库表语义，
> 按本项目 `AGENTS.md` 与现行开发规范重建，**不引入其运行时**（LangChain4j / AiServices / ChatMemory / VectorStoreFactory）。

## 一、移植范围与来源对照

| 模块 | LangChat 来源 | 本项目落地 |
| --- | --- | --- |
| 知识库 | `aigc_knowledge` / `aigc_docs` / `aigc_segment`；`KnowledgeIndexRuntimeServiceImpl`、`KnowledgeIndexTaskWatchdog`、`DocumentChunkingService`、`CompositeContentRetriever` | `sq_knowledge` / `sq_knowledge_doc` / `sq_knowledge_segment` / `sq_knowledge_index_task`；`KnowledgeService`、`KnowledgeDocService`、`KnowledgeSegmentService`、`KnowledgeIndexService`、`KnowledgeIndexWatchdog`、`KnowledgeSearchService` |
| 模型监控 | `langchat-monitor` 模块；`ModelCallRecorder`、`ModelCallStatisticsService`、`ModelCallChatListener`；`aigc_model_call_log` | `sq_model_call_log`；`ModelCallLoggingMiddleware`（ON_MODEL_CALL）、`ModelCallRecorder`、`ModelCallLogService`、`ModelCallStatisticsService` |
| 技能管理 | `aigc_skill`；`SkillPackageServiceImpl`、`SkillFrontmatter`、`DocumentSkillToolProvider` | `sq_skill` / `sq_skill_version` / `sq_agent_version_skill`；`SkillService`、`SkillPackageService`、`SkillFrontmatterParser`、`SkillDocumentTool` |

## 二、表结构按本项目规范改造

新增 8 张表，DDL 已同步 `deploy/db/v2-init.sql` 与 `server/v2-server/src/main/resources/db/migration/V1__baseline.sql`：

- **业务 ID 与存储主键分离**：`id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY` + 独立 `xxx_id BIGINT NOT NULL UNIQUE CHECK (> 0)`。
- **全表 `tenant_id`**：默认 100001，配合 `TenantContextUtils` 做跨企业隔离与超管放行。
- **公共审计字段统一**：`creator_id` / `creator_name` / `create_time TIMESTAMPTZ(3)` / `last_updater_id` / `last_updater_name` / `last_update_time`，配置表带 `revision` 与 `deleted_at`。
- **状态用 CHECK 约束**，扩展配置用 `JSONB`（由 `JsonbTypeHandler` 映射），表与每列均写中文注释。
- **并发一致性**：全部走带预期状态/修订号的条件更新与唯一约束，严禁悲观查询锁；`python3 tools/check_sql_concurrency.py` 通过。
- MySQL 方言全部改写为 PostgreSQL：`tinyint` → `BOOLEAN`、`bigint` 时间戳 → `TIMESTAMPTZ(3)`、`varchar(50)` 雪花 ID → `BIGINT`。
- 技能按本项目版本治理语义拆分 `sq_skill` + `sq_skill_version` + `sq_agent_version_skill`，纳入发布依赖定格，而不是 LangChat 的单表 `aigc_skill`。

## 三、代码规范落地

- 分层 `Controller → Service → Mapper`，`po` / `dto` / `vo` / `bo` / `converter` 分包，转换器为静态类；无内部类。
- Spring 组件统一 `@Resource` 字段注入；配置映射类以 `Properties` 结尾放 `config.properties`，线程池放 `config`，定时入口放 `scheduler`。
- 所有业务 JSON 接口返回 `ApiResult<T>`（成功码 0）；写操作遵循「校验 → 前置查询 → 纯内存封装 → 短事务落库」，`ConfigRules.requireChanged` 统一冲突语义。
- 自定义 SQL、条件状态迁移、批量操作写 Mapper XML，按子句纵向对齐；接口方法与 XML id 已逐一核对对齐。
- 4 空格缩进、控制语句带花括号、显式导入、中文类注释与关键步骤注释；日志不含密钥、Prompt 正文与推理内容。

## 四、接入点（不改动运行时内核）

1. **模型监控**：`ChatAgentConfiguration.chatTracingMiddlewares` 首位加入 `ModelCallLoggingMiddleware`，覆盖内置默认 Agent 与 `AgentRuntimeRegistry` 的发布快照 Agent；从 `ModelCallEndEvent` 的 `ChatUsage` 取 Token，旁路异步落库。
2. **知识库检索**：`KnowledgeSearchTool` 注册进 `BuiltinToolRegistry`，经 `ConfiguredToolFactory` 进入 `Toolkit`；检索、索引、技能调用均复用 `ModelCallRecorder` 埋点。
3. **技能文档**：`SkillDocumentTool` 同样注册为内置工具，模型调用后返回 SKILL.md 指令文档，对应 LangChat 的 `DocumentSkillToolProvider` 语义。
4. **原始技能包**复用已有 `FileStorageAdapter`，解包后的工作区文件按 `SkillProperties.workspaceDir` 落盘，未新建 OSS 表。

## 五、新增接口（`/v2-server/api/v2/agents/management/*`）

- 知识库：`GET|POST /knowledges`、`GET|PUT /knowledges/{id}`、`enable` / `disable` / `delete`
- 文档与切片：`GET|POST /knowledge-docs`、`GET|PUT|enable|disable|delete /knowledge-docs/{id}`、`GET /knowledge-segments`、`PUT /knowledge-segments/{id}`
- 索引任务：`POST /knowledge-index/submit`、`GET /knowledge-index/status`
- 技能：`GET /skills`、`POST /skills/install`（zip 上传）、`GET|PUT /skills/{id}`、`versions` / `enable` / `disable` / `delete`、`GET /skills/document`
- 监控：`GET /model-call-monitor/overview?windowDays=`

## 六、验证结果

- `mvn -q -f server/pom.xml -pl v2-server -am compile -DskipTests`：通过，新增类与 Mapper XML 均产出。
- `python3 tools/check_sql_concurrency.py`、`python3 tools/check_runtime_safety.py`：通过。
- 新增 DDL 已在 `squad-postgres`（pgvector/pg18）事务内验证语法与外键引用，并在本地库落库验证；后续按产品调整下线向量库连接管理相关表与权限。

## 七、后续待办

- 前端管理页已按现有目录页范式补齐；`api/openapi.json` 契约已同步，`enum` 三端定义按规范维护。
- 向量检索当前为关键词召回 + 埋点占位；接入 PGVector/向量模型时只需替换 `KnowledgeSearchService` 与 `KnowledgeIndexService` 的 EMBED 阶段，任务账本与切片表不变。
- `sq_agent_version_skill` 已建表，发布依赖检查与发布定格关联（`sq_agent_release_skill`）尚未接入 `AgentConfigService`。
