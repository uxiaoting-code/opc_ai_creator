# Docker 容器交付说明

## 架构

```text
浏览器
  └── web (Nginx, 宿主机 8080)
        ├── /           Flutter Web 用户 App
        ├── /admin/     admin-web 管理后台
        ├── /api/**     Spring Boot server
        ├── /upload/**  Spring Boot server
        └── 文档路径     Spring Boot server

server (Spring Boot, mysql profile)
  └── mysql:3306   MySQL 8.0
```

MySQL 和 Spring Boot 不对宿主机暴露端口，只通过 Nginx 统一访问。

## 首次启动

1. 确认已安装并启动 Docker Desktop。
2. 先用本机 Flutter 构建生产 Web 产物：

```powershell
cd E:\code_project\opc_ai_creator
flutter pub get
flutter build web --release `
  --dart-define=APP_ENV=production `
  --dart-define=PROD_BASE_URL= `
  --dart-define=BYPASS_LOGIN=false
```

也可以执行脚本：

```powershell
.\scripts\build-web-production.ps1
```

Web 构建产物位于 `build/web`，Docker Web 镜像会把这个目录复制到 Nginx。

3. 在项目根目录复制环境变量模板：

```powershell
Copy-Item .env.example .env
notepad .env
```

至少修改：

```text
MYSQL_ROOT_PASSWORD
MYSQL_PASSWORD
```

真实模型为可选项，不需要真实 Key 时保持：

```text
OPC_PROVIDER_ALIYUN_VIDEO_ENABLED=false
OPC_PROVIDER_ALIYUN_TTS_ENABLED=false
OPC_PROVIDER_VOLCENGINE_IMAGE_ENABLED=false
OPC_AI_LANGCHAIN_MODE=mock
```

4. 构建并启动：

```powershell
docker compose up --build -d
```

如果本机已有 Spring Boot 占用 `8080`，先停止本地后端，或在 `.env` 中设置
`APP_PORT=8088`。

4. 查看容器状态：

```powershell
docker compose ps
```

5. 打开：

```text
用户 App：http://localhost:8080/
管理后台：http://localhost:8080/admin/
健康检查：http://localhost:8080/api/health
```

演示账号：

```text
demo / demo123
admin / admin123
```

## 真实模型配置

可以在 `.env` 中设置真实 Key 后首次启动，也可以启动后进入管理后台配置。
容器首次启动时，环境变量会初始化以下模型：

```text
火山 Seedream 图片：OPC_PROVIDER_VOLCENGINE_IMAGE_*
阿里云可灵视频：OPC_PROVIDER_ALIYUN_VIDEO_*
阿里云 CosyVoice：OPC_PROVIDER_ALIYUN_TTS_*
DeepSeek Chat：OPC_AI_LANGCHAIN_*（MODE=openai-compatible）
```

初始化结果保存在 MySQL 命名卷 `mysql_data`，后续重启容器仍保留。

## 数据持久化

```text
mysql_data   -> /var/lib/mysql
opc_uploads  -> /app/data/uploads
```

普通重启不会丢数据：

```powershell
docker compose restart
docker compose down
docker compose up -d
```

只有显式执行下面命令才会删除数据库和上传文件：

```powershell
docker compose down -v
```

## 常用运维

```powershell
docker compose logs -f server
docker compose logs -f web
docker compose logs -f mysql
docker compose stop
docker compose start
docker compose down
```

## 安全约定

- `.env` 不提交 Git，真实 API Key 不 COPY 到镜像；
- MySQL 和 8080 后端端口不直接暴露；
- 容器启动时关闭固定 dev-token；
- Flutter Web 使用真实登录页，不使用脚手架放行；
- 上传文件和数据库只保存在命名卷中。

## 本地开发

本地开发仍可使用 H2：

```powershell
cd server
.\mvnw.cmd spring-boot:run
```

容器交付固定使用 MySQL profile，H2 仅用于本地开发和自动化测试。
