# Agent Squad 文档导航

本文档目录按**现行 V2 设计与指南 / 专项调研 / 验收测试 / 历史归档**四类组织，查阅当前架构与实现请优先阅读现行文档。

---

## 一、现行指南（`guides/`）

| 文档 | 说明 |
| --- | --- |
| [本地部署指南](guides/local-deployment.md) | V2 本地开发与验证环境完整部署：Docker 中间件、建库、服务启停与管理员授权 |
| [用户注册与网关认证](guides/user-auth.md) | V2 注册登录、JWT + Redis 认证、一键启停脚本与端口说明 |
| [项目术语说明](guides/terminology-guide.md) | 术语白话化与日志/注释表达约定 |

## 二、管理平台设计（`management/`）

| 文档 | 说明 |
| --- | --- |
| [Agent 配置与发布定格设计](management/agent-config-design.md) | MCP → Tool → Sub → Master 配置版本与 Release 快照模型 |
| [菜单与功能级联授权设计](management/menu-function-authorization-design.md) | 管理后台菜单与功能权限级联授权机制 |
| [RBAC 实体关系](management/rbac-entity-relationship.md) | `squad_user` 用户、角色、权限表关系 |
| [RBAC 一期方案](management/rbac-v1-plan.md) | 管理后台用户/角色/权限一期实现设计 |

## 三、运行时与观测（`runtime/`）

| 文档 | 说明 |
| --- | --- |
| [原生对话交互实现与验收](runtime/chat-interactions-20261116.md) | V2 提交收据 + SSE 快照流与中断/续跑契约 |
| [用户提问交互（ask_user）](runtime/user-interactions.md) | 运行中提问、确认、幂等提交与刷新恢复设计 |
| [AgentScope PG 持久化存储](runtime/agentscope-pg-storage.md) | V2 官方 SDK PostgreSQL 存储验收与只读观察 SQL |
| [V2 Langfuse 分层追踪](runtime/v2-langfuse.md) | Langfuse / OpenTelemetry 中间件链与观测配置 |

## 四、测试与验收（`testing/`）

| 文档 | 说明 |
| --- | --- |
| [2026-11-28 真实场景功能测试报告](testing/2026-11-28-真实场景功能测试报告.md) | V2 端到端真实模型与浏览器验收报告（记录 D01–D04 缺陷与 Q01 基线问题） |
| [2026-11-28 功能缺陷根因排查存档](testing/2026-11-28-功能缺陷根因排查存档.md) | D01–D04 根因定位、复现证据与修复边界 |
| [用户认证链路验证](testing/user-auth-validation.md) | 多 Gateway、JWT 撤销与认证冒烟验证记录 |

## 五、专项调研与品牌资产

- `research/agentscope-storage/`：AgentScope `2.1.0-BETA1` 存储源码审计、兼容性探针与评估结论（V2 存储选型基线）
- `research/agentscope-store-20261116/`：旧 POST SSE 协议持久化实测历史记录（`tools/verification/record_native_store.py` 引用目录）
- `brand/`：品牌 SVG 生成脚本（`generate_brand.py`）与 V1 图标归档（`brand/archive/v1/`）

---

## 六、历史归档（`archive/`）

- **`archive/v1/`**：V1（MySQL 51 表 + 旧 `archive/server`）时期的架构总结、观测设计、事件契约、任务收尾、模型选择与 Redis 唤醒等历史文档及 `research/*.csv` 盘点表，仅供溯源参考。
- **`archive/v2-early/`**：已被现行 V2 实现取代的早期过渡记录（`chat-workspace-review.md`、`squad-v2-chat.md`）。
