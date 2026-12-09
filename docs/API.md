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
  "total": 2714,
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
  "works": 69,
  "questions": 2714,
  "players": 12,
  "matches": 345,
  "online": 3
}
```

### GET `/api/config`

应用名称、人数/题量默认值、STUN 列表、音乐地址、服务端时间，以及 `realtimeEnabled`（是否启用在线房间/WS/语音）和 `deployment`（`selfhosted` / `vercel`）。

### GET `/api/announcements`

返回当前生效公告（置顶优先，最多 10 条）。

```json
{ "items": [{ "id": 1, "title": "欢迎", "content": "…", "active": true, "pinned": true }] }
```

### GET `/api/books`

```json
{
  "items": [
    { "book": "必修上册", "workCount": 19, "questionCount": 612 }
  ]
}
```

### GET `/api/works`

查询参数：`page`、`pageSize`（1–100）、`search`、`book`、`unit`。仅返回已发布作品。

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

输入题的 `options` 为四个空串，`mode` 为 `input`。

### GET `/api/question-types`

```json
{ "items": ["实词", "名句默写", "特殊句式"] }
```

### GET `/api/leaderboard?limit=20`

limit 1–100，只统计至少完成 1 局的正常账号。

```json
{
  "items": [
    {
      "rank": 1,
      "userId": 3,
      "nickname": "江左梅郎",
      "username": "meilang",
      "avatar": "",
      "totalScore": 2780,
      "gamesPlayed": 13,
      "wins": 7,
      "winRate": 53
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

### POST `/api/auth/login`

```json
{ "username": "wenyou_01", "password": "Passw0rd!" }
```

成功 200，结构同上。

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
{ "nickname": "新昵称", "avatar": "https://example.com/a.png" }
```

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

服务端用行锁处理并发提交，两位玩家可以真正同时作答。返回最新的 `host` / `guest` 两侧题目、比分，以及本次 `reveal`（正确答案与解析）。

全部题目答完后返回 `status: "finished"` 与 `standings`。访客对战不写入排行榜，并在结束后清理。

### POST `/api/auth/avatar`

登录用户上传头像，`multipart/form-data` 字段名 `avatar`，最大 2MB。支持 JPG/PNG/GIF/WebP，保存到 `UPLOAD_DIR/avatars/`，返回新的 `/uploads/avatars/...` 地址。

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
{ "users": 12, "works": 69, "questions": 2714, "matches": 345, "activeToday": 4 }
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
- WS 文本消息：80 条 / 2 秒 / 连接
- 聊天：4 条 / 2 秒 / 连接
- 语音帧：70 帧 / 秒 / 连接，超限丢弃

多实例部署时应把进程内限流替换为 Redis 实现。
