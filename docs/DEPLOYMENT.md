# 部署运维

## 1. 组件

| 组件 | 必需 | 说明 |
| --- | --- | --- |
| PostgreSQL | ✅ | 已有题库与业务表 |
| Go 服务 | ✅ | REST + WebSocket（可选内嵌前端） |
| 浏览器 | ✅ | WebRTC、AudioWorklet |
| TURN | 可选 | 改善对称 NAT 下的 WebRTC，失败仍可 PCM 中转 |
| Redis | ❌ | 当前版本不使用 |

## 2. 环境变量

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `APP_ENV` | development | production 时强制 Gin release 与 JWT 长度 |
| `SERVER_ADDR` | `:8080` | 监听地址；本地 `.env` 使用 `:8088` |
| `DATABASE_URL` | — | **必填**，PostgreSQL 连接串 |
| `DB_MAX_CONNS` | 20 | GORM 连接池最大连接 |
| `AUTO_MIGRATE` | true | 启动时执行迁移 |
| `JWT_SECRET` | 开发默认 | 生产必填，≥32 字符 |
| `TOKEN_TTL` | `168h` | 登录令牌有效期 |
| `WS_TICKET_TTL` | `90s` | WebSocket 一次性票据有效期 |
| `SEED_ADMIN` | true | 是否创建默认管理员 |
| `ADMIN_USERNAME` | admin | |
| `ADMIN_PASSWORD` | Wenmo@2026 | 仅首次创建时使用 |
| `ADMIN_NICKNAME` | 管理员 | |
| `ALLOWED_ORIGINS` | localhost | 逗号分隔；`*` 允许全部 |
| `TRUSTED_PROXIES` | 空 | 反向代理网段/IP，逗号分隔 |
| `REALTIME_ENABLED` | true | 是否启用在线房间/WebSocket/语音；Vercel 同样支持 |
| `APP_BASE_URL` | http://localhost:8088 | 密码重置邮件里的站点地址 |
| `OAUTH_ISSUER` | 空 | OAuth/OIDC 提供方 Issuer，例如 `https://auth.alistnas.top` |
| `OAUTH_CLIENT_ID` | 空 | Casdoor 应用 Client ID |
| `OAUTH_CLIENT_SECRET` | 空 | Casdoor 应用 Client Secret |
| `OAUTH_REDIRECT_URL` | 空 | 默认 `APP_BASE_URL + /api/auth/oauth/callback`，需与 Casdoor 应用 Redirect URLs 一致 |
| `OAUTH_PROVIDER_NAME` | `OAuth` | 登录页按钮显示名称 |
| `OAUTH_SCOPES` | `openid,profile,email` | OIDC scopes，逗号分隔 |
| `OAUTH_AUTO_REGISTER` | `false` | 是否允许 OAuth 自动创建新账号；当前 Casdoor 注册流程在线上设为 `true`，首次通行证登录会创建游戏账号 |
| `CASDOOR_API_URL` | 空 | Casdoor API 地址；留空默认等于 `OAUTH_ISSUER` |
| `CASDOOR_ORG` | 空 | 游戏用户所在 Casdoor 组织，例如 `wenmo` |
| `CASDOOR_APP` | 空 | Casdoor 应用名，例如 `app-wenmo` |
| `CASDOOR_SYNC_USER` | 空 | 有组织管理员权限的 Casdoor 同步账号 |
| `CASDOOR_SYNC_PASSWORD` | 空 | 同步账号密码（仅用于服务器端调用 Casdoor 管理 API） |

游戏注册/重置密码会写入 `casdoor_sync_jobs` 队列，由后台 worker 自动同步到 Casdoor。Casdoor 部署、应用和账号迁移见 [OAuth / Casdoor 登录](OAUTH.md)。
| `SMTP_HOST` | 空 | 重置密码 SMTP 主机；不配置时链接写入服务端日志 |
| `SMTP_PORT` | 587 | SMTP 端口 |
| `SMTP_USERNAME` / `SMTP_PASSWORD` | 空 | SMTP 账号 |
| `MAIL_FROM` | 空 | 发件人 |
| `WEB_DIST` | 空 | 可选：使用外部前端目录；留空则使用二进制内嵌前端 |
| `SERVE_WEB` | `true` | 设为 `false` 时只提供 API/WS，由 Nginx/CDN 托管前端 |
| `FRONTEND_BUILD_ID` | 空 | 独立部署时由前端 CI 注入的构建标识 |
| `METRICS_API_KEY` | 空 | `/metrics` 的 API Key；留空不开放 |
| `UPLOAD_DIR` | `data/uploads` | 头像上传目录，需可写并持久化 |
| `GAME_MIN_PLAYERS` | 2 | |
| `GAME_MAX_PLAYERS` | 6 | |
| `GAME_DEFAULT_ROUNDS` | 8 | |
| `GAME_DEFAULT_SECONDS` | 20 | |
| `STUN_URLS` | Google/Cloudflare | 逗号分隔 |
| `TURN_URL` | 空 | 可选 |
| `TURN_USERNAME` | 空 | |
| `TURN_CREDENTIAL` | 空 | |
| `VOICE_FRAME_MAX_BYTES` | 4096 | 中转帧上限 |
| `HOST_PORT` | 8088 | Docker Compose 映射端口 |

> 客户端错误日志表 `client_error_logs` 由迁移 `0018_client_error_logs.sql` 自动创建，无需额外配置。日志可通过管理后台 `/admin/logs` 查看与删除；如需限制保留时长，可定期执行 `DELETE FROM client_error_logs WHERE created_at < now() - interval '90 days'`。

## 3. 本地开发

```bash
cp .env.example .env
# 修改 DATABASE_URL / JWT_SECRET / ADMIN_PASSWORD
cd web && npm install && cd ..
go run ./cmd/server
```

另开终端：

```bash
cd web && npm run dev
```

- 后端：<http://127.0.0.1:8088>
- 前端：<http://127.0.0.1:5173>
- WS 代理：Vite `/ws` → `ws://127.0.0.1:8088`

## 4. 单机生产部署（systemd）

```bash
# 1. 构建
make build

# 2. 目录（只需二进制和 .env，前端已嵌入）
sudo mkdir -p /opt/wenmo-arena
sudo cp bin/wenmo-arena /opt/wenmo-arena/
sudo cp .env /opt/wenmo-arena/.env
sudo chmod 600 /opt/wenmo-arena/.env
```

`/etc/systemd/system/wenmo-arena.service`：

```ini
[Unit]
Description=Wenmo Arena
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=wenmo
Group=wenmo
WorkingDirectory=/opt/wenmo-arena
EnvironmentFile=/opt/wenmo-arena/.env
ExecStart=/opt/wenmo-arena/wenmo-arena
Restart=on-failure
RestartSec=3
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now wenmo-arena
sudo systemctl status wenmo-arena
sudo journalctl -u wenmo-arena -f
```

## 5. Docker

```bash
cp .env.example .env
docker compose up -d --build
docker compose logs -f
```

- 容器内监听 `:8080`；宿主机默认 `8088`。
- 非 root 用户 `wenmo`。
- 健康检查：`/api/health`。
- 前端资源已通过 `go:embed` 打入二进制，容器不需要额外的静态目录。
- 数据库不在 compose 内，连接 `.env` 中的外部 PostgreSQL。

停止：

```bash
docker compose down
```

更新：

```bash
git pull   # 或替换源码
docker compose up -d --build
```

## 6. Nginx 反向代理

```nginx
upstream wenmo {
    server 127.0.0.1:8088;
    keepalive 32;
}

server {
    listen 443 ssl http2;
    server_name quiz.example.com;

    ssl_certificate     /etc/letsencrypt/live/quiz.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/quiz.example.com/privkey.pem;

    client_max_body_size 8m;

    location / {
        proxy_pass http://wenmo;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 90s;
    }

    location /ws {
        proxy_pass http://wenmo;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
        proxy_buffering off;
    }
}
```

如果使用 Nginx：

```env
TRUSTED_PROXIES=127.0.0.1,10.0.0.0/8
```

否则 Gin 默认不信任 `X-Forwarded-For`，限流会把所有用户视为代理 IP。

## 7. Caddy

```caddyfile
quiz.example.com {
    encode zstd gzip
    reverse_proxy 127.0.0.1:8088 {
        flush_interval -1
    }
}
```

Caddy 默认处理 WebSocket Upgrade。

## 8. 数据库

- 服务启动会自动执行迁移（`AUTO_MIGRATE=true`）。
- 生产建议先备份，再滚动发布。
- 如需手工控制迁移窗口，可设置 `AUTO_MIGRATE=false`，在发布前先运行一次迁移：

```bash
AUTO_MIGRATE=true timeout 60 ./wenmo-arena
```

但注意服务真正启动前会等待端口占用；更稳妥的做法是保持 `AUTO_MIGRATE=true` 并依赖 advisory lock，或在后续拆分独立的 `migrate` 子命令。

检查：

```sql
SELECT * FROM schema_migrations ORDER BY applied_at;
SELECT count(*) FROM works;
SELECT count(*) FROM questions;
```

## 9. HTTPS 与麦克风

浏览器只在以下环境允许 `getUserMedia`：

- `https://` 域名
- `http://localhost`
- `http://127.0.0.1`

生产环境必须启用 HTTPS，否则语音按钮会提示权限失败；答题与文字聊天仍可用。

## 10. 监控与日志

- 健康检查：`GET /api/health`
- 在线人数：`GET /api/meta` 或 WS `online_count`
- 日志：stdout，包含 HTTP 方法、路径、状态码、耗时；查询串被省略。
- 对局持久化失败会打印 `persist match <id>: ...`。
- Docker 日志已限制大小，systemd 使用 journald。
- 建议监控：
  - 健康检查 5xx
  - PostgreSQL 连接数
  - 进程 RSS / CPU
  - WS 在线连接数
  - 语音中转带宽（如使用）

## 11. 扩容

当前房间与对局状态在进程内存中，**只支持单实例**。多实例需要：

1. 使用 Redis 保存房间目录、用户所在房间与 pub/sub；
2. WebSocket 按房间路由或使用 Redis Streams；
3. 迁移限流到 Redis；
4. 对局状态需要一致性协调（或按房间分片到单实例）；
5. PCM 中转需要按房间广播到对应实例。

若暂时不改造，可通过单机纵向扩容 + 反向代理保持会话亲和（但当前只有单实例）。

## 12. 备份与恢复

```bash
# 全库备份
pg_dump -h 127.0.0.1 -U game -d game -Fc -f game-$(date +%F).dump

# 恢复
pg_restore -h <host> -U game -d game --clean --if-exists game-2026-12-06.dump
```

建议每日备份并保留 7–30 天；题目库是核心资产。

## 13. 升级

1. 备份数据库；
2. 拉取代码；
3. `make build`（或 `go generate ./internal/webui && go build -o bin/wenmo-arena ./cmd/server`，会构建前端并嵌入二进制）；
4. 停止旧进程 / `docker compose up -d --build`；
5. 新进程启动时自动迁移；
6. 检查 `/api/health` 与登录、开始游戏、语音。

## 14. 安全清单

- [ ] 修改默认管理员密码
- [ ] `JWT_SECRET` 随机且 ≥32 字符
- [ ] `.env` 权限 600，未提交到版本库
- [ ] 全站 HTTPS/WSS
- [ ] 设置 `ALLOWED_ORIGINS` 为实际域名
- [ ] 设置 `TRUSTED_PROXIES`
- [ ] 数据库不对公网开放，使用强密码
- [ ] 定期备份
- [ ] 限制管理端访问来源（可选 VPN/白名单）
- [ ] 观察异常登录与语音帧频率
