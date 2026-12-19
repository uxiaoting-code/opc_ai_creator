# OPC 对外只读 MCP Server

## 入口

```text
POST http://<host>:8080/mcp
Authorization: Bearer opc_pat_xxx
Content-Type: application/json
Accept: application/json, text/event-stream
MCP-Protocol-Version: 2025-06-18
```

采用无状态 Streamable HTTP，返回 `application/json` JSON-RPC 响应。支持
`initialize`、`notifications/initialized`、`ping`、`tools/list`、`tools/call`。

## 个人访问令牌（PAT）

令牌由当前用户在 App 的「开发者接入」页创建，明文只展示一次，数据库仅保存 SHA-256。
令牌绑定用户 ID 和只读 Scope，工具参数不能指定其他用户。

允许的 Scope：

```text
orders:read
tasks:read
skills:read
models:read
works:read
```

## 只读工具

| 工具 | Scope | 说明 |
|---|---|---|
| `get_current_work` | orders:read | 当前订单、最新提交与可执行动作 |
| `list_available_orders` | orders:read | 可接订单，可按媒体类型筛选 |
| `get_order_detail` | orders:read | 订单详情 |
| `list_available_skills` | skills:read | 已启用创作线路 |
| `list_available_models` | models:read | 已上架模型 |
| `list_my_tasks` | tasks:read | 当前用户任务列表 |
| `get_task_status` | tasks:read | 按任务编号查询状态 |
| `list_recent_works` | works:read | 当前用户最近作品 |

本版本不开放接单、创建任务、提交、审核、钱包等写操作。

## 客户端配置

支持远程 Streamable HTTP 并允许自定义 Bearer Header 的 MCP Client，可填写：

```json
{
  "url": "http://127.0.0.1:8080/mcp",
  "headers": {
    "Authorization": "Bearer opc_pat_xxxxxxxxx"
  }
}
```

公网或手机/其他电脑访问时，需要把服务部署到对方可达的局域网地址或 HTTPS 域名。
若客户端强制使用 OAuth 2.1，本版本 PAT 不能替代 OAuth。
