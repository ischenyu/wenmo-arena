# OAuth / OIDC 登录（Tinyauth）

语文大比拼既保留用户名密码登录，也可以把登录委托给自建的 [Tinyauth](https://tinyauth.app/)：

```text
浏览器 ── 点击“天空岛通行证登录” ──> 语文大比拼
                                      │  302 /authorize + PKCE + state
                                      ▼
                                https://auth.alistnas.top
                                      │  本地账号或 GitHub/Google 等 OAuth
                                      ▼
                                 授权码回调
                                      │  兑换 ID Token，校验签名/iss/aud/nonce
                                      ▼
                                关联本站账号并签发 JWT
```

## 1. 登录行为

- 首次登录按 `issuer + subject` 查找 `oauth_identities`。
- 新身份只有在其 OAuth 邮箱已验证、且本站账号也验证了同一邮箱时，才会自动关联。  
  这样可以让现有管理员/玩家账号直接使用 OAuth 登录。
- `OAUTH_AUTO_REGISTER=false`（默认）时，找不到可关联账号会返回 `not_linked`，不会创建新账号。
- 只有显式设置 `OAUTH_AUTO_REGISTER=true` 才会为新 OAuth 用户创建本站账号。
- OAuth 只作为身份认证，不改变账号角色；关联到 `admin` 账号时保留原管理员权限。
- 当前状态为 `disabled` 的账号即使完成 OAuth 认证也会被拒绝登录。

## 2. 游戏端环境变量

```env
OAUTH_ISSUER=https://auth.alistnas.top
OAUTH_CLIENT_ID=从-tinyauth-oidc-create-得到
OAUTH_CLIENT_SECRET=从-tinyauth-oidc-create-得到
OAUTH_REDIRECT_URL=https://game.alistnas.top/api/auth/oauth/callback
OAUTH_PROVIDER_NAME=天空岛通行证
OAUTH_SCOPES=openid,profile,email
OAUTH_AUTO_REGISTER=false
```

`OAUTH_ISSUER` / `OAUTH_CLIENT_ID` / `OAUTH_CLIENT_SECRET` 任一为空时，登录页不显示 OAuth 入口，密码登录不受影响。`OAUTH_REDIRECT_URL` 留空时默认使用 `APP_BASE_URL + /api/auth/oauth/callback`。

回调地址必须与 Tinyauth 客户端的 `TRUSTEDREDIRECTURIS` 完全一致（协议、主机、路径都要一致）。

## 3. Tinyauth 部署

Tinyauth 需要 HTTPS 才能作为 OIDC 服务端。`/opt/tinyauth/docker-compose.yml` 示例：

```yaml
services:
  tinyauth:
    image: ghcr.io/tinyauthapp/tinyauth:v5.2.0
    container_name: tinyauth
    restart: unless-stopped
    env_file:
      - .env
    network_mode: host
    volumes:
      - ./data:/data
```

生产环境由 Nginx 反代到 `127.0.0.1:9999`，因此 Tinyauth 使用 host 网络并只监听本机：

```env
TINYAUTH_SERVER_ADDRESS=127.0.0.1
TINYAUTH_SERVER_PORT=9999
```

生成站点使用的 OIDC 客户端：

```bash
docker run --rm ghcr.io/tinyauthapp/tinyauth:v5.2.0 oidc create wenmo
```

把输出中的 Client ID / Client Secret 填入 `/opt/tinyauth/.env` 和游戏端 `.env`。Tinyauth 侧：

```env
TINYAUTH_APPURL=https://auth.alistnas.top
TINYAUTH_AUTH_SECURECOOKIE=true
TINYAUTH_AUTH_SUBDOMAINSENABLED=false
TINYAUTH_AUTH_TRUSTEDPROXIES=127.0.0.1,::1
TINYAUTH_DATABASE_DRIVER=postgres
TINYAUTH_DATABASE_PATH=postgresql://tinyauth:数据库密码@127.0.0.1:5432/tinyauth?sslmode=disable
TINYAUTH_OIDC_CLIENTS_WENMO_CLIENTID=...
TINYAUTH_OIDC_CLIENTS_WENMO_CLIENTSECRET=...
TINYAUTH_OIDC_CLIENTS_WENMO_TRUSTEDREDIRECTURIS=https://game.alistnas.top/api/auth/oauth/callback
TINYAUTH_OIDC_CLIENTS_WENMO_NAME=语文大比拼
```

`TRUSTEDPROXIES` 应填写 Tinyauth 前面 Nginx 的地址。当前 Nginx 以 host 网络运行并反代到 `127.0.0.1:9999`，所以是 `127.0.0.1,::1`。

`/data` 必须持久化，里面保存 OIDC 签名密钥；删除它会导致所有 OIDC 客户端需要重新授权。登录会话和授权同意记录保存在 PostgreSQL 的 `tinyauth` 数据库中，Tinyauth 启动时会自动建表。

### 3.1 本地登录账号

Tinyauth 本地账号用官方命令生成：

```bash
docker run --rm ghcr.io/tinyauthapp/tinyauth:v5.2.0 \
  user create --username youruser --password 'StrongPassword' --docker
```

把输出的 `TINYAUTH_AUTH_USERS=...` 写入 `.env`。如需把 OAuth 身份关联到已有本站账号，可同时为该 Tinyauth 用户指定与本站账号一致的已验证邮箱：

```env
TINYAUTH_AUTH_USERATTRIBUTES_YOURUSER_NAME=管理员
TINYAUTH_AUTH_USERATTRIBUTES_YOURUSER_EMAIL=admin@example.com
```

邮箱大小写不敏感，但必须与本站账号 `users.email` 相同，并且 `email_verified_at` 已设置。

### 3.2 上游 OAuth（GitHub / Google 等）

账号密码方式之外，Tinyauth 可配置外部 OAuth。以 GitHub OAuth App 为例：

1. 在 GitHub 创建 OAuth App，Authorization callback URL 填  
   `https://auth.alistnas.top/api/oauth/callback/github`
2. 在 `/opt/tinyauth/.env` 中增加：

```env
TINYAUTH_OAUTH_PROVIDERS_GITHUB_CLIENTID=...
TINYAUTH_OAUTH_PROVIDERS_GITHUB_CLIENTSECRET=...
```

Google 使用 `TINYAUTH_OAUTH_PROVIDERS_GOOGLE_*`，回调地址为  
`https://auth.alistnas.top/api/oauth/callback/google`。其他遵循 OIDC 的服务可按 Tinyauth 文档配置 `AUTHURL` / `TOKENURL` / `USERINFOURL`。

建议用 `TINYAUTH_OAUTH_WHITELIST` 限制允许登录的邮箱域名。例如：

```env
TINYAUTH_OAUTH_WHITELIST=example.com,example.org
```

配置后 `docker compose up -d --force-recreate` 生效。

## 4. 过渡期：把游戏用户镜像到 Tinyauth

过渡期保留游戏密码登录，同时把所有正式游戏用户复制到 Tinyauth 本地账号，让用户可以用同一套用户名和密码走通行证登录。

当前生产使用 `/opt/tinyauth/data/users.txt`（`TINYAUTH_AUTH_USERSFILE=/data/users.txt`），每行一个 `username:bcrypt_hash`。该文件由同步脚本生成，不要手工编辑：

```bash
/opt/tinyauth/sync-game-users.py
```

仓库中的脚本副本位于 `deploy/sync-tinyauth-users.py`。

脚本只处理 `is_guest=false AND status='active'` 的用户，不镜像访客。完成两件事：

1. 把游戏数据库里的 bcrypt 密码哈希写入 `users.txt`；
2. 按 Tinyauth 的 `sub` 规则 `uuid5(NAMESPACE_URL, "<username>:<client_id>")` 预先写入 `oauth_identities`，使该通行证登录直接进入同名游戏账号。

因为身份映射已经预置，游戏用户不需要额外绑定邮箱才能用通行证登录。游戏密码登录仍走原来的 `/api/auth/login`，两条路径互不影响。Tinyauth 只在启动时读取 users 文件；文件变化时脚本会重建 Tinyauth 容器。会话保存在 PostgreSQL，重建不会丢会话，但正在进行的授权流程可能失败重试。

注意：

- 新用户注册、游戏内重置密码、禁用/启用账号后，需要重新运行同步脚本，Tinyauth 才会使用最新密码和用户状态；游戏密码登录立即生效。
- `oauthadmin` 是单独保留的 Tinyauth 管理账号，通过 `TINYAUTH_AUTH_USERS` 加载，不在 `users.txt` 中；它也会关联到游戏里的 `admin`。
- Tinyauth v5.2.0 没有 Web 管理后台，也没有管理员角色。所谓“管理”就是维护 `.env`、`users.txt` 和 OIDC 客户端；如果需要可视化增删用户或密码自助修改，需要另外部署 Pocket ID 或用户管理 sidecar。
- Tinyauth v5.2.0 也没有本地用户自助注册页面。新增本地账号目前通过同步脚本写入 `users.txt`；如果要做网页自助注册，需要接入 GitHub/Google 等上游 OAuth，或另外部署支持注册的身份源。

## 5. 安全要点

- 游戏端使用授权码 + PKCE（S256）+ state + OIDC nonce；state 存放在 HMAC 签名、HttpOnly、SameSite=Lax 的 Cookie 中。
- 只接受配置的 `OAUTH_ISSUER` 签发、且 `aud` 等于本站 Client ID 的 ID Token。
- 不自动信任 OAuth 传来的头像 URL；头像仍只能由本站上传。
- 不要在没有 TLS 的域名上暴露 Tinyauth，也不要把 Client Secret 提交到仓库。
- 日志只记录用户 ID 和是否新建/关联，不记录授权码、ID Token、密码或 Client Secret。
