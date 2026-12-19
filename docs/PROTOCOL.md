# WebSocket 协议

## 1. 连接

1. `POST /api/auth/ws-ticket` 获取 90 秒票据。
2. 连接：

```text
ws(s)://<host>/ws?ticket=<url-encoded-ticket>
```

3. 服务端升级成功后发送 `connected`；前端随后发送 `sync` 获取房间快照或房间列表。

同一账号只保留一个活跃连接，新连接会关闭旧连接。

## 2. 帧类型

| 帧 | 内容 |
| --- | --- |
| Text | UTF-8 JSON 控制消息 |
| Binary | 服务器中转语音 PCM 帧（仅客户端 ↔ 服务端） |
| Ping/Pong | Gorilla WebSocket 协议级心跳，25 秒一次 |

### 2.1 JSON 信封

```json
{
  "type": "join_room",
  "payload": { "code": "AB12CD" },
  "ts": 1796538422793
}
```

- `type`：消息类型，必填。
- `payload`：按类型定义的对象；可为空。
- `ts`：客户端毫秒时间戳；`pong` 会回显以计算延迟。

服务端响应同样使用该信封。

## 3. 客户端 → 服务端

| type | payload | 说明 |
| --- | --- | --- |
| `ping` | `{clientTs}` | 心跳与延迟测量 |
| `room_list` | `{}` | 获取大厅房间列表 |
| `create_room` | `RoomConfigInput` | 创建房间，房主自动准备 |
| `join_room` | `{code}` | 通过 6 位房间号加入 |
| `quick_match` | `{}` | 加入可容纳的等待房间，否则新建 |
| `leave_room` | `{}` | 等待阶段离开房间 |
| `ready` | `{ready}` | 设置准备状态 |
| `update_room` | `RoomConfigInput` | 房主修改设置（等待阶段） |
| `start_game` | `{}` | 房主开始 |
| `answer` | `{index?, text}` | 提交答案；选择题传 index，输入题传 text |
| `chat` | `{content}` | 房间聊天，最多 200 字 |
| `sync` | `{}` | 同步房间状态 / 房间列表 |
| `mode_request` | `ModeRequestPayload` | 单人练习/面对面 PK 的题目与答案传输（见 3.2） |
| `voice_join` | `{}` | 开启语音并加入语音名单 |
| `voice_leave` | `{}` | 关闭语音 |
| `voice_mode` | `{mode: "p2p"\|"relay"}` | 切换语音线路 |
| `voice_signal` | `{target, data}` | 定向转发 SDP / ICE 信令 |

### 3.1 RoomConfigInput

```json
{
  "maxPlayers": 4,
  "rounds": 8,
  "mode": "standard",
  "durationMinutes": 3,
  "secondsPerQuestion": 20,
  "subject": "english",
  "maxLevel": 2,
  "workIds": [1, 2, 5],
  "qtypes": ["实词", "情境默写"],
  "difficulty": [2, 3]
}
```

约束：

- `maxPlayers`：2–6
- `rounds`：3–20
- `secondsPerQuestion`：8–60
- `subject`：科目代码，默认 `chinese`；`maxLevel` 为科目内最高等级，0 表示不限；两者按 `level_rank <= maxLevel` 筛选
- `workIds` / `qtypes` / `difficulty` 为空表示不限制
- `difficulty` 取值为 1/2/3

### 3.2 answer

选择题：

```json
{ "type": "answer", "payload": { "index": 2, "text": "" } }
```

输入题：

```json
{ "type": "answer", "payload": { "index": null, "text": "长风破浪会有时" } }
```

每题只能提交一次；重复提交返回 `answer_failed`。

### 3.3 voice_signal

`data` 是客户端自定义的 WebRTC 信令对象，服务端不解析，只校验目标、发送者语音状态与大小（≤16 KB）。

```json
{
  "type": "voice_signal",
  "payload": {
    "target": 12,
    "data": { "kind": "offer", "sdp": { "type": "offer", "sdp": "v=0..." } }
  }
}
```

## 4. 服务端 → 客户端

| type | 说明 |
| --- | --- |
| `connected` | 连接成功，携带用户、可选房间号、服务端时间 |
| `pong` | `{clientTs, serverTs, online}` |
| `online_count` | `{count}` |
| `room_state` | 房间完整快照；`{room: null}` 表示不在房间 |
| `room_list_data` | `{rooms: RoomSummary[]}` |
| `game_start` | `{game: GameView, serverNow}` |
| `question` | `{question: QuestionView, serverNow}` |
| `answer_ack` | `{accepted: true, serverNow}` |
| `answer_status` | `{answeredIds, answered, total}` |
| `question_result` | `{index, reveal, scores}` |
| `game_over` | 最终排名与统计 |
| `chat_message` | 聊天或系统消息；非系统消息带 `ipLocation`（数据库不可用时省略） |
| `voice_roster` | 当前语音参与者、线路 |
| `voice_signal` | `{from, data}`，定向信令 |
| `mode_result` | `{requestId, ok, data?, error?}`，练习/面对面请求结果 |
| `toast` | `{level, message}` |
| `error` | `{code, message}` |

### 4.1 connected

```json
{
  "type": "connected",
  "payload": {
    "user": { "id": 3, "username": "alice", "nickname": "小橘子", "role": "player" },
    "roomCode": "AB12CD",
    "serverNow": 1796538422793
  }
}
```

`roomCode` 存在表示服务端已自动挂回原房间，随后会收到 `room_state`。

### 4.2 room_state

```json
{
  "type": "room_state",
  "payload": {
    "room": {
      "code": "AB12CD",
      "hostId": 3,
      "status": "waiting",
      "config": {
        "maxPlayers": 4,
        "rounds": 8,
        "secondsPerQuestion": 20,
        "subject": "chinese",
        "maxLevel": 0,
        "workIds": [],
        "qtypes": [],
        "difficulty": []
      },
      "players": [
        {
          "userId": 3,
          "username": "alice",
          "nickname": "小橘子",
          "avatar": "",
          "ipLocation": "江苏",
          "ready": true,
          "online": true,
          "host": true,
          "score": 0,
          "correctCount": 0,
          "streak": 0,
          "voiceEnabled": false,
          "voiceMode": "p2p",
          "voiceSlot": 0
        }
      ],
      "myId": 3,
      "createdAt": 1796538422793
    }
  }
}
```

对局中 `room.status="playing"`，并附带 `game`。

### 4.3 game

```json
{
  "matchId": "f2bb...",
  "phase": "question",
  "index": 3,
  "total": 8,
  "startedAt": 1796538422793,
  "deadline": 1796538442793,
  "serverNow": 1796538430120,
  "question": {
    "id": 1024,
    "index": 3,
    "total": 8,
    "qtype": "实词",
    "workTitle": "《临安春雨初霁》",
    "question": "“世味”的意思是",
    "options": ["世态人情", "世间的味道", "人情冷暖", "世道艰辛"],
    "mode": "choice",
    "difficulty": 2,
    "deadline": 1796538442793,
    "duration": 20
  },
  "myAnswer": { "index": 0, "text": "世态人情", "submittedAt": 1796538431000 },
  "answeredIds": [3, 5],
  "scores": [],
  "secondsPerQuestion": 20
}
```

- `phase`：`question` | `reveal`
- `index` 为 1-based 当前题号
- `myAnswer` 仅回给本人
- `question` 阶段绝不包含正确答案

揭晓阶段额外包含：

```json
{
  "phase": "reveal",
  "reveal": {
    "correctIndex": 2,
    "correctText": "人情冷暖",
    "explanation": "课下注释……",
    "answers": [
      {
        "userId": 3,
        "nickname": "小橘子",
        "index": 2,
        "answerText": "人情冷暖",
        "correct": true,
        "points": 155,
        "elapsedMs": 3120,
        "speedBonus": 38,
        "streakBonus": 10
      }
    ],
    "nextAt": 1796538447793
  }
}
```

### 4.4 question_result

揭晓事件的冗余推送，用于前端播放音效/动画；权威状态以紧随其后的 `room_state` 为准。

```json
{
  "index": 3,
  "reveal": { "...": "同上" },
  "scores": []
}
```

### 4.5 game_over

```json
{
  "type": "game_over",
  "payload": {
    "matchId": "f2bb...",
    "standings": [
      {
        "rank": 1,
        "userId": 3,
        "nickname": "小橘子",
        "avatar": "",
        "score": 1240,
        "correctCount": 7,
        "streak": 4
      }
    ],
    "questionCount": 8,
    "startedAt": 1796538422793,
    "endedAt": 1796538458793,
    "winners": [3]
  }
}
```

房间在结算后回到 `waiting`，玩家分数保留用于展示；再次准备即可续局。

### 4.6 voice_roster

```json
{
  "type": "voice_roster",
  "payload": {
    "participants": [
      { "userId": 3, "nickname": "小橘子", "slot": 0, "mode": "p2p", "muted": false },
      { "userId": 5, "nickname": "阿蓝", "slot": 1, "mode": "relay", "muted": false }
    ],
    "relay": true,
    "serverNow": 1796538430120
  }
}
```

### 4.7 error code

| code | 含义 |
| --- | --- |
| `bad_message` / `bad_payload` | 消息格式错误 |
| `unknown_type` | 未知消息类型 |
| `rate_limit` | 文本消息过快 |
| `not_in_room` | 不在房间 |
| `already_in_room` | 已在其他房间 |
| `room_not_found` | 房间不存在 |
| `join_failed` | 满员 / 已开始等 |
| `game_running` | 对局中不可离开 |
| `ready_failed` | 当前不能准备 |
| `start_failed` | 开始条件不满足 |
| `answer_failed` | 重复提交 / 非答题阶段 / 参数错误 |
| `bad_room_config` | 配置越界 |
| `chat_rate` | 聊天过快 |
| `room_closed` | 房间被清理 |

## 5. Binary 语音中转帧

仅在 `mode=relay` 时发送。服务端写入真实 sender slot 后广播给同房间其他语音玩家。

```text
偏移  长度  含义
0     1     0x56 ('V')
1     1     0x4D ('M')
2     1     version = 1
3     1     slot (server 覆写)
4     4     sequence, little-endian uint32
8     1     flags (reserved)
9     1     reserved (对齐，保证 PCM 偏移为偶数)
10    N     PCM S16LE mono @ 16 kHz
```

- 20ms 一帧 = 320 samples = 640 bytes PCM。
- 服务端限制 10 < len ≤ `VOICE_FRAME_MAX_BYTES`（默认 4096）。
- 客户端不发送静音帧。
- 只发给 `voiceEnabled=true` 的同房间其他玩家。

## 6. 时序

```text
Client A             Server                 Client B
   │ ws-ticket           │                      │
   │────────────────────>│                      │
   │ ws connect          │                      │
   │────────────────────>│                      │
   │<──── connected ─────│                      │
   │ create_room         │                      │
   │────────────────────>│                      │
   │<──── room_state ────│                      │
   │                     │<──── join_room ──────│
   │<──── room_state ────│──── room_state ─────>│
   │ ready               │                      │
   │────────────────────>│                      │
   │ start_game          │                      │
   │────────────────────>│──── game_start ─────>│
   │<──── question ──────│──── question ───────>│
   │ answer              │                      │
   │────────────────────>│                      │
   │<── answer_status ───│── answer_status ────>│
   │                     │<──── answer ─────────│
   │<── question_result ─│── question_result ──>│
   │<──── room_state ────│──── room_state ─────>│
   │      ......         │      ......          │
   │<──── game_over ─────│──── game_over ──────>│
```

## 7. 重连语义

- 重新获取票据、建立连接；服务端根据 `userRoom` 自动挂回。
- 客户端发送 `sync` 获取完整快照。
- `room_state.game.myAnswer` 恢复本人本题作答状态。
- 语音信令与 P2P 连接不恢复，需重新开启语音。
- 对局计时不因掉线暂停。

## 8. 单人练习 / 面对面模式传输（mode_request）

`mode_request` 携带 `requestId`，服务端用同 `requestId` 的 `mode_result` 应答。
练习和面对面不再每题发起 HTTP POST：

| action | 关键 payload | 响应 data |
| --- | --- | --- |
| `practice_start` | `rounds, subject, maxLevel, workIds, qtypes, difficulty, mode, durationMinutes` | `sessionId, questions, mode, endsAt...` |
| `practice_answer` | `sessionId, questionId, index?, text` | 判分结果；极限模式含 `nextQuestion` |
| `practice_get` | `sessionId` | 当前会话 |
| `face_start_local` | `opponentNickname, ...ModeFilter` | `FaceState` |
| `face_start_online` | `opponentUsername, opponentPassword, ...ModeFilter` | `FaceState` |
| `face_answer` | `matchId, guestToken?, questionId, index?, text` | `FaceState` + `reveal` |
| `face_ready` | `matchId, guestToken?` | `FaceState` |
| `face_get` | `matchId` | `FaceState` |

`mode=extreme` 时 `durationMinutes` 必须在 1-10 之间。服务端按 `endsAt` 结算；
练习/面对面每个答案后由服务端动态追加下一题，不依赖题量上限。
房间极限模式使用 `RoomConfigInput.mode=extreme` + `durationMinutes`，总时长到期后
`next_question` 触发结算。
