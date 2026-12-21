# 压测工具

`cmd/loadtest` 是一个混合 REST API 与 WebSocket 的轻量压测工具，用于验证练习接口、房间生命周期、WebSocket 消息和答题链路。

## 远端豁免配置

压测前在服务端 `.env` 中设置： 

```env
LOADTEST_EXEMPT_IPS=127.0.0.1,::1,203.0.113.10
LOADTEST_EXEMPT_ACCOUNTS=guest_*,lt_*
```

- `LOADTEST_EXEMPT_IPS` 支持单个 IP 或 CIDR，例如 `192.168.1.0/24`。
- `LOADTEST_EXEMPT_ACCOUNTS` 支持账号 ID、用户名，以及以 `*` 结尾的用户名前缀，例如 `lt_*`。
- 命中排除列表的 IP/账号会跳过路由限流、`AntiScript` 自动封禁、WebSocket 消息频率限制、房间答题速度异常检测，以及每小时对局数量限制。
- 这个排除列表只应压测期间开启，压测结束后建议移除；不要长期把大范围公网 IP 或宽泛的账号前缀留在生产环境。
- 访客账号会自动创建，通常可用 `LOADTEST_EXEMPT_ACCOUNTS=guest_*` 或在 `.env` 中为压测机器的实际出口 IP 设置豁免。

配置后重启服务，并确认 `/api/config`、`/metrics` 等接口仍正常。

## 运行

```bash
# 所有用户走 REST 练习（创建访客 → 开始练习 → 逐题作答）
go run ./cmd/loadtest \
  -url http://127.0.0.1:8080 \
  -mode api \
  -users 8 \
  -duration 30s

# 每 2 个用户组成一个 WebSocket 房间，完整跑创建房间、加入、准备、开始、答题
go run ./cmd/loadtest \
  -url http://127.0.0.1:8080 \
  -mode ws \
  -users 8 \
  -duration 40s

# 一半用户 REST 练习，一半用户 WebSocket 房间
go run ./cmd/loadtest \
  -url https://game.alistnas.top \
  -mode mixed \
  -users 8 \
  -duration 30s \
  -progress 5s
```

先针对测试机/低并发运行，再逐步增加 `-users` 和 `-duration`。

## 参数

| 参数 | 默认值 | 说明 |
| --- | --- | --- |
| `-url` | `http://127.0.0.1:8080` | 服务地址，支持 https |
| `-mode` | `mixed` | `api` / `ws` / `mixed` |
| `-users` | `8` | 并发虚拟用户数；`ws` 需要偶数，`mixed` 至少 4 |
| `-duration` | `30s` | 压测持续时间 |
| `-ramp` | `0` | 启动爬坡时间，例如 `5s` |
| `-subject` | `math` | 题目学科 |
| `-max-level` | `2` | 学段，1=初中，2=高中 |
| `-rounds` | `3` | 练习/房间题目数 |
| `-seconds` | `8` | WebSocket 房间每题秒数，8-60 |
| `-timeout` | `10s` | 单次 HTTP 请求/WS 等待超时 |
| `-accounts` | 空 | 使用已有账号：每行 `username:password`；默认自动创建访客 |
| `-insecure` | `false` | 跳过 TLS 校验，仅测试环境使用 |
| `-json` | `false` | 输出 JSON 结果 |
| `-progress` | `5s` | 进度输出间隔，`0` 关闭 |
| `-fail-on-error` | `false` | 任意 HTTP/WS 错误时返回非 0 |

## 使用已有账号

默认会为每个虚拟用户创建临时访客。如果需要压测正式账号，可以准备账号文件：

```text
lt_01:password-1
lt_02:password-2
...
```

然后：

```bash
go run ./cmd/loadtest -url https://game.alistnas.top -mode mixed -users 8 \
  -accounts ./loadtest-accounts.txt
```

账号文件中的数量不能少于 `-users`。`ws`/`mixed` 模式里每两个账号会组成一个房间；请确保这些账号已在 `LOADTEST_EXEMPT_ACCOUNTS` 中豁免，例如使用 `lt_*`。

## 输出

结束时输出：

- HTTP 请求总数、错误数、RPS、状态码分布
- HTTP 平均/P50/P95/P99 延迟
- 各接口请求数、错误数、P95
- WebSocket 连接数、连接错误、消息数、答题数、开局/完局数、错误数

压测工具不会打印密码或 token。
