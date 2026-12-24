# OPC Agent Skill 第一版

## 概念边界

- 旧 `t_skill`：保持原表、原语义不变，只作为图片/视频/音频的“创作预设”。
- 新 Agent Skill：独立的 `t_ai_skill_*` 体系，表示一套任务方法、工具白名单、可调用创作预设、可执行动作和版本。
- 新 Skill 不再使用节点 DAG；工具由模型在允许的白名单内自主调用。

## 数据表

- `t_ai_skill_definition`：Skill 基本信息、发布状态和当前版本。
- `t_ai_skill_version`：不可变版本快照，包含 `instructions_md` 和 `manifest_json`。
- `t_ai_skill_run`：一次运行、结构化方案、确认结果及生成任务 ID。

## 用户端接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/ai/skills` | 已发布 Agent Skill 列表 |
| POST | `/api/ai/skills/{code}/run` | 运行 Skill，返回结构化方案并停在待确认 |
| POST | `/api/ai/skills/runs/{runNo}/confirm` | 用户确认后调用现有 Harness 创建任务；重复确认幂等 |

## 管理端接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/ai-skills` | Skill 列表及当前版本 |
| POST | `/api/admin/ai-skills` | 创建草稿与版本 1 |
| PUT | `/api/admin/ai-skills/{id}` | 保存新版本，状态回到 DRAFT |
| POST | `/api/admin/ai-skills/{id}/publish` | 发布当前版本 |
| POST | `/api/admin/ai-skills/{id}/offline` | 下线 |

`admin-web` 已增加两个独立菜单：`创作风格`（旧 `t_skill`）和 `AI 技能`（本文件的新体系）。原节点编排页从导航隐藏但代码保留。

用户端主入口已合并进 `AI 创作助手`：顶部“技能”配置可在通用助手与已发布 Agent Skill 之间切换，方案卡片和“确认并生成”直接显示在同一聊天会话中。原 `/ai/skills` 页面保留为内部运行/联调页，不再出现在创作首页。

执行错误拆分为模型配置、工具调用、结构化输出等真实原因；只有确认后才调用 Harness。

真实模型返回非法或截断 JSON 时，Runtime 会先追加一次“仅输出合法 JSON”的修复请求；若仍失败则生成明确标记的本地规则降级方案并保存真实失败原因，不再把 `Unexpected end-of-input` 解析异常直接抛给用户。

整理阶段采用两阶段链路：第一阶段真实模型只负责按白名单调用工具；第二阶段不再暴露工具，只把真实工具结果交给模型整理为固定 JSON，并使用完整示例约束字段。规则降级会按当前订单标题、品牌、描述、要求与风格关键词匹配，而不是默认取第一条二次元线路。

Skill 结构化输出较长，全局 Chat `max-output-tokens` 默认提高到 4096，避免 `recommendations` 在 JSON 中途被截断；第一阶段系统指令同时限制根对象只允许 `summary / recommendations / risks / nextAction`，防止输出无关的大型 `orderFacts` 浪费 Token。

## 版本与执行约束

- 编辑已发布 Skill 会创建新草稿版本，线上 `published_version` 保持不变；发布后才切换线上版本。
- Manifest 的 `allowedTools` 同时过滤业务工具和 MCP 工具。
- `allowedStyles` 会在确认生成时二次校验，不能传入白名单外的 Style。
- `allowedModels` 非空时限制 providerConfigId；为空表示允许已上架 IMAGE 模型。
- `maxRounds` 传给 LangChain4j 限制工具调用轮次。
- 确认创建任务使用数据库行锁，并保持重复确认幂等。
- 运行响应返回 `toolTrace`，Flutter 展示工具调用轨迹、风格名、模型名和参数摘要。

## 首个 Skill：商单视觉导演

`order-visual-director` 的流程：

```text
读取当前订单
→ 查询订单详情
→ 查询旧 t_skill 创作预设
→ 查询已上架 IMAGE 模型
→ 输出结构化图片创作方案
→ 用户点击确认
→ Harness 创建图片任务
```

Manifest 允许工具：

```text
get_current_work
get_order_detail
list_available_styles
list_available_models
```

Manifest 允许动作只有 `CREATE_IMAGE_TASK`，并且必须由用户确认后执行。模型不能直接操作数据库、钱包、接单或提交审核。

## 真实与 Mock

- 真实 Chat 模型：LangChain4j 根据 Skill instructions 和工具白名单调用工具，输出 JSON 方案。
- Mock 模型：使用相同响应结构生成离线演示方案，不伪装成真实模型；UI 会显示 Mock 标记。
- 确认阶段无论真实还是 Mock，都调用同一个 `HarnessService.createTask`，走原扣费、状态机和调度链路。
