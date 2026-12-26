# OAuth / OIDC 登录（Casdoor）

语文大比拼的登录页不再显示游戏内密码登录或注册表单，只自动跳转到自建的
[Casdoor](https://casdoor.ai/)（“**天空岛通行证**”）。Casdoor 同时负责登录和注册，
认证完成后回到游戏签发本站 JWT。

```text
浏览器访问 /login
  │ 302 /api/auth/oauth/start?redirect=...
  ▼
Casdoor 登录/注册页
  │ 本地密码或第三方 OAuth
  ▼
授权码回调
  │ 兑换并校验 ID Token（iss/aud/nonce/签名）
  ▼
查找/创建游戏账号并签发游戏 JWT
```

## 1. 登录行为

- 登录页只做重定向：访问 `/login` 会立即跳到 Casdoor；OAuth 出错时显示错误页，不会自动循环跳转。
- 登录页不再提供游戏内用户名密码登录、注册或忘记密码入口。
- 首次登录按 `issuer + subject` 查找 `oauth_identities`。
- 如果 Casdoor 返回的邮箱已验证，且游戏里存在同邮箱的已验证账号，会关联到该账号。
- 当前线上 `OAUTH_AUTO_REGISTER=true`：没有可关联账号时，首次 OAuth 登录会用 Casdoor 的
  `name`（用户名）和 `displayName`（昵称）自动创建游戏账号，角色为 `player`。
- `OAUTH_AUTO_REGISTER=false` 时，未关联的 Casdoor 用户会收到 `not_linked`，不会创建游戏账号。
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
OAUTH_AUTO_REGISTER=true

# 继续用于旧注册接口/重置密码的 Casdoor 同步（可选）
CASDOOR_API_URL=https://auth.alistnas.top
CASDOOR_ORG=wenmo
CASDOOR_APP=app-wenmo
CASDOOR_SYNC_USER=wenmo_sync
CASDOOR_SYNC_PASSWORD=同步账号密码
```

- `OAUTH_REDIRECT_URL` 留空时默认使用 `APP_BASE_URL + /api/auth/oauth/callback`。
- 回调地址必须与 Casdoor 应用 `app-wenmo` 的 **Redirect URLs** 完全一致。
- `OAUTH_AUTO_REGISTER=true` 是当前 Casdoor 注册流程的必要配置：Casdoor 用户第一次访问游戏时自动创建游戏账号。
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
  - 自助注册：开启（`EnableSignUp=true`、`DisableSelfSignup=false`、无需审批）
  - 注册字段：用户名、显示名、密码、确认密码；邮箱可选；手机/协议/语言项隐藏
  - Signin Session：开启，方便 Casdoor 侧保持登录会话
  - Token Format：`JWT`
  - Cert：`cert-built-in`

Casdoor 管理控制台：<https://auth.alistnas.top>，使用 `built-in/admin` 登录，可管理用户、组织、应用、注册字段、登录方式和上游 OAuth。

### 3.2 已有账号与同步账号

已有 24 个正式游戏账号已迁移到 Casdoor `wenmo` 组织：

- 用户 ID 固定为 `wenmo-<游戏用户 ID>`，与游戏 `oauth_identities.subject` 一致。
- 密码使用游戏数据库里的 bcrypt 哈希，并通过 `passwordType=bcrypt` 导入，Casdoor 不重新哈希。
- 同步账号密码在服务器 `/opt/casdoor/sync-password.txt`，游戏端通过 `CASDOOR_SYNC_PASSWORD` 读取。
- 新用户不再由游戏页面注册，而是在 Casdoor 注册；首次访问游戏时自动创建游戏账号。

## 4. 注册、首次登录与改密

当前正常流程：

1. 用户在 Casdoor 登录页点击注册，创建 `wenmo` 组织的 Casdoor 账号；
2. 回到游戏发起 OAuth，游戏校验 ID Token；
3. 没有 `oauth_identities` 映射时，如果启用了 `OAUTH_AUTO_REGISTER`，游戏用 Casdoor 用户名/显示名创建游戏账号，角色 `player`；
4. 游戏写入 `oauth_identities`（`subject = 该 Casdoor 用户 ID`）并返回游戏 JWT。

服务端仍保留 `casdoor_sync_jobs` 队列和 `wenmo_sync` 同步账号，用于兼容游戏内旧注册接口以及重置密码时的账号/密码哈希同步。后台 worker 每 5 秒处理，失败后 15 秒重试。

查看待同步任务：

```sql
SELECT user_id, attempts, last_error, last_attempt_at
FROM casdoor_sync_jobs
ORDER BY updated_at;
```

同步日志前缀：`casdoor sync:`。

## 5. 第三方 OAuth（可选）

在 Casdoor 控制台的 Providers 中可添加 GitHub、Google、Linux.do 等上游身份源。以 GitHub OAuth App 为例，回调地址通常填写：

```text
https://auth.alistnas.top/callback
```

具体回调路径以 Casdoor 对应 Provider 页面显示为准。添加上游 OAuth 后，玩家可以在 Casdoor 页面选择第三方登录；是否自动创建 Casdoor 用户由 Provider 配置决定。游戏端按 Casdoor 返回的 `sub` 关联游戏账号。

## 6. 安全要点

- 游戏端使用授权码 + PKCE（S256）+ state + OIDC nonce；state 存在 HMAC 签名、HttpOnly、SameSite=Lax 的 Cookie 中。
- 只接受配置的 `OAUTH_ISSUER` 签发且 `aud` 等于游戏 Client ID 的 ID Token。
- 游戏登录页只允许跳转到 Casdoor，不再暴露游戏密码表单；后端旧接口保留仅为兼容和改密同步。
- 不自动信任 OAuth 传来的头像 URL；头像仍只能由本站上传。
- Casdoor 的 `built-in/admin` 密码、应用 Client Secret、同步账号密码和 `JWT_SECRET` 都只保存在服务器 `.env` / 密码文件中，权限 600。
- 不要在没有 TLS 的域名上暴露 Casdoor，也不要把密码文件提交到仓库。
- 如果 Casdoor 账号与游戏账号失去关联，可由管理员在游戏 `oauth_identities` 中核查；不要在未确认身份的情况下手工把外部身份绑定到高权限账号。
