# 全局文字大小调节设置栏 · 现状核查与实施方案

> 核查基线：分支 `feat/20261212_distributed_recovery`，HEAD `5f485894`；前端 `web/workbench`（Vue 3.5 + TypeScript + Pinia 3 + Element Plus 2.14.8 + Vite 7），后端 Spring Boot + PG + Redis。
> 本轮只做现状核查与方案输出，**未修改任何代码、未执行数据库变更**。

---

## 一、当前页面是否支持

**结论：不支持全局文字大小调节，但改造路径清晰，且没有后端阻塞。**

### 1.1 硬障碍

| 项 | 现状与位置 | 影响 |
| --- | --- | --- |
| 字号全部硬编码 px | 约 300 处 `font-size`，分布在 23 个文件：`management.css` 146 处、`WorkspaceSidebar.vue`/`WorkspaceMessage.vue` 各 18 处、`AuthView.vue` 11 处，其余在 workspace 组件、markdown.css、旧 chat 组件。取值集中在 13px(53)、12px(46)、12.5px(32)、11px(30)、13.5px(23)、11.5px(15) | 没有统一开关，逐处改才生效 |
| 无字号令牌 / 无 rem | `design-system.css` 只有 `--ds-font`（字体族）与 `--ds-mono`，无字号变量；`base.css` 为 `body { font-size: 16px }`；`index.html` 无 `html { font-size }`；全仓唯一相对字号是 `markdown.css` 的 `.answer-markdown code { font-size: .86em }`，**没有任何 rem 字号** | 改根字号无效；`px → rem` 需全量迁移 |
| 无偏好持久化与设置栏 | 后端 `api/openapi.json` 无 preference/settings/config 接口，`server/user` 无偏好表字段；前端 localStorage 仅三处用途：`squad.sidebar.collapsed`（`ChatWorkspaceView.vue`/`ChatView.vue`）、记住手机号（`AuthView.vue`）、sessionStorage 草稿/答案（`useChat.ts`）；无 settings store、无设置页、无设置入口 | 本期纯前端本地设置即可，无需 DB 迁移；但需新建持久化与入口 |
| Element Plus 独立字号体系 | `.management-platform` 用 `font: 14px/1.55 ...` **简写**，并在 1547 行设 `--el-font-size-base: 14px`；另有 `--el-component-size: 40px`、两处 `--el-text-color-*` 覆盖（2549~2555、3711~3713） | 只改 CSS 里的 `font-size` 不会改变 ElButton/ElInput/ElTable 内部文字；`font:` 简写会绕过批量替换规则 |
| 布局尺寸固定 px | workspace 组件有 128 处 `width/height/padding/gap/margin/max-width/min-height` 固定 px；`.management-platform` 为 `grid-template-columns: 248px minmax(0, 1fr)`；响应式断点全为 px（767/600/1023/980/900…）；`WorkspaceComposer` textarea 为 `min-height: 46px`、`max-height: 140px` + JS `resize()` | 字号放大后容器不长大，存在挤压、单行省略被撑破、输入框滚动的风险 |
| 滚动跟随 | `WorkspaceThread.vue` 的 `ResizeObserver(follow)` 在内容高度变化时把视口滚到底 | 字号切换改变内容高度，可能引起滚动位置跳动 |

### 1.2 有利条件（可直接复用）

- `design-system.css` 是唯一令牌源，`base.css` 已有 `--accent`/`--text-secondary` 等别名映射范式，新增 `--ds-font-scale` 只需一处定义。
- 刚落地的 `ChatWorkspaceView.vue` `.app` 作用域变量覆盖（可读性令牌）已验证 CSS 变量覆盖链路在 Vue scoped + 子组件继承下生效。
- Pinia 已有（`main.ts` 注册）；`localStorage` 与 `BroadcastChannel`（`useChat.ts:59-69` 的 `squad.chat.{convId}` + `tabId` 去重）范式可直接照搬。
- `AppIcon.vue` 已有 **`sliders`** 图标且全仓未被使用，设置入口无需新增图标资源。
- `tools/check_sql_concurrency.py` / `check_runtime_safety.py` 的静态检查范式可复用为新增的字号漏网检查。
- 不涉及 `/api/v2/*` 契约与 Java/TS/OpenAPI 三端枚举，**不触碰 AGENTS.md 的契约同步与 SQL 基线纪律**（无表结构变更）。

---

## 二、实现路径权衡

| 路径 | 做法 | 优点 | 代价 / 风险 | 结论 |
| --- | --- | --- | --- | --- |
| **A. CSS 变量乘数** | `:root { --ds-font-scale: 1 }`，所有 `font-size: Npx` 改 `calc(Npx * var(--ds-font-scale))`，切换时只改根变量 | 只缩放文字；不产生合成层、**不会复现刚修的"模糊"**；不动布局断点、媒体查询、fixed 定位；可精准控制；无浏览器兼容坑 | 需批量改写约 300 处（脚本一次完成 + 静态检查防漏） | **推荐** |
| B. html 根字号 + px→rem | `html { font-size: N% }`，全量 px 字号换算成 rem | 语义标准，级联自然 | 等价于 A 但换算量相同；rem 会让任何用 rem 的尺寸一起变（当前无，但未来易踩）；仍需处理 `font:` 简写与 `--el-font-size-base` | 不推荐 |
| C. CSS `zoom` | `#app { zoom: var(--ds-ui-zoom) }` | 一行生效，布局与文字等比放大 | 缩放布局尺寸、媒体查询断点、`position: fixed` 抽屉/遮罩、`ResizeObserver`/`scrollTop` 计算全部受影响；Safari 历史 bug 多；与 `WorkspaceThread` 滚动跟随冲突 | 不推荐 |
| D. `transform: scale()` | 外层 transform | 看似最简单 | **文字必然发虚**（正是本轮刚修的"模糊"问题），fixed 定位与事件坐标偏移，合成层灰度抗锯齿 | **明确排除** |

**Element Plus 补充要求（无论 A/B 均需）**：在 `.management-platform` 上把 `--el-font-size-base` 改为 `calc(14px * var(--ds-font-scale))`；若后续使用 `--el-font-size-small`/`large` 或 `el-table` 内部字号变量，一并纳入静态检查白名单。`--el-component-size: 40px` 建议**不联动**（控件高度保持，避免表格行高与侧栏栅格整体跳动），以档位上限约束文字不挤为宜。

---

## 三、详细设计

### 3.1 令牌与档位

- `design-system.css` 的 `:root` 新增 `--ds-font-scale: 1;`（默认档，带中文注释说明"仅缩放文字，不影响布局尺寸"）。
- `base.css` 的 `body { font-size: 16px }` → `font-size: calc(16px * var(--ds-font-scale))`（影响未自定字号的继承处）；`markdown.css` 的 `.86em` 天然跟随，无需改。
- 档位为**离散值**，推荐 5 档：`0.9 / 1.0 / 1.1 / 1.2 / 1.3`，默认 `1.0`；界面文案「较小 / 标准 / 较大 / 大 / 特大」。上限 1.3 是为配合 128 处固定 px 容器，实测后可再收紧或放宽。
- 档位与 TypeScript 字面量联合类型对齐：新增 `export type FontScale = '0.9' | '1.0' | '1.1' | '1.2' | '1.3'`（或数值联合 `0.9 | 1 | 1.1 | 1.2 | 1.3`），store 只接受合法值，非法值回退 `1.0`。
- 与上一轮可读性覆盖互不冲突：`--ds-text-muted` 等仍由 `.app` 作用域覆盖，字号乘数是独立变量。

### 3.2 批量改写与静态检查

- 规则 1：`font-size: <N>px` → `font-size: calc(<N>px * var(--ds-font-scale))`（含 `font-size: 13px` 与 `font-size:13px` 两种排版）。
- 规则 2：`font: 14px/1.55 ...` 简写 → `font: calc(14px * var(--ds-font-scale))/1.55 ...`（`management.css:2563`）。
- 规则 3：`--el-font-size-base: 14px` → `--el-font-size-base: calc(14px * var(--ds-font-scale))`（`management.css:1547`）。
- 不改：`font-size: .86em`、`--el-component-size`、所有非字号 px 尺寸、媒体查询断点、`AppIcon` 的 `size` prop。
- 新增 `tools/check_font_scale.py`：扫描 `web/workbench/src/**/*.{css,vue}`，禁止出现不含 `var(--ds-font-scale)` 的裸 px `font-size`（白名单：`.86em`、`--ds-font-scale` 定义行、检查脚本自身），输出违例文件与行号，纳入每阶段验证。该脚本同时防止以后新增样式漏掉乘数。

### 3.3 状态、持久化与启动时序

- 新增 `src/features/settings/stores/uiSettings.ts`（Pinia `defineStore`）：`fontScale`（`FontScale`）、`setScale(value)`、`reset()`；写入 `localStorage['squad.ui.fontScale']`，读取时校验合法值。
- **防闪烁（FOUC）**：`main.ts` 在 `app.mount('#app')` **之前**读取 localStorage 并 `document.documentElement.style.setProperty('--ds-font-scale', String(value))`；store 的 `setScale` 同步更新同一属性。这样首帧即正确，不依赖 Vue 挂载后的 watch。
- **多标签同步**：`new BroadcastChannel('squad.ui.settings')`，消息 `{ type: 'font-scale', value, tabId }`（`tabId = crypto.randomUUID()`，照搬 `useChat.ts` 去重）；收到消息后更新 store 与根变量但不回播，避免循环。降级用 `storage` 事件监听（BroadcastChannel 不可用时）。
- **异常语义**：localStorage 被禁/配额异常时静默降级为内存态（不抛错、不阻塞会话）；字号切换不触发 `useChat` 重连、不影响 SSE 订阅、不写后端；`BroadcastChannel` 创建失败不影响本标签使用。
- **滚动稳定**：`WorkspaceThread` 的 `ResizeObserver(follow)` 在字号切换瞬间会收到高度变化；处理方式为字号变更时临时把 `following` 挂起一帧（`nextTick` 后恢复），或保持当前 `scrollTop` 锚点，避免"调字号后突然跳到底部"。

### 3.4 设置栏 UI 与入口

- 新增 `src/features/settings/components/FontScaleSettings.vue`：受控浮层（Popover），由入口按钮 `aria-expanded` / `aria-controls` 关联；内容含档位分段控件（5 档，键盘可达、`aria-pressed`）、一行实时预览文字、「恢复默认」按钮、简短说明「仅调整文字大小，不影响布局」。
- 交互：点击外部关闭、`Escape` 关闭并回焦入口按钮（复用 `ChatWorkspaceView.closeDrawer()` 的 `nextTick + focus` 范式）、切换即时生效无刷新、不使用 `ResponseBodyAdvice` 之类的隐式机制。
- **对话页入口**：顶栏（`WorkspaceHeader.vue`）已移除；在 `ChatWorkspaceView.vue` 左上角 `.floating-nav` 悬浮导航工具条增加 `sliders` 图标按钮，点击切换浮层；浮层状态由组件自管（减少父组件耦合）。注意 `.floating-nav` 仅在侧栏折叠或窄屏时显示，侧栏展开时入口需跟随侧栏（`WorkspaceSidebar.vue`）或常驻，见 D6。
- **管理台入口（范围含管理台时）**：复用同一浮层组件，在 `UserProfile.vue` 用户菜单加「显示设置」项，或在管理台顶栏加入口；避免两套 UI。
- 入口与浮层文案、颜色、字号均消费 `--ds-*` 与 `--ds-font-scale`，不引入新的硬编码色值。

### 3.5 布局联动与溢出核查清单

字号上限档位必须逐项实测，重点是固定 px 容器：

1. `WorkspaceComposer.vue` textarea：`min-height: 46px` / `max-height: 140px` + JS `resize()`；字号变大时 `scrollHeight` 上升，到 140px 后内部滚动，需确认不遮挡发送按钮与字数提示。
2. `WorkspaceSidebar.vue`：会话标题 `.conv-title` 单行省略、18 处字号；侧栏宽度固定，检查 `conv-meta` 不换行撑高。
3. `WorkspaceMessage.vue`：卡片标题行（`card-title`/`card-hint`/chev）与 `.think-text`、`.steps` 的时间列；`margin-left: auto` 的 `step-time` 在放大后是否挤压标题。
4. `ChatWorkspaceView.vue` 的 `.floating-nav`：悬浮导航为绝对定位，放大档位后需确认不遮挡对话区左上角内容。
5. `WorkspaceThread.vue` 的 `ask-card` 选项按钮、`WorkspacePanel.vue` 的 status-area 提示行。
6. 管理台：`.management-platform` 248px 固定侧栏栅格、`--el-component-size: 40px` 控件高度、表格行高与 `--el-font-size-base`、长表单标签。
7. 必要时只对**与文字强相关的间距**（如 `padding` 内文字四周、`line-height` 关联的固定 `min-height`）用 `calc(px * var(--ds-font-scale))` 局部联动，或给最大档位加 `overflow-wrap: anywhere` / 允许换行策略；**不改响应式断点**。

---

## 四、改动文件清单

| 类别 | 文件 |
| --- | --- |
| 核心令牌 | `src/shared/styles/design-system.css`（新增 `--ds-font-scale`）、`src/shared/styles/base.css`（body 字号乘数）、`src/features/management/management.css`（`font:` 简写 + `--el-font-size-base` + 146 处字号） |
| 批量改写（约 300 处，脚本执行） | workspace 7 个 `.vue`、旧 chat 组件若干、`AuthView.vue`、`UserProfile.vue`、`markdown.css`、`AgentListView.vue`、`SectionedEditorLayout.vue` 等所有含 `font-size` 的 css/vue |
| 状态与启动 | 新增 `src/features/settings/stores/uiSettings.ts`；`src/main.ts`（挂载前设根变量） |
| 设置栏 UI | 新增 `src/features/settings/components/FontScaleSettings.vue`；`ChatWorkspaceView.vue` / `WorkspaceSidebar.vue`（入口）；范围含管理台时 `UserProfile.vue`（菜单项） |
| 验证脚本 | 新增 `tools/check_font_scale.py` |
| 测试 | 新增 `uiSettings.test.ts`（档位合法值、持久化降级、多标签消息去重）、`FontScaleSettings.test.ts`（浮层交互、键盘、恢复默认）；既有 `WorkspaceMessage.test.ts` 等回归 |

**不改**：后端任何 Java/SQL/契约文件、`api/openapi.json`、Redis/租约相关代码、`V1__baseline.sql`/`V2__turn_lease_interrupt.sql`/`deploy/db/v2-init.sql`。

---

## 五、分阶段实施与验收（严格串行、各自可独立验收）

### S1 令牌与全量字号改写（无 UI）
- 改动：`design-system.css`、`base.css`、`management.css`、全部含 `font-size` 的 css/vue、新增 `tools/check_font_scale.py`。
- 要点：脚本批量改写后人工抽查 `font:` 简写与 `--el-font-size-base`；`.86em` 与所有非字号 px 保持不变；`--ds-font-scale` 默认 1 保证视觉零变化。
- 测试/检查：`check_font_scale.py` 无违例；`check_sql_concurrency.py`、`check_runtime_safety.py` 不回归；`npm run build`（含 `vue-tsc`）；Vitest 全量。
- 验收：在 DevTools 手动把根 `--ds-font-scale` 改为 `1.2`，对话页与管理台文字同步变大且无模糊；改回 `1` 视觉与当前完全一致；无布局溢出、无新增测试失败。

### S2 设置栏 + 持久化 + 多标签同步（对话工作台闭环）
- 改动：`uiSettings.ts`、`main.ts`、`FontScaleSettings.vue`、`ChatWorkspaceView.vue` / `WorkspaceSidebar.vue`、两个新测试文件。
- 要点：挂载前设变量防闪烁；BroadcastChannel 去回播；挂起 `following` 一帧避免滚动跳动；浮层键盘与外部关闭。
- 测试：store 单测（合法/非法/降级/重置）、浮层组件测试（切换、Esc、恢复默认、aria）；Vitest 全量 + `vue-tsc`/build。
- 验收：切换 5 档即时生效且正文不模糊；刷新后保持档位；两个标签页打开同一会话，一端调整另一端同步；调整字号不触发 SSE 重连、不丢草稿、不跳到底部。

### S3 管理台/Element Plus 覆盖与溢出回归（可选，取决于范围决策）
- 改动：`management.css` 的 `--el-font-size-base` 联动、`UserProfile.vue` 设置入口、3.5 清单里需要局部联动的间距。
- 测试：管理台关键页面（AgentEditView、ToolListView 等）在 0.9 与 1.3 档的组件测试与视觉核查；Element Plus 输入/按钮/表格字号抽样断言。
- 验收：管理台与对话页档位一致；表格不截断、控件不挤、248px 侧栏不破；`--el-component-size: 40px` 与媒体查询断点保持。

---

## 六、待拍板决策项

| 编号 | 决策 | 推荐 |
| --- | --- | --- |
| D1 | 实现路径 | **A：CSS 变量乘数 `--ds-font-scale`**（明确排除 `transform: scale` 与 `zoom`） |
| D2 | 生效范围 | 若"整体"=全站，则 **S1 全量改写 + S3 管理台入口一次做完**；若只想先看效果，则 S1/S2 仅对话工作台，管理台下期。**默认按全站理解** |
| D3 | 调节形式 | **5 档离散值 0.9~1.3**（比连续滑块更易验收、文案清晰、上限可控）；如要滑块再改 |
| D4 | 图标/布局是否联动 | **只缩放文字**；`AppIcon` 的 `size`、`--el-component-size`、媒体查询断点、128 处布局 px 均不联动；仅对实测挤出的局部间距做 `calc` 联动 |
| D5 | 持久化范围 | **localStorage 本地 + BroadcastChannel 多标签同步**，暂不接后端（后端无偏好接口/表字段）；若需跨设备同步，另立需求加用户偏好表与 `/api/v2/*` 接口（届时需三端契约同步） |
| D6 | 设置入口形态 | 顶栏已移除，推荐 **左上角 `.floating-nav` 加 `sliders` 图标 → 轻量浮层**（非独立设置页、非侧栏），并在侧栏底部/`UserProfile.vue` 复用同一入口保证侧栏展开时可达；管理台复用用户菜单项；如要"设置栏"是常驻侧边面板，需再定宽度与折叠行为 |
| 附加 | 上限档位取值 | 建议先按 `1.3` 实施，S1/S3 实测后若挤压明显收紧到 `1.2` |
| 附加 | 与可读性覆盖关系 | `--ds-text-muted` 等 `.app` 覆盖保持；字号乘数是独立变量，互不干扰 |

确认 D1~D6 后即可开工；若按推荐项执行，无需再等前端/后端其他依赖。
