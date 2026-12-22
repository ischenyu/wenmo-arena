# 答题防刷分改造勘察（SURVEY）

勘察日期：2026-12-21
范围：计分、计时、幂等、速率限制、排行榜、对局统计与风控。

## 0. 开工前 12 个问题

| # | 问题 | 勘察结论 |
| --- | --- | --- |
| 1 | 分数在哪一层产生？ | 服务端。`internal/quiz/answer.go` 的 `BasePoints` / `Score` 产生得分，房间、面对面、练习均只在服务端计算并写入数据库；前端只展示 `points` / `score`。 |
| 2 | 现有计分公式类型？ | 加法式，且房间/面对面带速度和连击子项：正确得分 = `100 + difficulty*10 + SpeedBonus(0..45) + streak*10`；答错为 0 分；练习答对只取 `BasePoints`，速度/连击不参与练习。 |
| 3 | 每题选项数 N？ | 选择题固定 4 个选项（`A-D`）。输入题没有可选选项集合，不能按 1/N 定义随机命中；改造时对输入题沿用选择题的保守 N=4 惩罚基线，实际随机命中概率更低。 |
| 4 | 现有答对奖励 S_c、答错惩罚 S_w？ | 答对基础分：难度 1/2/3 分别为 110/120/130；速度奖励 0..45；连击奖励 0..40（4 连封顶），故单题最高 S_c 为 195/205/215（随难度）。答错和对未作答：S_w = 0。 |
| 5 | 服务端是否记录下发时刻和答案到达时刻？ | 房间：`gameState.QuestionStart` 服务端记录每题开始；面对面：`host_question_started_at` / `guest_question_started_at` 服务端记录；练习：目前没有每题开始字段，`PracticeAnswer` 没有 elapsed，`persistFace` 写 `match_answers` 时 elapsed 还是 0。 |
| 6 | 同一玩家同一题重复提交如何拦截？ | 练习：`practice_sessions` 的 JSONB 答案用 `NOT jsonb_exists` 原子更新；房间：`g.Answers` map + 服务端判题；面对面：DB 行锁 `FOR UPDATE`、当前题校验、`faceNextQuestion`；`match_answers` 有 `(match_id,user_id,question_id)` 主键及 `ON CONFLICT DO NOTHING`。 |
| 7 | 是否有连击/速度/剩余时间奖惩？ | 房间和面对面已有正确速度奖励与正确连击奖励；练习没有。没有快速答错翻倍、连错额外扣分。T3 需要补错误侧，正确侧只校对现有实现，不再叠加新的快速答对倍率。 |
| 8 | 排行榜按哪个字段排序？ | `internal/store/users.go` 的 `Leaderboard`：`ORDER BY total_score DESC, wins DESC, id ASC`；条件只有 `games_played > 0 OR total_score > 0`，没有最少对局数门槛。 |
| 9 | 匹配是 1v1、固定人数、动态人数？ | 房间为 2-6 人可配置；面对面固定 1v1（本地模式对手为访客）；练习为单人。 |
| 10 | 是否有每局持久化统计？ | 房间：`matches` + `match_players` + `match_answers`；面对面通过 `persistFace` 写同一套表，但 elapsed 丢失；练习：`practice_sessions.score/correct_count` + JSONB 答案。三处都缺少 `wrong_count`、`avg_elapsed_ms`、`fast_wrong_count`；练习也没有服务端逐题 elapsed。 |
| 11 | 速率限制在哪一层、限什么？ | 路由中间件按 IP：register 10/h、login 30/10m、guest 60/10m、practice 60/10m、face 40/10m、face-local 60/10m；`AntiScript` 每用户/IP 120 请求/分钟，超限自动停用账号；WS 文本消息 80/2s、语音 70/s。没有每用户每小时“局数”上限，也没有最低作答门槛。 |
| 12 | 是否有 IP / 设备 / 账号维度互刷防护？ | 目前只有 IP 级路由限流和 AntiScript 请求频率熔断；没有设备指纹、互刷识别、跨账号对局频率限制或异常账号标记。本次 T6 先补基于每局统计的随机作答标记，不做封禁。 |

## 1. 参数推导表

| 符号 | 含义 | 从哪读 | 当前值 |
| --- | --- | --- | --- |
| N | 每题选项数 | `models.Question.Options [4]`；选择题固定 4 个 | `4`（输入题无选项，按保守 N=4） |
| p | 随机命中概率 = 1/N | 计算 | `1/4 = 0.25`（选择题） |
| S_c | 当前答对奖励 | `quiz.BasePoints` + `SpeedBonus` + `Score` 的连击项 | 基础 110/120/130；加 0..45 速度；加 0..40 连击；单题最高 195/205/215 |
| S_w | 当前答错惩罚 | 房间/面对面/练习错误分支均给 0 分 | `0` |
| E₀ | 当前随机期望 | 按加法式 `E = p*S_c + (1-p)*S_w` | 见下节，均 > 0 |
| S_w* | 目标答错基础惩罚 | `-ceil(MaxS_c / (N-1))` | 难度 1/2/3：`-65 / -69 / -72` |
| T_fast | 快速作答阈值 | 题目时长 / 3（默认 20s 题 -> 6666ms；8s 题 -> 2667ms） | 按题目时长动态计算 |
| T_avg | 正常平均耗时基线 | 暂用 `T_fast*2`，上线后统计校准 | 默认约 13332ms |

## 2. 当前随机期望 E₀ 计算过程

现有错误得分为 0，因此对选择题：

```text
E = p * S_c + (1-p) * S_w
  = (1/4) * S_c + (3/4) * 0
  = S_c / 4
```

现有正确得分包含正确速度奖励和正确连击奖励，二者只会抬高随机者的正确得分；取每题可达到的最大 `S_c` 作为上界：

```text
S_c_max(difficulty=1) = 110 + 45 + 40 = 195
S_c_max(difficulty=2) = 120 + 45 + 40 = 205
S_c_max(difficulty=3) = 130 + 45 + 40 = 215

E0_max = 195/4 = 48.75
E0_max = 205/4 = 51.25
E0_max = 215/4 = 53.75
```

因此当前 E₀ 严格大于 0；即使随机者的速度和连击实际低于最大值，仅错误得分为 0 这一点就已使随机期望为正。**T1 必须执行。**

练习模式没有速度/连击，当前也是答对 `BasePoints`、答错 0，E0 同样为正，因此统一使用错误惩罚。

## 3. T1 目标计算

采用加法式，错误基础惩罚取：

```text
S_w* = -ceil((BasePoints(difficulty) + MaxSpeedBonus + MaxStreakBonus) / (N-1))
```

代入难度 1/2/3：

```text
难度 1：-ceil(195/3) = -65
难度 2：-ceil(205/3) = -69
难度 3：-ceil(215/3) = -72
```

重新计算随机期望（仍用最大正确得分，最保守）：

```text
难度 1：0.25*195 + 0.75*(-65) = 48.75 - 48.75 = 0
难度 2：0.25*205 + 0.75*(-69) = 51.25 - 51.75 = -0.50
难度 3：0.25*215 + 0.75*(-72) = 53.75 - 54.00 = -0.25
```

全部 E ≤ 0。练习模式的正确得分更低（没有速度和连击），同一错误惩罚下 E 更负。

T3 快速答错翻倍、连错额外扣分只会在错误侧继续降低得分，不会把 E 推回正值；正确侧沿用现有速度奖励和连击奖励，不再叠加新的快速答对倍率。

## 4. 其余改造决策

- T2：房间已有服务端题时；面对面已有服务端题时，需把 elapsed 写入 `FaceAnswer` 与 `match_answers`；练习新增服务端 `question_started_at` 与 `PracticeAnswer.ElapsedMS`。未作答在超时时按题目时长记录，答案选择为 null/空。
- T3：保留现有正确速度/连击公式；新增快速答错 ×2 基础惩罚、连错额外扣分（按现有连击步长 10、上限 4 推导）。
- T4：新增每用户每小时 30 局上限，按活动事件的 `practice_start` / `face_start` / `room_start` 计数；房间开局为所有玩家记录 `room_start`。新增最低作答比例 50%，用于判定该玩家该局是否有资格计入 `games_played` / 胜场 / 排行榜。压测豁免账号/IP 不触发局数限制。
- T5：排行榜改为按综合分排序，综合分 = 总积分 × 胜率（胜率 = wins / gamesPlayed），仅统计 `eligible` 的对局；最少 5 局才上榜。准确率和净胜分作为次级排序/审计字段，`totalScore` 保留用于展示和综合分计算。
- T6：`match_players` 与 `practice_sessions` 新增 `wrong_count`、`avg_elapsed_ms`、`fast_wrong_count`、`eligible`；新增 `user_risk_flags` 保存 `suspect_random_guesser` 标记。检测取最近 10 局，准确率在 [0.15,0.35] 且（平均耗时 < T_fast 或快错/错题 > 0.6）时标记；只标记不封禁，提供管理员扫描和查询接口。
- I5：不新增 WS 消息类型，不删改现有 HTTP 路径/响应字段；只新增字段、列、表和接口。

## 5. 参数集中位置

- 计分常量与惩罚函数：`internal/quiz/answer.go`
- 局数上限、最低作答比例等运行时配置：`internal/config/config.go`（环境变量可覆盖）
- 排行榜按综合分（积分 × 胜率）查询：`internal/store/users.go`
- 每局统计：`internal/store/matches.go`、`internal/store/modes.go`、`internal/gameplay/*.go`
- 风控标记：`internal/store/risk.go` + 管理员接口

## 6. 勘察阶段结论

- E₀ > 0，T1 必须实现。
- 服务端权威与单题幂等已存在，保持并补充测试。
- 逐题服务端计时在房间/面对面已有基础，练习和面对面持久化有缺口，需要补齐。
- 现有速率限制不包含局数维度，需要增加 T4。
- 现有排行榜按累计总分，需要改为准确率并加最少对局门槛。
