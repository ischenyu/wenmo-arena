# HTTP API

基础路径：`/api`。除健康检查、公开题库、登录注册外，均需：

```http
Authorization: Bearer <access-token>
Content-Type: application/json
```

错误响应统一为：

```json
{ "error": "人类可读的中文错误信息" }
```

分页响应：

```json
{
  "items": [],
  "total": 26426,
  "page": 1,
  "pageSize": 20
}
```

## 1. 公共

### GET `/api/health`

```json
{ "status": "ok", "database": "up", "online": 12 }
```

数据库异常时返回 503。

### GET `/api/meta`

```json
{
  "works": 585,
  "questions": 26426,
  "players": 12,
  "matches": 345,
  "online": 3
}
```

### GET `/api/subjects`

返回启用的科目及其级别定义。语文没有分级；英语返回 7 个等级，`rank` 越大级别越高。

```json
{
  "items": [
    { "code": "chinese", "name": "语文", "description": "古诗文、阅读与语文知识", "icon": "语", "levels": [] },
    {
      "code": "english",
      "name": "英语",
      "description": "分级词汇，选择正确的词义",
      "icon": "En",
      "levels": [
        { "rank": 1, "name": "初中", "description": "初中核心词汇，适合入门" },
        { "rank": 2, "name": "高中", "description": "高中词汇，包含初中" }
      ]
    }
  ]
}
```

### GET `/api/config`

应用名称、人数/题量默认值、STUN 列表、音乐地址、服务端时间，以及 `realtimeEnabled`（是否启用在线房间/WS/语音）和 `deployment`（`selfhosted` / `vercel`）。

响应还包含 `version`、`buildVersion`、`gitCommit`、`gitCommitShort`、`gitCommitDate`、`releases`（由构建时 Git 历史生成的更新记录）与 `buildId`（前端 `index.html` 构建标识）。前端用 `gitCommitShort` 显示当前构建版本，并在首次看到新提交时弹出功能更新；`buildId` 仍用于静态资源版本刷新。该接口返回 `Cache-Control: no-store`。

另有 `oauthEnabled` 与 `oauthProviderName`：前者表示 OAuth/OIDC 是否配置完整，后者是登录页按钮上的提供方名称。

### GET `/api/users/:id`

公开玩家主页，只返回非访客、状态正常的玩家。响应包含昵称、头像、IP 属地、积分、对局数、胜局、加入时间，以及最近 10 场公开对局；不返回邮箱、封禁原因或原始 IP。

```json
{
  "user": {
    "id": 513,
    "username": "baba",
    "nickname": "老叟戏顽童",
    "avatar": "",
    "background": "",
    "totalScore": 7424,
    "gamesPlayed": 4,
    "wins": 3,
    "createdAt": "2026-12-07T23:14:21.789695+08:00"
  },
  "history": []
}
```

### GET `/api/announcements`

返回当前生效公告（置顶优先，最多 10 条）。

```json
{ "items": [{ "id": 1, "title": "欢迎", "content": "…", "active": true, "pinned": true }] }
```

### POST `/api/client-logs`

客户端崩溃/错误日志上报。无需登录即可上报；携带 `Authorization` 时会关联当前账号（`userId`）。未登录上报仍会保存设备标识与错误堆栈。

- 请求体上限 64 KB，单 IP 限流 **30 次 / 分钟**
- `message` 与 `stackTrace` 至少填写一项
- `level` 可选 `fatal` / `error` / `warn` / `info`，默认 `error`
- `stackTrace` 最长 20000 字符，`message` 最长 1000 字符，`context` 最大 8 KB（超出时服务端只保存截断标记）
- `occurredAt` 为 RFC 3339 时间；未提供或晚于服务端当前时间时按服务端时间记录

```json
{
  "deviceId": "6f1e7c2a-8c5e-4a61-9f8f-2d7f7c1a9b3e",
  "platform": "android",
  "appVersion": "0.9.0",
  "osVersion": "Android 15 (API 35)",
  "deviceModel": "Xiaomi 23127PN0CC",
  "level": "fatal",
  "kind": "exception",
  "message": "java.lang.IllegalStateException: boom",
  "stackTrace": "java.lang.IllegalStateException: boom\n\tat top.wenmo.arena...",
  "context": { "locale": "zh-CN", "sdkInt": "35", "debug": "false", "thread": "main" },
  "occurredAt": "2027-01-02T12:00:00.000Z"
}
```

响应 `201`：

```json
{ "id": 42 }
```

校验失败返回 `400`，超出频率限制返回 `429`。管理端查看方式见下文「客户端错误日志」。

### 静态资源缓存

`/assets/*` 为带内容哈希的构建产物，返回 `Cache-Control: public, max-age=31536000, immutable`；`/audio/*` 缓存 1 天；`/uploads/*` 缓存 30 天。`index.html` 与 SPA fallback 始终 `no-cache`，确保部署后能发现新的 `buildId` 并自动刷新。

### GET `/api/books?subject=&maxLevel=`

按科目/最高级别返回分册汇总。

```json
{
  "items": [
    { "book": "必修上册", "workCount": 19, "questionCount": 612 }
  ]
}
```

### GET `/api/works`

查询参数：`page`、`pageSize`（1–100）、`search`、`subject`、`maxLevel`、`book`、`unit`。仅返回已发布作品。`maxLevel` 使用 `level_rank <= maxLevel`，高级别自动包含低级别。

### GET `/api/works/:id`

公开作品详情；未发布返回 404。

### GET `/api/works/:id/questions`

查询参数：`page`、`pageSize`（1–100）。

返回题目 **不含** `answerIndex`、`answerText`、`explanation`：

```json
{
  "work": { "id": 1, "title": "《临安春雨初霁》" },
  "items": [
    {
      "id": 1,
      "workId": 1,
      "workTitle": "《临安春雨初霁》",
      "qtype": "实词",
      "question": "……“世味”的意思是",
      "options": ["……", "……", "……", "……"],
      "figure": "<svg ...>...</svg>",
      "optionFigures": ["", "", "", ""],
      "hideChoiceText": false,
      "mode": "choice",
      "difficulty": 2,
      "status": "published"
    }
  ],
  "total": 16,
  "page": 1,
  "pageSize": 20
}
```

输入题的 `options` 为四个空串，`mode` 为 `input`。`figure` 为可选的题干内联 SVG；
`optionFigures` 为可选的 A-D 选项 SVG；`hideChoiceText=true` 时前端只显示选项图形。
图形以 `data:image/svg+xml` 图片方式渲染，不直接插入 HTML。

### GET `/api/question-types?subject=`

按科目返回题型；英语包含 `英语词汇` 与通用题型，数学/物理/化学/生物返回
`选择题`、`填空题`、`简答题`、`自评题` 中的实际组合。

```json
{ "items": ["实词", "名句默写", "特殊句式"] }
```

### GET `/api/leaderboard?limit=20`

limit 1–100。只统计至少完成 5 局有效对局且状态正常的正式账号。主排序字段为综合分：
`rankingScore = round(totalScore × winRate)`（`winRate = wins / gamesPlayed`），同时用准确率、净胜分等作为次级排序和审计字段。准确率 = `correctCount / (correctCount + wrongCount)`。

```json
{
  "items": [
    {
      "rank": 1,
      "userId": 3,
      "nickname": "江左梅郎",
      "username": "meilang",
      "avatar": "",
      "ipLocation": "江苏",
      "totalScore": 2780,
      "gamesPlayed": 13,
      "wins": 7,
      "winRate": 53,
      "correctCount": 91,
      "wrongCount": 11,
      "accuracy": 89,
      "netScore": 80,
      "rankingScore": 1473
    }
  ]
}
```

## 2. 认证

### POST `/api/auth/register`

```json
{ "username": "wenyou_01", "password": "Passw0rd!", "nickname": "玩家" }
```

- 用户名：3–24 位字母、数字、下划线，统一小写存储
- 密码：8–72 字符
- 昵称：2–24 字符

若配置了 Casdoor 同步，注册成功后会把用户的 bcrypt 密码哈希加入后台同步队列，自动在 Casdoor 创建对应账号和通行证身份映射；同步失败不会阻塞游戏注册，会由后台任务重试。

成功 `201`：

```json
{
  "token": "eyJ...",
  "expiresAt": "2026-12-13T06:27:02Z",
  "user": { "id": 2, "username": "wenyou_01", "nickname": "玩家", "role": "player" }
}
```

### POST `/api/auth/guest`

无需登录，创建临时访客身份。前端默认调用；访客 24 小时后清理，不计入排行榜。

```json
{ "nickname": "访客A1B2" }
```

返回 `201`，结构同登录，附 `"guest": true`。

### PATCH `/api/auth/email`

登录用户绑定邮箱（需当前密码）：

```json
{ "email": "me@example.com", "password": "Passw0rd!" }
```

邮箱唯一，可用于找回密码。访客不可绑定。

### POST `/api/auth/forgot-password`

```json
{ "email": "me@example.com" }
```

无论邮箱是否存在都返回相同提示。配置 SMTP 后发送 30 分钟一次性链接；未配置时链接写入服务端日志。

### POST `/api/auth/reset-password`

```json
{ "token": "邮件中的一次性 token", "password": "NewPassw0rd!" }
```

重置成功后，如启用 Casdoor 同步，会把新密码哈希加入后台同步队列，确保游戏密码和通行证密码一致。

### POST `/api/auth/login`

```json
{ "username": "wenyou_01", "password": "Passw0rd!" }
```

成功 200，结构同上。

### GET `/api/auth/oauth/start?redirect=/`

发起 OIDC 登录。成功时 `302` 跳转到外部身份提供方（当前为 Casdoor），并设置短时、HttpOnly、SameSite=Lax 的 state Cookie。`redirect` 只接受本站相对路径，非法值会回退为 `/`。

未配置 OAuth 时返回登录页错误参数 `oauth_error=unavailable`，不会影响密码登录。

### GET `/api/auth/oauth/callback`

身份提供方回调。校验 state 和 PKCE，兑换并校验 ID Token 后，重定向到前端 `/oauth/callback?code=...`（一次性、约 2 分钟有效的换票码）。该接口不需要客户端直接调用。

失败时重定向到 `/login?oauth_error=...`，可能值包括 `state`、`denied`、`exchange`、`not_linked`、`disabled`。

### POST `/api/auth/oauth/exchange`

用前端回调页拿到的一次性 `code` 换取本站 Token：

```json
{ "code": "一次性换票码" }
```

成功 200：

```json
{
  "token": "eyJ...",
  "expiresAt": "2027-01-02T06:00:00Z",
  "user": { "id": 781, "username": "admin", "nickname": "管理员", "role": "admin" },
  "redirect": "/profile"
}
```

`OAUTH_AUTO_REGISTER=false` 时只允许已通过已验证邮箱关联的本站账号登录，不会自动创建账号。当前线上因注册统一走 Casdoor，设为 `true`；首次 OAuth 登录会自动创建默认 `player` 角色的游戏账号。

### GET `/api/auth/me`

```json
{ "user": { "id": 2, "username": "wenyou_01", "nickname": "玩家", "role": "player", "totalScore": 0 } }
```

### POST `/api/auth/logout`

无状态 JWT，服务端返回 `{"ok":true}`，客户端应清理本地 Token。

### POST `/api/auth/ws-ticket`

返回短时连接票据：

```json
{
  "ticket": "eyJ...",
  "expiresAt": "2026-12-06T06:28:32Z",
  "wsPath": "/ws",
  "now": 1796538422793
}
```

### GET `/api/auth/voice-ice`

```json
{
  "iceServers": [
    { "urls": ["stun:stun.l.google.com:19302"] },
    { "urls": ["turn:turn.example.com:3478"], "username": "u", "credential": "p" }
  ],
  "relayFallback": true
}
```

### PATCH `/api/auth/profile`

```json
{ "nickname": "新昵称" }
```

头像只能通过 `POST /api/auth/avatar` 上传；本接口会忽略客户端传入的 `avatar` 字段。

### GET `/api/auth/history`

最近 30 场：

```json
{
  "items": [
    {
      "id": "01J...",
      "roomCode": "AB12CD",
      "score": 1540,
      "rank": 1,
      "correctCount": 7,
      "questionCount": 8,
      "players": 4,
      "startedAt": "2026-12-06T06:00:00Z",
      "endedAt": "2026-12-06T06:05:00Z"
    }
  ]
}
```

## 3. 单人练习

所有接口需要登录。

### POST `/api/practice`

```json
{
  "rounds": 10,
  "workIds": [],
  "qtypes": [],
  "difficulty": [1, 2]
}
```

返回 `201`：

```json
{
  "sessionId": "uuid",
  "questions": [
    {
      "id": 1,
      "workId": 2,
      "workTitle": "《声声慢》",
      "qtype": "实词",
      "question": "……",
      "options": ["……", "……", "……", "……"],
      "mode": "choice",
      "difficulty": 2
    }
  ],
  "total": 10,
  "startedAt": "2026-12-06T08:00:00Z"
}
```

题目不含答案。练习结果不计入排行榜。

### GET `/api/practice/:sessionId`

恢复练习题目、已答题和当前分数。

### POST `/api/practice/:sessionId/answer`

```json
{ "questionId": 1, "index": 2, "text": "" }
```

输入题：

```json
{ "questionId": 2, "index": null, "text": "长风破浪会有时" }
```

返回：

```json
{
  "correct": true,
  "correctIndex": 2,
  "correctText": "正确答案",
  "selectedText": "我选的答案",
  "points": 120,
  "score": 240,
  "correctCount": 2,
  "answered": 2,
  "total": 10,
  "finished": false,
  "explanation": "解析……"
}
```

同一题重复提交返回 409。练习计分：`100 + 难度 × 10`。

## 4. 面对面 PK

左右双栏、同时答题。两位玩家各自拿到交替分配的题目，互不等待；支持访客直接对战，也支持双方账号对战。

### POST `/api/face-to-face/local`

访客/登录用户作为玩家一，服务端自动创建玩家二访客。

```json
{
  "opponentNickname": "玩家二",
  "rounds": 6,
  "workIds": [],
  "qtypes": [],
  "difficulty": []
}
```

`rounds` 表示**每人**题数，允许 4–10，实际总题数为 `rounds × 2`（题量不足时以实际为准）。返回 `host`、`guest` 两个答题侧及 `guestToken`。

### POST `/api/face-to-face`

已有账号对战，玩家二使用用户名 + 密码验证；双方成绩保存到排行榜。

```json
{
  "opponentUsername": "friend01",
  "opponentPassword": "Passw0rd!",
  "rounds": 6
}
```

### GET `/api/face-to-face/:matchId`

恢复对局状态：

```json
{
  "matchId": "uuid",
  "status": "playing",
  "total": 12,
  "host": {
    "nickname": "玩家一",
    "score": 120,
    "answeredCount": 2,
    "total": 6,
    "finished": false,
    "question": { "id": 1, "question": "……", "options": ["……"] }
  },
  "guest": {
    "nickname": "玩家二",
    "score": 0,
    "answeredCount": 1,
    "total": 6,
    "finished": false,
    "question": { "id": 2, "question": "……", "options": ["……"] }
  }
}
```

### POST `/api/face-to-face/:matchId/answer`

玩家一：

```json
{ "questionId": 1, "index": 1, "text": "" }
```

玩家二额外带 `guestToken`：

```json
{ "guestToken": "...", "questionId": 2, "index": null, "text": "答案" }
```

服务端用行锁处理并发提交，两位玩家可以真正同时作答。`POST /api/practice`、`/api/face-to-face`、`/api/face-to-face/local` 可带 `subject` 与 `maxLevel`；房间配置也包含同名字段。返回最新的 `host` / `guest` 两侧题目、比分，以及本次 `reveal`（正确答案与解析）。

全部题目答完后返回 `status: "finished"` 与 `standings`。访客仍会计入全局对局记录（`matches`），但不会进入排行榜；访客账号清理后对局主记录保留。

### POST `/api/auth/avatar`

登录用户上传头像，`multipart/form-data` 字段名 `avatar`，最大 2MB。支持 JPG/PNG/GIF/WebP，保存到 `UPLOAD_DIR/avatars/`，返回新的 `/uploads/avatars/...` 地址。

### POST `/api/auth/background`

正式账号上传公开主页背景，`multipart/form-data` 字段名 `background`，最大 5MB。支持 JPG/PNG/GIF/WebP，保存到 `UPLOAD_DIR/backgrounds/`。`DELETE /api/auth/background` 清除背景。

### POST `/api/face-to-face/:matchId/ready`

开始当前玩家下一题的计时（供速度分使用）。玩家二需带 `guestToken`。

## 5. 管理端（`role=admin`）

### 公告

- `GET /api/admin/announcements`
- `POST /api/admin/announcements` `{title, content, active, pinned}`
- `PATCH /api/admin/announcements/:id`
- `DELETE /api/admin/announcements/:id`

### 安全事件

`GET /api/admin/security-events` 返回请求频率异常、答题速度异常等自动封禁记录。



### GET `/api/admin/stats`

```json
{ "users": 15, "works": 585, "questions": 26426, "matches": 22, "activeToday": 4 }
```

### 作品

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/works?page=&pageSize=&search=&status=all\|published\|draft` | 作品分页 |
| POST | `/api/admin/works` | 新建 |
| PUT | `/api/admin/works/:id` | 更新 |
| DELETE | `/api/admin/works/:id` | 删除（级联题目） |

新建/更新请求：

```json
{
  "title": "念奴娇·过洞庭",
  "subject": "chinese",
  "levelRank": 2,
  "book": "必修下册",
  "unit": "古诗词诵读",
  "description": "实词 · 情境默写",
  "difficulty": 2,
  "status": "published"
}
```

删除前会由前端二次确认。作品指纹会在标题/册次变化时重算；与既有作品冲突时返回 409。

### 题目

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/questions?page=&pageSize=&search=&workId=&qtype=&status=` | 分页，含答案 |
| POST | `/api/admin/questions` | 新建 |
| PUT | `/api/admin/questions/:id` | 更新 |
| DELETE | `/api/admin/questions/:id` | 删除 |

选择题：

```json
{
  "workId": 1,
  "qtype": "实词",
  "question": "“世味”的意思是",
  "options": ["世态人情", "世间的味道", "人情冷暖", "世道艰辛"],
  "answerIndex": 0,
  "answerText": "世态人情",
  "explanation": "课下注释。",
  "difficulty": 2,
  "status": "published"
}
```

输入题：

```json
{
  "workId": 1,
  "qtype": "情境默写",
  "question": "请补写：____，直挂云帆济沧海。",
  "options": [],
  "answerIndex": null,
  "answerText": "长风破浪会有时",
  "answerAccept": "长风破浪会有时|长风破浪会有时，直挂云帆济沧海",
  "explanation": "……",
  "difficulty": 2,
  "status": "published"
}
```

规则：

- 四个选项全填 → 选择题，`answerIndex` 必须为 0–3；
- 四个选项全空 → 输入题，`answerText` 必填，`answerIndex` 会被忽略；
- 只填部分选项 → 400；
- `answerAccept` 支持换行或 `|` 分隔的多种可接受答案；
- 同一作品下题干重复会返回 409（指纹唯一约束）。

### 用户

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/users?page=&pageSize=&search=` | 用户分页 |
| PATCH | `/api/admin/users/:id` | 修改角色/状态 |

```json
{ "role": "admin", "status": "active" }
```

可选值：`role` 为 `player` / `admin`；`status` 为 `active` / `disabled`。不能修改自己的角色或状态，避免误锁定。

### 客户端错误日志

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/client-logs?page=&pageSize=&search=&level=&platform=&days=` | 分页查询日志（列表不含堆栈）；`days` 取 1–365，省略为全部 |
| GET | `/api/admin/client-logs/:id` | 单条详情，包含完整 `stackTrace` 与 `context` |
| DELETE | `/api/admin/client-logs/:id` | 删除单条日志 |

列表响应：

```json
{
  "items": [
    {
      "id": 42,
      "userId": 513,
      "username": "baba",
      "nickname": "老叟戏顽童",
      "deviceId": "6f1e7c2a-…",
      "platform": "android",
      "appVersion": "0.9.0",
      "osVersion": "Android 15 (API 35)",
      "deviceModel": "Xiaomi 23127PN0CC",
      "level": "fatal",
      "kind": "exception",
      "message": "java.lang.IllegalStateException: boom",
      "context": { "locale": "zh-CN" },
      "ip": "203.0.113.10",
      "ipLocation": "广东",
      "occurredAt": "2027-01-02T12:00:00.000Z",
      "createdAt": "2027-01-02T12:00:01.234Z"
    }
  ],
  "total": 12,
  "last24h": 3,
  "page": 1,
  "pageSize": 20
}
```

详情响应为 `{ "log": { ... } }`，额外包含 `stackTrace`。`search` 会匹配 `message`、`stackTrace`、`deviceModel`、`appVersion`、`deviceId` 与用户昵称。

## 6. 状态码

| 状态码 | 含义 |
| --- | --- |
| 200 / 201 | 成功 |
| 400 | 参数校验失败 |
| 401 | 未登录或 Token 失效 |
| 403 | 权限不足 / 账号停用 |
| 404 | 资源不存在 |
| 409 | 唯一约束冲突（用户名、作品/题目指纹） |
| 429 | 请求过于频繁 |
| 500 | 服务端错误 |
| 503 | 数据库不可用 |

## 7. 限流

- 登录：30 次 / 10 分钟 / IP
- 注册：10 次 / 小时 / IP
- 每用户每小时最多开始 30 局（`GAME_HOURLY_LIMIT` 可配），超限返回 429 / WS `game_limit`
- WS 文本消息：80 条 / 2 秒 / 连接
- 聊天：4 条 / 2 秒 / 连接
- 语音帧：70 帧 / 秒 / 连接，超限丢弃
- 对局参与资格：至少完成 50% 题目（`GAME_MIN_ANSWERED_PERCENT` 可配）才计入 `games_played`、胜场与排行榜
- 客户端错误日志：30 次 / 分钟 / IP

多实例部署时应把进程内限流替换为 Redis 实现。压测时可通过 `LOADTEST_EXEMPT_IPS` / `LOADTEST_EXEMPT_ACCOUNTS` 临时豁免，详见 `LOADTEST.md`。

## 8. 防刷分计分与对局统计

- 选择题每题 4 个选项；答错基础罚分按难度推导为 -65 / -69 / -72（`-ceil(maxCorrect/(N-1))`），快速答错基础罚分翻倍，连续答错额外扣分。
- 答对仍沿用基础分 + 速度加成 + 连对加成；练习仅使用基础分。
- 每题耗时由服务端计算：房间用 `QuestionStart`，面对面用 `question_started_at`，练习新增 `question_started_at`；`match_answers.elapsed_ms` 与练习答案 `elapsedMs` 可查询。
- 同一玩家同一题重复提交只计第一次；重复提交返回 409 / WS 冲突。
- 每次结算写入 `match_players`：`wrong_count`、`avg_elapsed_ms`、`fast_wrong_count`、`eligible`；练习写入 `practice_sessions` 同名字段。
- 异常账号检测：最近 10 局准确率在 15%-35%，且平均耗时 < T_fast（默认 20 秒题的 1/3）或快速错误/错题 > 0.6，只记录 `user_risk_flags`，由管理员人工审核。

## 9. 极限模式

练习、面对面和房间均支持 `mode=extreme` + `durationMinutes`（1-10 分钟）：

- `POST /api/practice` / `POST /api/face-to-face` / `POST /api/face-to-face/local`：
  `mode=extreme` 时忽略固定题量，返回 `durationSeconds`、`endsAt`，练习返回首题。
- 练习极限模式答案响应含 `nextQuestion`，由服务端动态追加；超时返回 `finished=true, timeUp=true`。
- 面对面极限模式由 `MutateFaceMatch` 事务内动态抽题；`GET` 时若已超时会自动结算。
- 房间通过 `RoomConfigInput.mode=extreme` + `durationMinutes` 开启，`GameView` 含
  `mode/durationSeconds/endsAt/timeLeftMs`；总时长到期后自动结算。
- 比分、答题事件仍写入原有练习/面对面/对局表，且额外写入 `activity_events`。

## 10. 玩家行为统计（管理员）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/analytics/overview` | 行为总数、今日、活跃玩家、作答/正确/积分、按类型/模式分布 |
| GET | `/api/admin/analytics/players?page=&pageSize=&search=` | 每个玩家的行为聚合 |
| GET | `/api/admin/analytics/players/:id?limit=` | 单个玩家聚合 + 最近行为时间线 |
| GET | `/api/admin/risk/suspects?limit=100` | 查看被标记为 `suspect_random_guesser` 的账号清单 |
| POST | `/api/admin/risk/scan` | 立即按最近 10 局统计扫描并更新风控标记（不封禁） |

行为事件包括账号、练习、面对面、房间的开始、作答、准备、聊天、离开等。
接口仅管理员可访问。

## 11. Prometheus `/metrics`

需要 `METRICS_API_KEY`，请求头 `X-API-Key` 或 `Authorization: Bearer`。错误 Key 返回 401；
未配置 Key 时端点不注册。指标与 Grafana 查询示例见 [PROMETHEUS.md](PROMETHEUS.md)。
