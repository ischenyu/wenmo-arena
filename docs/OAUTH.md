# OAuth / OIDC 登录（Casdoor）

语文大比拼保留游戏用户名密码登录，同时接入自建的 [Casdoor](https://casdoor.ai/)：
登录页按钮显示为“**天空岛通行证登录**”，点击后跳转 Casdoor 完成认证，再回到游戏签发本站 JWT。

```text
浏览器 ── 点击“天空岛通行证登录” ──> 语文大比拼
                                      │  302 /login/oauth/authorize + PKCE + state
                                      ▼
                                https://auth.alistnas.top
                                      │  Casdoor 本地密码或第三方 OAuth
                                      ▼
                                 授权码回调
                                      │  兑换并校验 ID Token（iss/aud/nonce/签名）
                                      ▼
                                关联本站账号并签发游戏 JWT
```

## 1. 登录行为

- 首次登录按 `issuer + subject` 查找 `oauth_identities`。
- 新身份只有在 OAuth 邮箱已验证、且本站账号也验证了同一邮箱时才会自动关联。
- `OAUTH_AUTO_REGISTER=false`（默认）时，找不到可关联账号会返回 `not_linked`，不会创建新账号。
- 只有显式设置 `OAUTH_AUTO_REGISTER=true` 才会为新 OAuth 用户创建本站账号。
- OAuth 只做身份认证，不改变游戏角色；关联到 `admin` 账号时保留原管理员权限。
- 游戏账号状态为 `disabled` 时，即使 Casdoor 认证成功也会被游戏拒绝。

## 2. 游戏端环境变量

```env
OAUTH_ISSUER=https://auth.alistnas.top
OAUTH_CLIENT_ID=从-Casdoor-应用-app-wenmo-得到
OAUTH_CLIENT_SECRET=从-Casdoor-应用-app-wenmo-得到
OAUTH_REDIRECT_URL=https://game.alistnas.top/api/auth/oauth/callback
OAUTH_PROVIDER_NAME=天空岛通行证
OAUTH_SCOPES=openid,profile,email
OAUTH_AUTO_REGISTER=false

# 游戏注册/改密自动同步到 Casdoor（可选，不填则不启用同步）
CASDOOR_API_URL=https://auth.alistnas.top
CASDOOR_ORG=wenmo
CASDOOR_APP=app-wenmo
CASDOOR_SYNC_USER=wenmo_sync
CASDOOR_SYNC_PASSWORD=同步账号密码
```

- `OAUTH_ISSUER` / `OAUTH_CLIENT_ID` / `OAUTH_CLIENT_SECRET` 任一为空时，登录页不显示 OAuth 入口，密码登录不受影响。
- `OAUTH_REDIRECT_URL` 留空时默认使用 `APP_BASE_URL + /api/auth/oauth/callback`。
- 回调地址必须与 Casdoor 应用 `app-wenmo` 的 **Redirect URLs** 完全一致。
- `CASDOOR_API_URL` 留空时默认等于 `OAUTH_ISSUER`。

## 3. Casdoor 部署

生产目录：`/opt/casdoor`，数据在 PostgreSQL 的 `casdoor` 数据库。

```yaml
services:
  casdoor:
    image: casbin/casdoor:v4.38.0
    container_name: casdoor
    restart: unless-stopped
    env_file:
      - .env
    extra_hosts:
      - "host.docker.internal:host-gateway"
    ports:
      - "127.0.0.1:9999:8000"
```

`/opt/casdoor/.env` 关键项：

```env
driverName=postgres
dataSourceName=host=host.docker.internal port=5432 user=casdoor password=... dbname=casdoor sslmode=disable
dbName=casdoor
httpport=8000
runmode=prod
origin=https://auth.alistnas.top
originFrontend=https://auth.alistnas.top
copyrequestbody=true
```

Nginx 站点 `auth.alistnas.top` 反代到 `127.0.0.1:9999`。Casdoor 容器内部监听 8000，只把端口映射到本机回环地址；不要直接暴露 9999。

Casdoor 首次初始化时由 `initAdminPassword` 创建 `built-in/admin` 管理员。当前管理员密码存放在服务器 `/opt/casdoor/admin-password.txt`，请及时在 Casdoor 后台修改并妥善保存。

### 3.1 组织与应用

- 组织：`wenmo`（游戏玩家都在这个组织，不使用 `built-in`，避免每个玩家都成为全局管理员）
- 应用：`app-wenmo`
  - Organization：`wenmo`
  - Redirect URLs：`https://game.alistnas.top/api/auth/oauth/callback`
  - Password 登录：开启
  - 自助注册：关闭（注册仍走游戏，再由游戏后台同步到 Casdoor）
  - Token Format：`JWT`
  - Cert：`cert-built-in`

Casdoor 管理控制台：<https://auth.alistnas.top>，使用 `built-in/admin` 登录，可管理用户、组织、应用、登录方式、上游 OAuth 等。

### 3.2 同步账号

删除旧的 Tinyauth 后，游戏通过专用 Casdoor 组织管理员 `wenmo_sync` 调用管理 API：

- 用户 ID 固定为 `wenmo-<游戏用户 ID>`，与游戏 `oauth_identities.subject` 一致。
- 密码使用游戏数据库里的 bcrypt 哈希，并通过 `passwordType=bcrypt` 导入，Casdoor 不重新哈希。
- 同步账号密码在服务器 `/opt/casdoor/sync-password.txt`，游戏端通过 `CASDOOR_SYNC_PASSWORD` 读取。

首次迁移可手动批量创建用户；之后新注册、密码重置都会自动入队，由游戏后台任务重试同步。

## 4. 注册与改密自动同步

过渡期游戏注册仍走原来的游戏注册接口。注册成功后：

1. 写入游戏账号和 `oauth_identities` 映射（`subject = wenmo-<用户ID>`）；
2. 写入 `casdoor_sync_jobs` 待同步队列；
3. 游戏后台任务每 5 秒处理队列，调用 Casdoor API 创建用户或更新密码；
4. 失败时保留任务，15 秒后自动重试；`last_error` 记录失败原因；
5. 游戏密码登录不依赖 Casdoor，Casdoor 故障期间注册和游戏密码登录仍可完成，通行证登录要等同步成功后才能使用。

重置密码同样会更新 Casdoor 中的密码哈希，避免游戏密码和通行证密码不一致。

同步日志前缀：`casdoor sync:`。可用 SQL 查看待同步任务：

```sql
SELECT user_id, attempts, last_error, last_attempt_at
FROM casdoor_sync_jobs
ORDER BY updated_at;
```

## 5. 第三方 OAuth（可选）

在 Casdoor 控制台的 Providers 中可添加 GitHub、Google、Linux.do 等上游身份源。以 GitHub OAuth App 为例，回调地址通常填写：

```text
https://auth.alistnas.top/callback
```

具体回调路径以 Casdoor 对应 Provider 页面显示为准。添加上游 OAuth 后，玩家可以在 Casdoor 页面选择第三方登录；是否自动创建 Casdoor 用户由 Provider 配置决定。游戏端仍按 Casdoor 返回的 `sub` 关联游戏账号。

## 6. 安全要点

- 游戏端使用授权码 + PKCE（S256）+ state + OIDC nonce；state 存在 HMAC 签名、HttpOnly、SameSite=Lax 的 Cookie 中。
- 只接受配置的 `OAUTH_ISSUER` 签发且 `aud` 等于游戏 Client ID 的 ID Token。
- 不自动信任 OAuth 传来的头像 URL；头像仍只能由本站上传。
- Casdoor 的 `built-in/admin` 密码、应用 Client Secret、同步账号密码和 `JWT_SECRET` 都只保存在服务器 `.env` / 密码文件中，权限 600。
- 不要在没有 TLS 的域名上暴露 Casdoor，也不要把密码文件提交到仓库。
- 如果 Casdoor 账号与游戏账号失去关联，可由管理员在游戏 `oauth_identities` 中核查；不要在未确认身份的情况下手工把外部身份绑定到高权限账号。
