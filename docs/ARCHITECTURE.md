# 架构设计

## 1. 总览

语文大比拼采用单进程、双协议、分层架构：

- **HTTP/REST**：登录注册、题库、排行榜、历史、管理后台。
- **WebSocket**：大厅房间列表、房间生命周期、对局状态机、聊天、语音信令、PCM 中转。
- **PostgreSQL**：用户、题库、对局结果与逐题作答。
- **浏览器 WebRTC**：语音优先 P2P Mesh；失败后回落到 WebSocket 中转。

```text
web/src/features ──> components + composables ──> api/* + stores + lib/socket
                                                             │
                                               ┌─────────────┴─────────────┐
                                               ▼                           ▼
                                      internal/server              WebSocket Hub
                                               │                  modules/realtime
                                  ┌────────────┼────────────┐
                                  ▼            ▼            ▼
                              account      catalog      practice/duel/admin/system
                                  └────────────┴────────────┘
                                               ▼
                                          store.Store
                                               │
                                          GORM / PostgreSQL
                                               │
                                          PostgreSQL
```

## 2. 后端模块

| 包 | 职责 |
| --- | --- |
| `internal/server` | 组装层：创建依赖、注册模块、挂载静态资源；不含业务处理器 |
| `internal/httpx` | 共享 HTTP 内核：鉴权中间件、限流、安全头、统一响应、参数解析 |
| `internal/modules/account` | 注册登录、访客、邮箱验证、密码重置、资料、头像、公开主页 |
| `internal/modules/catalog` | 学科、分级、作品、公开题目 |
| `internal/modules/practice` | 单人练习会话与判分 |
| `internal/modules/duel` | 面对面 PK 的创建、作答、状态与结算 |
| `internal/modules/clientlog` | 客户端错误日志上报接收与校验 |
| `internal/modules/admin` | 后台作品/题目/用户/公告/安全事件/客户端错误日志 |
| `internal/modules/system` | 健康检查、公开配置、排行榜、公告 |
| `internal/modules/realtime` | Hub、Client、Room、游戏状态机、语音信令与中转 |
| `internal/modules/duel` / `practice` | 面对面 PK 与单人练习 HTTP 流程 |
| `internal/modes` | 练习/对战共享的抽题条件、题目视图与判分规则 |
| `internal/gameplay` | 练习/面对面业务服务、极限模式、REST 与 WS 共用逻辑 |
| `internal/metrics` | Prometheus 注册、HTTP/WS 指标、行为统计导出 |
| `internal/config` | 读取 `.env` / 环境变量，校验关键配置 |
| `internal/auth` | bcrypt、JWT 访问令牌、短时 WS 票据、字段校验 |
| `internal/store` | GORM 连接、迁移执行器、用户/题库/对局/行为数据访问 |
| `internal/models` | 领域 DTO 与分页结构 |
| `migrations` | `embed.FS` 内嵌 SQL 迁移 |
| `internal/webui` | `go:embed` 内嵌前端构建产物；`SERVE_WEB=false` 时可不用 |

模块之间不互相 import；共享能力只通过 `httpx.Deps`、`store.Store`、`models`、
`modes` 和 `auth` 注入。`internal/server` 是唯一允许同时 import 所有模块的地方。

### 2.1 启动顺序

1. `config.Load()`：加载 `.env`，校验 `DATABASE_URL`、JWT 密钥。
2. `store.New()`：通过 GORM 建立 PostgreSQL 连接池并 Ping。
3. `store.Migrate()`：获取 advisory lock，按文件名执行未应用迁移。
4. `SeedAdmin()`：管理员不存在时创建，不覆盖已有密码。
5. 构建 `auth.Service`、`realtime.Hub`、`server.Server`，由 server 注册各业务模块。
6. 启动 HTTP 服务与 Hub 后台清理协程。
7. 收到 SIGINT/SIGTERM 后先关闭 WebSocket 客户端，再 HTTP 优雅关闭。

迁移执行器使用 PostgreSQL 会话级 `pg_advisory_lock`，可支持多实例同时启动而不会重复执行迁移。迁移文件在事务中通过 `PgConn().Exec(...).ReadAll()` 以简单协议执行，支持一个文件内多条 SQL。

### 2.2 访客身份

- 未登录访问时，前端自动调用 `POST /api/auth/guest` 创建临时访客，JWT 存在 `sessionStorage`。
- 访客是 `users.is_guest=true` 的临时行，可正常取得 WS 票据、创建/加入房间、练习和面对面 PK。
- 访客不计入排行榜、管理后台用户列表和注册玩家数；房间对局不写 `matches`，练习与面对面结束后清理。
- 访客记录 24 小时后由下次访客创建时的清理任务删除。

## 3. WebSocket 生命周期

### 3.1 鉴权

1. 前端携带 Bearer Token 调用 `POST /api/auth/ws-ticket`。
2. 服务端签发 `purpose=ws`、90 秒有效的 JWT 票据。
3. 前端连接 `wss://host/ws?ticket=...`。
4. 服务端验证票据、用户状态，再升级连接。
5. 票据只用于建立连接，连接建立后不再参与鉴权。

不使用长期 JWT 作为 WS URL 参数，避免令牌进入代理日志；HTTP 请求日志对查询串统一省略。

### 3.2 连接对象

每个登录用户最多保留一个活跃连接：

```text
Client
├── User
├── conn *websocket.Conn
├── send chan outbound        (256)
├── roomCode (RWMutex)
└── 限流窗口 (消息 / 聊天 / 语音)
```

- `ReadPump`：文本 JSON 分发；二进制帧进入语音中转；更新 pong deadline。
- `WritePump`：单写协程，保证 Gorilla WebSocket 的“单写者”约束；25 秒 Ping。
- 同一账号新连接会关闭旧连接；旧连接的断开回调通过指针比较避免误删新连接映射。
- 客户端发送缓冲区满时：文本消息断开连接，语音帧直接丢弃。

### 3.3 重连

- 断开时保留 `userRoom` 映射与房间内玩家对象，标记 `online=false`。
- 同一账号重连后，`register` 查找 `userRoom`，调用 `room.attach`：
  - 恢复连接指针与在线状态；
  - 下发完整 `room_state`（含当前题、剩余时间、我的答案、分数）；
  - 广播语音名单。
- 等待中的房间若全员离线超过 10 分钟，后台清理协程删除。

## 4. 房间与对局

### 4.1 房间状态

```text
waiting ──start──> playing ──game over──> waiting
   │
   └──leave / empty / all offline──> destroyed
```

房间数据：

```text
Room
├── code, hostID, status
├── cfg {maxPlayers, rounds, secondsPerQuestion, workIds, qtypes, difficulty}
├── players []*Player
└── game *gameState
```

`Room.mu` 保护全部可变状态。广播时先在锁内构建针对每位玩家的视图，再释放锁并发送，避免网络 IO 持锁。

### 4.2 对局状态机

```text
question ──(全员作答 | 计时结束)──> reveal ──(5s)──> question / finished
```

- 每题 `beginQuestionLocked` 递增 `Generation`，并注册 `time.AfterFunc`。
- 任何超时回调、提前揭晓回调、下一题回调都会校验 `Generation`，防止旧定时器污染新题目。
- 全员提交后延迟 650ms 揭晓，留出反馈时间。
- 掉线玩家不会暂停计时；其未作答题在揭晓时记 0 分。
- 最后一道题揭晓后进入结算，异步持久化，不阻塞广播。

### 4.3 选项洗牌与答案安全

- 公共题库 API 不返回 `answer_index` / `answer_text` / `explanation`。
- 对局开始时，每道选择题生成 `[4]string` 显示选项和 `CorrectIndex`，洗牌只存在于本局内存。
- `GameView` 在 `question` 阶段仅包含题目、选项、截止时间；`RevealView` 才包含正确答案与解析。
- 输入题在服务端执行标准化比对：大小写、空格、中英文标点被忽略；`answer_accept` 支持多答案。

### 4.4 计分

```text
points = 100 + speed + difficulty*10 + streak
speed  = round(45 * (duration - elapsed) / duration)
streak = min(previousStreak, 4) * 10
```

- 仅正确时累加，错误归零。
- 排序：分数 → 正确数 → 累计作答耗时 → 入房时间。
- 结算后写 `matches` / `match_players` / `match_answers`，并更新用户累计积分、局数、胜局。

## 5. 单人练习与面对面 PK

这两种模式不依赖 WebSocket，使用普通 HTTP + PostgreSQL 会话，因而可以在 Vercel Serverless 环境运行。

### 5.1 单人练习

- `POST /api/practice` 随机抽题并写入 `practice_sessions`。
- 前端一次拿到不含答案的题目列表。
- 每次提交由服务端判分，答案状态写入 JSONB，完成一题再展示解析。
- 不计入排行榜，适合碎片化练习。

### 5.2 面对面 PK（左右分屏、同时答题）

- 默认使用本地访客对战：玩家一只需当前访客身份，玩家二输入昵称后由服务端创建临时访客。
- 正式账号可选择账号对战：对手用户名 + 密码只做一次 bcrypt 校验，不保存密码。
- 题目交替分配给两位玩家，左右两侧各显示自己的当前题目，互不等待。
- 提交时由 PostgreSQL `SELECT ... FOR UPDATE` 锁住整局，验证当前玩家、题号和是否重复，然后追加答案；并发提交也安全。
- 每侧答完自动出现下一题，全部答完后计算排名。
- 双方都是正式账号时写入 `matches` / `match_players` / `match_answers`；任一方是访客则不写排行榜，并在结束后清理本局。

### 5.3 Vercel 实时能力

Vercel Functions 支持 WebSocket，`/api/config` 在 Vercel 环境返回 `realtimeEnabled=true`，在线房间、语音信令、P2P 语音和服务器中转均保持开放。

连接固定在一个 Function 实例上，并会在 Function 达到最大时长后关闭；前端自动重连，普通对局通常可在时限内完成。需要长时间房间或严格的多实例状态共享时，使用「Vercel 静态前端 + 独立 Go 服务」。

参见 [VERCEL.md](VERCEL.md)。

## 6. 语音架构

### 6.1 P2P Mesh

```text
A ──────── offer/answer/ice (WebSocket 信令) ──────── B
A ─────────────── RTP/Opus (WebRTC DTLS-SRTP) ──────> B
```

- 发起规则：`myUserId < peerUserId` 的一方创建 offer，避免 glare。
- 每位玩家与房间内其他语音玩家建立独立的 `RTCPeerConnection`。
- 服务端只转发 `voice_signal`，不接触 P2P 的音频；SDP 长度限制 16 KB。
- 连接状态 `connected` 后显示“P2P 直连 n/n”。

### 6.2 PCM 服务器中转

- 客户端使用 16 kHz 单声道 `AudioContext` + AudioWorklet，每 20ms 产生 320 个 Int16 样本。
- Go 服务端只校验帧头、改写 sender slot、向同房间开启语音的玩家广播。
- 接收端按 16 kHz AudioBuffer 调度播放，带 60ms 抖动缓冲。
- 帧头 10 字节，保证 PCM 起始偏移为偶数，可直接构造 `Int16Array`。

完整细节见 [VOICE.md](VOICE.md)。

## 7. 前端架构

### 7.1 状态

| Store | 职责 |
| --- | --- |
| `auth` | Token、用户、登录注册、初始化与缓存 |
| `room` | 房间快照、聊天、房间列表、揭晓、结算、WebSocket 事件绑定 |
| `voice` | 麦克风、WebRTC Peer、AudioWorklet、中转播放、音量 |
| `ui` | Toast |

页面按业务放在 `src/features/<feature>/`，每个功能包含：

```text
features/
├── room/
│   ├── RoomView.vue              # 只保留模板与组件装配
│   ├── composables/useRoom.ts    # 状态、生命周期、事件
│   └── components/               # 该功能专属组件
├── face/
├── practice/
├── profile/
├── admin/
└── ...
```

通用组件按职责分在 `components/common|layout|user|game|voice|media|notices`。
HTTP 客户端拆为 `src/api/client.ts` 与 `auth|catalog|practice|duel|admin` 模块；
类型按领域拆在 `src/types/*`。`src/config/server.ts` 统一解析
`VITE_SERVER_URL` / `VITE_API_BASE` / `VITE_WS_URL`，并给 `/uploads`、`/audio`
加上后端源地址，因此前端可以独立部署。

`lib/socket.ts` 负责单例 WebSocket、票据获取、指数退避重连、心跳、延迟与时钟偏移。

### 7.2 时钟

服务端所有截止时间以 Unix 毫秒下发。前端根据 `connected` / `pong` 计算 `serverTime = Date.now() + clockOffset`，倒计时不受本地系统时间偏差影响。

### 7.3 页面

- `/login`：登录/注册
- `/`：大厅、快速匹配、创建房间、房间列表、排行榜、题库推荐
- `/room/:code`：等待、答题、揭晓、语音、聊天、结算
- `/library`：题库浏览与题目预览（不含答案）
- `/leaderboard`：排行榜
- `/profile`：个人资料、战绩、成就、偏好
- `/admin`：概览、作品、题目、用户

## 8. 并发与锁顺序

- `Hub.mu`：clients、rooms、userRoom 映射。
- `Room.mu`：房间与对局状态。
- 房间代码不反向调用 Hub 的加锁方法：通常先由 Hub 定位房间、释放 Hub 锁，再调用房间方法。
- 广播路径会获取 `Room.mu` 构建快照，然后释放锁再进入客户端发送缓冲，网络写入由每个连接的 WritePump 串行执行。
- 定时器回调永远重新获取锁并校验状态代际。

## 9. 错误处理与降级

| 场景 | 行为 |
| --- | --- |
| 数据库不可用 | 启动失败；健康检查 503 |
| Redis 不可用 | 不依赖 Redis，无影响 |
| WebSocket 断开 | 前端指数退避重连并 `sync`；服务端保留房间与玩家状态 |
| P2P 失败 | 9 秒后自动切换 PCM 中转 |
| 中转不可用 | 语音停止并提示，不影响答题 |
| 题目不足 | 开始返回明确错误，不扣任何状态 |
| 房间全员离线 | 10 分钟后清理 |
| 管理端删作品 | 级联删除题目，二次确认 |

## 10. 可扩展点

- 将 Redis 接入房间登记、横向多实例路由与分布式锁；
- 以 Opus + SFU（如 LiveKit / ion-sfu）替换 PCM 中转；
- 增加 OAuth 第三方登录；
- 增加赛季、ELO、题目正确率统计与错题本；
- 以对象存储承载头像与题目图片，替换 URL 字段；
- 把进程内限流迁移到 Redis。

## 11. 数据层与行为分析

- `internal/store` 通过 GORM 建立 PostgreSQL 连接池，迁移用 GORM 事务与
  `pg_advisory_xact_lock`；复杂查询仍使用 GORM Raw/Exec，新功能可直接使用 `DB`。
- `activity_events` 记录玩家行为，后台统计 API 读取聚合结果；Prometheus 自定义
  collector 也在抓取时读取该表，因此无需额外埋点进程。
- `/metrics` 需要 `METRICS_API_KEY`，支持 `X-API-Key` 与 Bearer；指标包括 HTTP、
  WebSocket、数据库规模、在线数、行为类型/模式、作答正确率与积分。

## 12. 练习/面对面 WebSocket 与极限模式

- `mode_request`/`mode_result` 复用现有已鉴权 `/ws`，用 `requestId` 关联请求，避免
  每题新建 HTTP 连接。服务端 `gameplay.Service` 同时供 REST 与 WS 调用。
- 极限模式由服务端保存 `mode`、`duration_seconds`、`ends_at`、题目过滤配置：
  - 单人：每答一题在 `practice_sessions.question_ids` 追加下一题；
  - 面对面：在 `FOR UPDATE` 事务内用 `PickQuestionsTx` 追加下一题并重新计时；
  - 房间：以总截止时间约束题池，时间到期后结算，不再受固定轮数限制。
- 超时后由服务端统一结算；WS 响应和页面只负责展示。
- 前端练习/面对面优先用 `socket.request()`，实时连接不可用时才回退原有 REST。

## 13. 客户端错误日志

Android 客户端通过 `Thread.UncaughtExceptionHandler` 捕获未处理异常，生成脱敏后的错误报告（设备型号、系统版本、应用版本、错误堆栈与少量上下文），先写入应用私有目录的待上传队列，再尝试直传 `POST /api/client-logs`；若进程退出前未上传成功，下次启动时由 `ErrorReporter.flushAsync()` 通过 Retrofit 补传。

- 上报默认开启，首次启动会向用户说明，可在「设置 → 隐私与反馈 → 错误日志上报」关闭；关闭时清空本地队列。
- 上报内容会过滤 Bearer Token、JWT 与常见的 `password/token/secret` 字段值。
- 服务端不需要登录即可接收，携带 Token 时自动关联 `users.id`；单条 64 KB 上限、30 次 / 分钟 / IP 限流。
- 数据落库 `client_error_logs`，管理后台 `/admin/logs` 支持筛选、查看堆栈详情与删除。

详细说明见 [CLIENT_ERRORS.md](CLIENT_ERRORS.md)。
