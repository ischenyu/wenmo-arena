# 后端模块边界

`cmd/server` 只负责启动与优雅关闭；`internal/server` 是唯一的组装层。
业务模块位于 `internal/modules/<feature>/`，模块之间**不互相 import**。

| 模块 | 路由前缀 | 职责 |
| --- | --- | --- |
| `account` | `/api/auth`、`/api/users` | 登录、访客、邮箱、密码、资料、头像 |
| `catalog` | `/api/subjects`、`/api/books`、`/api/works` | 公开题库 |
| `practice` | `/api/practice` | 单人练习 |
| `duel` | `/api/face-to-face` | 面对面 PK |
| `admin` | `/api/admin` | 后台管理 |
| `system` | `/api/health`、`/api/config`、`/api/leaderboard` | 运行信息 |
| `realtime` | `/ws` | 房间、WebSocket、语音 |

共享依赖通过 `httpx.Deps` 注入：

```go
type Deps struct {
    Config  *config.Config
    Store   *store.Store
    Auth    *auth.Service
    Mail    *mailer.Mailer
    Geo     *iploc.Service
    OnlineCount func() int
}
```

新增模块的步骤：

1. 创建 `internal/modules/<name>/handler.go`，定义 `Handler` 和 `Register`；
2. 路由内使用 `deps.RequireAuth()` / `deps.RequireAdmin()` / `deps.RateLimit()`；
3. 在 `internal/server/server.go` 中注册；
4. 在 `internal/server/server_test.go` 增加至少一条路由断言。

跨模块共享的题目选择/判分规则放 `internal/modes`，不要复制到
`practice` 和 `duel`。
