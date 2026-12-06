# 部署到 Vercel

Vercel 对长期 WebSocket 连接支持有限。本项目提供两种部署方式：

## 方式一：整站 Go 服务部署到 Vercel（快速体验）

根目录 [vercel.json](../vercel.json) 的 `buildCommand` 只有一行短命令，实际构建由 [`scripts/vercel-build.sh`](../scripts/vercel-build.sh) 完成：

1. 进入 `web/` 执行 `npm ci` 并构建 Vue 前端；
2. 将 `web/dist` 复制到 `internal/webui/dist`；
3. 通过 `go:embed` 把前端嵌入 Go 服务；
4. 编译 `cmd/server` 为 Vercel Go 函数。

脚本支持 `VERCEL_OUTPUT_FILE`，默认输出 `server`。把长命令移入脚本后，`buildCommand` 不再触发 Vercel 的 256 字符限制。

`vercel.json` 使用 `"framework": "go"`，配置与 `CampusGo` 的部署方式一致。

### 操作

1. 在 Vercel 新建项目并导入仓库；
2. **Root Directory 保持仓库根目录**，不要选择 `web`；
3. Framework 选择 Go（通常会自动识别）；
4. Build Command 不要覆盖，`vercel.json` 已设置；
5. 在 **Settings → Environment Variables** 配置：

| 变量 | 必填 | 说明 |
| --- | --- | --- |
| `DATABASE_URL` | ✅ | PostgreSQL 连接串；也兼容 Vercel Postgres 的 `POSTGRES_URL` |
| `JWT_SECRET` | ✅ | 至少 32 位随机字符串 |
| `ADMIN_USERNAME` | 建议 | 默认 `admin` |
| `ADMIN_PASSWORD` | 建议 | 首次创建管理员的密码，请使用强密码 |
| `SEED_ADMIN` | 否 | 是否创建管理员，默认 true |
| `AUTO_MIGRATE` | 否 | 默认 true，冷启动自动迁移 |
| `TZ` | 否 | 建议 `Asia/Shanghai` |

首次部署会自动执行数据库迁移并创建管理员。

### 能力范围

| 功能 | Vercel 整站模式 |
| --- | --- |
| 登录 / 注册 | ✅ |
| 题库 / 排行榜 / 个人中心 | ✅ |
| 管理后台 | ✅ |
| 单人练习 | ✅ |
| 面对面 PK | ✅ |
| 在线房间 / WebSocket | ❌（由 `realtimeEnabled=false` 自动隐藏） |
| P2P / 服务器中转语音 | ❌ |

Vercel 运行环境会自动：

```env
APP_ENV=production
SERVER_ADDR=:$PORT
REALTIME_ENABLED=false
DB_MAX_CONNS=5
```

`/api/config` 返回 `deployment: "vercel"` 和 `realtimeEnabled: false`，前端会自动显示“在线预览模式”，将在线房间入口禁用。练习、面对面 PK、后台和题库仍然可用。

> 如果强制 `REALTIME_ENABLED=true`，前端会尝试连接 `/ws`；但 Vercel Function 不保证长期 WebSocket，请勿在生产依赖该方式。

## 方式二：Vercel 静态前端 + 独立 Go 后端（推荐生产）

这是保留在线房间和语音的推荐架构：

```text
Vercel CDN ── 前端静态资源
      │
      └── HTTPS / WSS ──► 独立 Go 服务（房间/语音/WebSocket）
```

1. 将 Go 服务部署到可运行长连接的服务器（Docker、VPS、Fly.io、Railway 等）；
2. Vercel 项目 **Root Directory 选择 `web`**；
3. 在 Environment Variables 设置：

```env
VITE_API_BASE=https://api.example.com/api
VITE_WS_URL=wss://api.example.com/ws
```

4. Go 服务的 `ALLOWED_ORIGINS` 加入 Vercel 域名，例如：

```env
ALLOWED_ORIGINS=https://your-app.vercel.app,https://quiz.example.com
```

5. 重新部署。`web/vercel.json` 只负责 SPA fallback，不会把 `/api` 误当成页面。

### 静态前端部署检查

```bash
cd web
VITE_API_BASE=https://api.example.com/api \
VITE_WS_URL=wss://api.example.com/ws \
npm run build
```

打开页面后，浏览器 Network 中 `/api/config` 应指向你的 Go 服务。

## 常见问题

### WebSocket 连接失败 / 一直重连

整站 Vercel 模式不支持长期 WebSocket，请按方式二把后端放到长连接服务器，并将 `REALTIME_ENABLED=true`。前端会自动显示在线模式的入口。

### 数据库连接失败

确认 `DATABASE_URL` 使用了外部可访问的 PostgreSQL（不要使用 `localhost`）；Vercel Postgres 可直接使用 `POSTGRES_URL`。

### 页面刷新 404

使用整站 Go 模式时不要设置 `web/vercel.json`；使用静态前端模式时 Root Directory 必须是 `web`，`web/vercel.json` 已包含 SPA fallback。

### 管理员密码无法登录

`ADMIN_PASSWORD` 只在管理员首次创建时生效。已有数据库中的密码不会被覆盖，请使用当前数据库里的密码，或在数据库中生成 bcrypt 哈希后更新。
