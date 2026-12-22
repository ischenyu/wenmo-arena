# 答题防刷分改造说明与验收记录

详细勘察见根目录 [SURVEY.md](../SURVEY.md)。本次改造坚持服务端权威、追加字段不破坏旧 API/WS 消息类型。

## 1. 计分改造（T1）

### 计分入口

- `internal/quiz/answer.go` 的 `BasePoints` / `Score` / `WrongScore` 是房间、面对面、练习共用的计分入口。
- 前端只展示服务端返回的 `points/score`，不参与判题或计分。

### 参数（均来自现有实现，集中定义）

| 参数 | 当前值 | 来源/理由 |
| --- | --- | --- |
| N | 4（选择题） | `Question.Options [4]` |
| S_c 基础 | 110 / 120 / 130 | 难度 1/2/3 的 `BasePoints` |
| 速度奖励 | 0..45 | 现有 `SpeedBonus` |
| 连对奖励 | 0..40（4 连封顶） | 现有 `Score` |
| S_w | 0（改造前） | 原错误/未作答均为 0 |
| 新错误基础罚分 | -65 / -69 / -72 | `WrongPenalty = -ceil(MaxCorrect/(N-1))`；难度 1/2/3 |
| 快速答错 | 基础罚分 ×2 | `FastThresholdMS = 题时/3` |
| 连错额外罚分 | 第 2/3/4+ 次 -10/-20/-30 | 复用现有连击步长 10，最多 4 连 |

改造前随机期望（最保守地用最大正确得分）：

```text
E0 = p*S_c + (1-p)*0 = S_c/4
难度 1: 195/4 = 48.75
难度 2: 205/4 = 51.25
难度 3: 215/4 = 53.75
```

改造后错误基础罚分：

```text
难度 1: -ceil(195/3) = -65  -> E = 0.25*195 - 0.75*65 = 0
难度 2: -ceil(205/3) = -69  -> E = 0.25*205 - 0.75*69 = -0.50
难度 3: -ceil(215/3) = -72  -> E = 0.25*215 - 0.75*72 = -0.25
```

快速答错与连错只会让 E 更负；正确侧保留现有速度/连对奖励，不另加快速答对倍率。

### 规则实现

- 房间 `internal/modules/realtime/game.go`：答对沿用 `quiz.Score`；答错/未作答用 `quiz.WrongScore`；未作答按题目时长计时并参与罚分、连错。
- 面对面 `internal/gameplay/face.go`：答错用 `quiz.WrongScore`；已记录逐题 elapsed。
- 练习 `internal/gameplay/practice.go`：答错用 `quiz.WrongScore`；答对仍为 `BasePoints`。
- 用户累计分 `AddUserScore` 现在允许负分，累计总分同样会被错误罚分影响。

## 2. 服务端计时（T2）

- 房间已有 `gameState.QuestionStart`；`submitAnswer` 使用服务端时间计算 `elapsed`；题超时未作答按 `duration` 写入 `match_answers`（答案为空）。
- 面对面已有 `host_question_started_at` / `guest_question_started_at`；`AnswerFace` 计算并写入 `FaceAnswer.ElapsedMS`，`persistFace` 写入 `match_answers.elapsed_ms`；超时未作答的已分配题目补充记录。
- 练习新增 `practice_sessions.question_started_at` 与 `PracticeAnswer.ElapsedMS`；服务端记录每题开始/提交时间，答案响应含 `elapsedMs`。
- 客户端只提交题目 ID、选项或文本，不提交分数、正确与否、时间或耗时；这些字段全部由服务端生成。

## 3. 速度与连击（T3）

- 正确速度奖励和正确连击奖励沿用原实现，未重复造轮子。
- 新增快速答错基础罚分翻倍。
- 新增连错额外罚分：连续第 2/3/4+ 次错误额外 -10/-20/-30。
- 练习没有原有连击结构，不额外新增正确连击；错误基础罚分和快速答错倍率仍生效。

## 4. 对局频率限制（T4）

新增环境变量（默认值均在 `internal/config/config.go` 集中读取）：

```env
GAME_HOURLY_LIMIT=30
GAME_MIN_ANSWERED_PERCENT=50
LEADERBOARD_MIN_GAMES=5
```

- `CountGameStartsSince` 按 `activity_events` 中 `practice_start` / `face_start` / `room_start` 统计最近 1 小时局数。
- 练习、面对面、房间开始前检查；超限返回 HTTP 429，房间 WS 返回 `error.code=game_limit`。
- 房间开局会为所有玩家写入 `room_start` 事件；不再只记录房主。
- 达到最低作答比例（默认 50%）才把该玩家该局计入 `games_played` / 胜场 / 排行榜；不足比例的局仍保留成绩明细，但不计入排行榜有效局数。
- `LOADTEST_EXEMPT_IPS` / `LOADTEST_EXEMPT_ACCOUNTS` 命中时不触发每小时局数限制，避免破坏压测。

## 5. 排行榜口径（T5）

- `internal/store/users.go` 的 `Leaderboard` 改为按综合分排序，仅统计 `match_players.eligible=true` 的对局。
- 综合分 = `总积分 × 胜率`，最少 5 局有效对局才上榜（`LEADERBOARD_MIN_GAMES`）。
- 响应保留旧字段，并新增：
  `correctCount`、`wrongCount`、`accuracy`、`netScore`、`rankingScore`。
- 前端排行榜展示综合分、积分、胜率与对局数；首页排行榜也改为展示综合分。

## 6. 每局统计与异常账号标记（T6）

新增字段：

- `match_players`：`wrong_count`、`avg_elapsed_ms`、`fast_wrong_count`、`eligible`。
- `practice_sessions`：`wrong_count`、`avg_elapsed_ms`、`fast_wrong_count`、`eligible`、`question_started_at`。
- 新表 `user_risk_flags`：保存 `suspect_random_guesser`、标记时间和最近扫描快照。

管理员接口：

- `GET /api/admin/risk/suspects?limit=100`：列出被标记账号。
- `POST /api/admin/risk/scan`：按最近 10 局统计扫描并更新标记；只记录，不封禁。
- 后台新增“风控审计”页签，可查看标记账号并手动触发扫描。

检测规则：

- 最近 10 局准确率在 `[0.15, 0.35]`，且
- 平均耗时 < 默认 20 秒题的三分之一（6666ms），或
- `fast_wrong_count / wrong_count > 0.6`。

检测只处理非访客账号；旧数据中无法推导的 elapsed 不参与命中。

## 7. 兼容性

- 未新增 WebSocket 消息类型；房间/模式的 JSON 仅新增 `elapsedMs` 等字段。
- 未删除或修改已有 HTTP 路径、已有响应字段、已有数据库列名。
- 新增管理员接口和排行榜响应字段。
- 未引入 Redis、MQ、第三方 ORM、新 WebSocket 库等新依赖。

## 8. 验收记录

### 构建

```bash
go build ./...
go test ./...
go vet ./...
cd web && npm run lint && npm run type-check && npm run build
```

结果：全部通过（Go 全包测试、vet、前端 lint/type-check/build 均成功）。

### 本地数据库

原 `.env` 的 `192.168.0.115` 数据库连接失败。已在本机启动 PostgreSQL 18，并把远端生产库同步到本机 `127.0.0.1:5432/game` 用于测试；`0015_anti_cheat.sql` 已在本地应用。远端部署前另行备份数据库。

### 随机作答模拟（T1/T6）

- 账号 `anti_rand_choice`（选择题筛选、每题随机选项）连续 10 局 × 20 题：
  - 正确 54 / 200，准确率 27%
  - 10 局平均分 **-1347.8**
  - 平均耗时约 27ms
- 同一账号触发管理员 `POST /api/admin/risk/scan`：
  - 返回 `marked=1`
  - `GET /api/admin/risk/suspects` 可查到该账号（accuracy=27, games=10）
- 另一批 40 局随机练习（800 题，混合选择/输入题）平均分 **-2201.2**。

### 逐题耗时（T2）

- 练习：某局 `score=-2172, wrong_count=18, avg_elapsed_ms=28, fast_wrong_count=18, eligible=true`；JSON 答案中每题 `elapsedMs` 有值。
- 房间：新房间对局 `wrong_count=3, avg_elapsed_ms=4~5, fast_wrong_count=3`；`match_answers` 每题 `elapsed_ms` 已记录。
- 面对面：新对局 `wrong_count=4, avg_elapsed_ms=15012, fast_wrong_count=1`；`match_answers.elapsed_ms` 最小值为 48ms（非 0）。

### 幂等（I3）

- 练习同一题第二次提交返回 `409`；第一次分数/答题记录不变。
- 房间/面对面对同一题重复提交由服务端答案 map、行锁和当前题校验拒绝。

### 对局频率（T4）

- 新注册账号连续开始 30 局练习均成功，第 31 局返回：
  `429 {"error":"本小时对局次数已达上限，请稍后再试"}`
- 达到上限后发起面对面返回 429；房间 WS `start_game` 返回：
  `error.code=game_limit`
- `GameIsEligible` 单元测试覆盖 50% 边界：4/10 不可计榜，5/10 可计榜。

### 排行榜（T5）

- `GET /api/leaderboard?limit=10` 返回按 `accuracy` 降序的正常账号，包含 `correctCount/wrongCount/accuracy/netScore`。
- 随机练习账号没有进入排行榜；少于 5 个有效对局的账号被过滤。

### 异常账号（T6）与后台

- 管理员扫描返回 1 个标记账号，列表接口返回最近 10 局统计快照与 `markedAt`。
- 标记未修改 `users.status`，未触发 DisableUser；只写入 `user_risk_flags`。

## 9. 结论

- T1：E ≤ 0 已满足（随机期望重新计算见上）。
- T2：服务端耗时已覆盖练习、房间、面对面并可在数据库查询。
- T3：正确速度/连击保留，快速答错与连错惩罚已补。
- T4：每小时局数限制、最低作答比例与错误响应已实现。
- T5：排行榜改为综合分 = 积分 × 胜率排序，并设置最少 5 局门槛。
- T6：每局统计与异常账号标记、管理员扫描/查询接口已实现。
