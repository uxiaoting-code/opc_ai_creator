# 阿里云百炼 Provider 接入契约

## 1. 目标

本文件记录项目内两个阿里云百炼真实 Provider：

```text
aliyun-kling-video -> 可灵图生视频（百炼托管）
aliyun-cosyvoice   -> CosyVoice 文本转语音
```

Flutter 和现有 `/api/**` 响应结构不变。模型目录由后端 Seeder 写入，前端仍按
`providerConfigId` 选择模型。

## 2. 可灵视频

官方异步接口：

```text
POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/services/aigc/video-generation/video-synthesis
GET  https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/tasks/{task_id}
```

请求头必须包含：

```text
Authorization: Bearer <API_KEY>
Content-Type: application/json
X-DashScope-Async: enable
```

图生视频请求映射：

```json
{
  "model": "kling/kling-v3-omni-video-generation",
  "input": {
    "prompt": "视频运动提示词",
    "negative_prompt": "不希望出现的内容",
    "media": [
      {"type": "first_frame", "url": "https://public.example/frame.png"}
    ]
  },
  "parameters": {
    "mode": "std",
    "duration": 5,
    "audio": false,
    "watermark": false
  }
}
```

`first_frame.url` 支持公网 HTTP/HTTPS 地址或 Base64 图片。项目本地
`/upload/...` 路径由 Provider 读取磁盘文件后自动转换为
`data:image/png;base64,...`，不会再把本地路径直接传给百炼。

状态映射：

```text
PENDING / RUNNING -> 任务继续轮询
SUCCEEDED         -> SUCCESS + output.video_url
FAILED / CANCELED / UNKNOWN -> FAILED
```

## 3. CosyVoice TTS

当前 Provider 使用 DashScope SpeechSynthesizer HTTP 同步接口：

```text
POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer
```

请求体：

```json
{
  "model": "cosyvoice-v3-plus",
  "input": {
    "text": "要合成的文本"
  },
  "parameters": {
    "voice": "longanyang",
    "format": "mp3",
    "sample_rate": 22050,
    "rate": 1.0,
    "volume": 50
  }
}
```

成功响应优先读取：

```text
output.audio.url
```

兼容 Base64 音频路径：

```text
output.audio.data
```

如果返回远程 URL，现有 `GeneratedMediaLocalizer` 会在任务成功时下载到
`/upload`，避免临时 URL 过期和 Flutter Web 跨域问题。

Flutter 现有音色值（如 `warm_female`）不是 CosyVoice 官方音色编号。Provider
会使用配置的默认音色；调用方显式传入 `long...` 开头的官方音色时才会透传。

## 4. 配置来源与优先级

两个 Provider 优先读取管理端 `t_ai_provider_config` 中对应模型配置：

```text
baseUrl       -> 阿里云百炼接口根地址
modelName     -> kling/kling-v3-omni-video-generation 或 cosyvoice-v3-plus
apiKey        -> 阿里云百炼 API Key
timeoutSeconds -> 单次请求超时
```

后台未填写的字段再回退环境变量。真实 Key 不得写入 Git、Flutter、日志或响应；
它只保存在本地 H2 数据库或部署环境变量中。admin-web 读取详情时只返回脱敏值。

服务端 Seeder 启动时会创建两个模型目录行；如果数据库行的 `baseUrl` / `apiKey` /
`modelName` 为空，或 `baseUrl` 是 `api.example.com` 等示例/占位地址，且启动环境中
存在对应值，会把这些值补入本地数据库。有效且非占位的已有配置不会被 Seeder 覆盖。
如果最终地址仍无效或配置不完整，该模型会被自动下线，禁止在用户端被选中。

### 可灵视频后台配置

```text
Provider 实现：aliyun-kling-video
baseUrl：https://{你的工作空间ID}.cn-beijing.maas.aliyuncs.com
上游模型名：kling/kling-v3-omni-video-generation
鉴权方式：API Key
超时：900
```

### CosyVoice 后台配置

```text
Provider 实现：aliyun-cosyvoice
baseUrl：https://{你的工作空间ID}.cn-beijing.maas.aliyuncs.com
上游模型名：cosyvoice-v3-plus
鉴权方式：API Key
超时：180
```

### 环境变量兜底

环境变量仍保留，用于首次启动、容器部署或数据库未填 Key 的情况。

### 可灵视频

```text
OPC_PROVIDER_ALIYUN_VIDEO_ENABLED=true
OPC_PROVIDER_ALIYUN_VIDEO_WORKSPACE_ID=ws-xxxxxxxx
OPC_PROVIDER_ALIYUN_VIDEO_API_KEY=...
OPC_PROVIDER_ALIYUN_VIDEO_MODEL=kling/kling-v3-omni-video-generation
OPC_PROVIDER_ALIYUN_VIDEO_MODE=std
OPC_PROVIDER_ALIYUN_VIDEO_DURATION_SECONDS=5
OPC_PROVIDER_ALIYUN_VIDEO_AUDIO=false
OPC_PROVIDER_ALIYUN_VIDEO_WATERMARK=false
```

### CosyVoice

```text
OPC_PROVIDER_ALIYUN_TTS_ENABLED=true
OPC_PROVIDER_ALIYUN_TTS_WORKSPACE_ID=ws-xxxxxxxx
OPC_PROVIDER_ALIYUN_TTS_API_KEY=...
OPC_PROVIDER_ALIYUN_TTS_MODEL=cosyvoice-v3-plus
OPC_PROVIDER_ALIYUN_TTS_VOICE=longanyang
OPC_PROVIDER_ALIYUN_TTS_FORMAT=mp3
OPC_PROVIDER_ALIYUN_TTS_SAMPLE_RATE=22050
```

API Key、业务空间和模型必须属于同一地域（华北2·北京）。如果 API Key 创建在
默认业务空间，应使用默认地址，或为配置的业务空间单独创建 Key。

## 5. 失败策略

- 真实 Provider 始终优先调用；视频通道遇到上游产品未激活、模型未开通、
  额度/限流或通道不可用时，由 Harness 自动切换为基于参考图的本地可播放视频兜底，
  避免用户端直接出现供应商失败；
- 401/403 错误会保留供应商 `code/message`，便于排查 Key、额度和模型授权；
- 日志与 API 响应不得输出 API Key；兜底结果的 `resultJson` 保留原供应商错误摘要；
- `MockAiProvider` 继续作为显式 Mock 线路保留。

## 6. 管理后台连通性测试

管理端模型配置页保存的 `providerImpl = aliyun-kling-video` 会路由到
`AliyunKlingVideoProvider`，并优先使用当前模型配置中的 `baseUrl`、`modelName`、
`apiKey` 和 `timeoutSeconds`。`aliyun-cosyvoice` 使用相同优先级。

“连通性测试”不会提交真实的视频生成任务，避免产生费用。它验证：

- Provider 是否已由 Spring 注册；
- 当前模型配置或环境变量中的 Base URL、模型名和 API Key 是否完整。

该测试只检查配置完整性，不会调用真实生成接口或产生费用。

正式网络连通性、鉴权、模型额度和生成能力由实际生成任务验证。
