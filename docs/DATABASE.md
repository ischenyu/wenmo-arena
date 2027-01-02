# 数据库结构

## 1. 数据库概览

- 数据库：PostgreSQL 12+（本次在 PostgreSQL 18.7 验证）
- 默认 schema：`public`
- 驱动：GORM + `gorm.io/driver/postgres`（底层 pgx）；GORM Raw/Exec 承载复杂查询
- 迁移：`migrations/*.sql`，由服务启动时执行，记录在 `schema_migrations`

现有题库数据（2026-12-19）：

| 项目 | 数量 |
| --- | --- |
| `works` | 585 |
| `questions` | 26426 |

导入脚本生成的 `works` / `questions` 表结构保持兼容；应用只通过迁移追加列与业务表。

## 2. ER 关系

```text
users 1 ───────< matches >─────── 1 users (host)
  │                 │
  │                 ├────< match_players >──── users
  │                 │
  │                 └────< match_answers >──── users (question_id 逻辑关联)
  │
  └────< works.created_by / questions.created_by

works 1 ───────< questions
```

## 3. 原有题库表

### 3.1 works

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGSERIAL | PK | |
| title | TEXT | NOT NULL | 篇目/课件标题 |
| book | TEXT | 可空 | 分册 |
| unit | TEXT | 可空 | 单元 |
| description | TEXT | 可空 | 简介 |
| source_file | TEXT | 可空 | 原始 HTML 路径 |
| question_count | INTEGER | 默认 0 | 冗余题数 |
| fingerprint | TEXT | UNIQUE | `sha1(title|book)`；外部题库使用来源指纹 |
| external_id | TEXT | 可空，部分唯一 | 外部题库幂等键 |
| imported_at | TIMESTAMPTZ | 默认 now() | |

### 3.2 questions

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGSERIAL | PK | |
| work_id | BIGINT | FK → works(id) ON DELETE CASCADE | |
| seq | INTEGER | 可空 | 原顺序 |
| qtype | TEXT | 可空 | 实词 / 虚词 / 情境默写等 |
| question | TEXT | NOT NULL | 题干 |
| option_a..d | TEXT | 可空 | 四个选项；导入数据保证非 NULL 字符串 |
| answer_index | INTEGER | 可空 | 0..3 对应 A..D |
| answer_text | TEXT | 可空 | 正确答案文本 |
| explanation | TEXT | 可空 | 解析 |
| figure | TEXT | 默认空串 | 题干内联 SVG |
| option_figures | JSONB | 默认 `[]` | A-D 选项图形数组 |
| hide_choice_text | BOOLEAN | 默认 false | 图形选项是否隐藏文字 |
| raw_json | TEXT | 可空 | 原始对象 |
| fingerprint | TEXT | UNIQUE | `sha1(work_id|question)`；外部题库使用来源指纹 |
| external_id | TEXT | 可空，部分唯一 | 外部题库幂等键 |
| imported_at | TIMESTAMPTZ | 默认 now() | |

### 3.3 原有索引

- `idx_q_work(work_id)`
- `idx_q_type(qtype)`
- `idx_q_work_seq(work_id, seq)`
- `works.fingerprint` / `questions.fingerprint` 唯一索引

## 4. 应用新增

### 4.1 users

| 字段 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| id | BIGSERIAL | PK | |
| username | TEXT | UNIQUE NOT NULL | 小写存储 |
| password_hash | TEXT | NOT NULL | bcrypt |
| nickname | TEXT | NOT NULL | 显示名 |
| role | TEXT | 默认 player | `player` / `admin` |
| status | TEXT | 默认 active | `active` / `disabled` |
| avatar | TEXT | 默认 '' | 本地上传头像地址（`/uploads/avatars/...`） |
| background | TEXT | 默认 '' | 本地上传公开主页背景（`/uploads/backgrounds/...`） |
| last_ip | TEXT | 默认 '' | 最近一次请求 IP，仅服务端使用 |
| total_score | BIGINT | 默认 0 | 累计积分 |
| games_played | INTEGER | 默认 0 | 累计对局 |
| wins | INTEGER | 默认 0 | 第一名次数 |
| created_at | TIMESTAMPTZ | 默认 now() | |
| last_login_at | TIMESTAMPTZ | 可空 | |
| is_guest | BOOLEAN | 默认 false | 访客临时账号；不计入排行榜，24 小时后清理 |

### 4.2 科目与等级

`subjects(code, name, description, icon, sort_order, active)` 保存科目；`subject_levels(subject_code, rank, name, description)` 保存科目内等级。作品通过 `works.subject` 和 `works.level_rank` 归属科目/等级，题目通过 `work_id` 关联。英语导入的题目 `qtype='英语词汇'`，单词为 `question`，四个释义为选项。

### 4.3 works 追加列

| 字段 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| subject | TEXT | 'chinese' | 所属科目 |
| level_rank | INTEGER | 0 | 科目内等级，越大越高 |
| level_name | TEXT | '' | 等级显示名 |
| difficulty | INTEGER | 2 | 1–3 |
| status | TEXT | published | `published` / `draft` |
| source | TEXT | imported | `imported` / `custom` |
| created_by | BIGINT | 可空 | FK users，ON DELETE SET NULL |
| updated_at | TIMESTAMPTZ | now() | |

### 4.4 questions 追加列

| 字段 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| difficulty | INTEGER | 2 | 1–3 |
| status | TEXT | published | `published` / `draft` |
| source | TEXT | imported | `imported` / `custom` |
| created_by | BIGINT | 可空 | FK users |
| answer_accept | TEXT | '' | 输入题可接受答案，换行或 \| 分隔 |
| updated_at | TIMESTAMPTZ | now() | |

### 4.5 matches

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | TEXT PK | UUID |
| room_code | TEXT | 房间号 |
| host_user_id | BIGINT FK users | 房主 |
| question_count | INTEGER | 实际题数 |
| seconds_per_question | INTEGER | 本局时限 |
| config | JSONB | 房间配置快照 |
| started_at | TIMESTAMPTZ | |
| ended_at | TIMESTAMPTZ | |

### 4.6 match_players

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| match_id | TEXT FK matches | |
| user_id | BIGINT FK users | |
| score | INTEGER | 本局得分 |
| correct_count | INTEGER | 答对题数 |
| wrong_count | INTEGER | 答错/未作答题数 |
| avg_elapsed_ms | INTEGER | 平均答题耗时（服务端毫秒） |
| fast_wrong_count | INTEGER | 快速答错次数 |
| eligible | BOOLEAN | 是否达到最低作答比例，默认 true |
| rank | INTEGER | 名次 |

主键：`(match_id, user_id)`。

### 4.7 match_answers

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| match_id | TEXT FK | |
| user_id | BIGINT FK | |
| question_id | BIGINT | 题目 ID（逻辑关联，不设 FK，避免删题影响历史） |
| answer | TEXT | 实际答案文本 |
| is_correct | BOOLEAN | |
| elapsed_ms | INTEGER | 作答耗时 |
| points | INTEGER | 本题得分 |
| answered_at | TIMESTAMPTZ | |

主键：`(match_id, user_id, question_id)`。

### 4.8 practice_sessions

支撑无需 WebSocket 的单人练习，可在 Vercel Serverless 环境使用。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | UUID PK | 会话 ID |
| user_id | BIGINT FK users | 所属玩家 |
| question_ids | BIGINT[] | 抽题顺序 |
| answers | JSONB | `{questionId: {index,text,correct,points,elapsedMs}}` |
| score / correct_count | INTEGER | 累计得分 / 答对数 |
| wrong_count | INTEGER | 答错/未作答题数 |
| avg_elapsed_ms | INTEGER | 平均答题耗时（服务端毫秒） |
| fast_wrong_count | INTEGER | 快速答错次数 |
| eligible | BOOLEAN | 是否达到最低作答比例，默认 true |
| question_started_at | TIMESTAMPTZ | 当前题服务端开始时刻 |
| started_at / updated_at / finished_at | TIMESTAMPTZ | |

### 4.9 face_matches

面对面 PK 的数据库会话。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | UUID PK | 比赛 ID |
| host_user_id / guest_user_id | BIGINT FK users | 双方账号 |
| guest_token | TEXT UNIQUE | 对手作答身份令牌 |
| question_ids | BIGINT[] | 本局题目 |
| assignments | JSONB | 每题属于哪位玩家 |
| answers | JSONB | 逐题答案与判分 |
| host_score / guest_score | INTEGER | 比分 |
| answers | JSONB | 两侧逐题答案；由行锁保证同时作答安全 |
| host_correct / guest_correct | INTEGER | 答对数 |
| current_index | INTEGER | 当前题序 |
| status | TEXT | playing / finished |
| started_at / updated_at / finished_at | TIMESTAMPTZ | |

练习不会写入排行榜。访客练习完成后删除会话；访客面对面在结束后删除 `face_matches`，不写 `matches`。正式账号面对面复用 `matches` / `match_players` / `match_answers` 记录双方成绩。

### 4.10 user_risk_flags

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| user_id | BIGINT PK FK users | 被扫描账号 |
| suspect_random_guesser | BOOLEAN | 随机作答标记；只记录，不自动封禁 |
| marked_at | TIMESTAMPTZ | 首次/最近标记时间 |
| games / correct_count / wrong_count | INTEGER / BIGINT | 最近 10 局快照 |
| accuracy | INTEGER | 准确率百分比 |
| avg_elapsed_ms / fast_wrong_count | INTEGER / BIGINT | 平均耗时 / 快速错答数 |
| updated_at | TIMESTAMPTZ | |

### 4.11 announcements / password_resets / security_events

- `announcements`：大厅公告，`active`、`pinned`、`created_by`。
- `password_resets`：一次性密码重置 token 的 SHA-256 哈希、30 分钟过期时间。
- `security_events`：请求频率、答题速度等异常事件与封禁审计。

### 4.12 oauth_identities

外部 OAuth/OIDC 身份与本站账号的绑定关系。`issuer + subject` 唯一，删除用户时级联删除。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGSERIAL PK | |
| user_id | BIGINT FK users | 关联的本站账号 |
| issuer | TEXT | OIDC Issuer |
| subject | TEXT | 提供方用户唯一标识（Casdoor 的 `sub`；游戏用户固定为 `wenmo-<users.id>`） |
| email | TEXT | 最近一次登录时的 OAuth 邮箱，仅用于排障/审计 |
| created_at | TIMESTAMPTZ | 首次绑定时间 |
| last_login_at | TIMESTAMPTZ | 最近一次 OAuth 登录时间 |

索引：`UNIQUE(issuer, subject)`、`idx_oauth_identities_user(user_id)`。

### 4.13 casdoor_sync_jobs

过渡期 Casdoor 账号/密码同步队列。注册或重置密码后写入，后台 worker 成功后删除记录。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| user_id | BIGINT PK FK users | 需要同步的游戏账号 |
| created_at | TIMESTAMPTZ | 首次入队时间 |
| updated_at | TIMESTAMPTZ | 最近入队/重试时间 |
| attempts | INTEGER | 同步尝试次数 |
| last_error | TEXT | 最近一次失败原因 |
| last_attempt_at | TIMESTAMPTZ | 最近尝试时间，用于 15 秒退避 |

索引：`idx_casdoor_sync_due(last_attempt_at, updated_at)`。

### 4.14 client_error_logs

客户端（Android 等）上报的崩溃与错误日志，服务端只追加写入，管理后台可查询与删除。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGSERIAL PK | |
| user_id | BIGINT FK users ON DELETE SET NULL | 上报时登录的用户；未登录为 NULL |
| device_id | TEXT | 客户端生成的匿名设备标识 |
| platform | TEXT | 平台，默认 `android` |
| app_version | TEXT | 客户端版本号 |
| os_version | TEXT | 系统版本，如 `Android 15 (API 35)` |
| device_model | TEXT | 设备厂商与型号 |
| level | TEXT | fatal / error / warn / info |
| kind | TEXT | 错误类型，默认 `exception` |
| message | TEXT | 错误摘要，最长 1000 字符 |
| stack_trace | TEXT | 错误堆栈，最长 20000 字符 |
| context | JSONB | 语言、SDK、线程等上下文，默认 `{}` |
| ip / ip_location | TEXT | 上报来源 IP 与属地（仅管理端可见） |
| occurred_at | TIMESTAMPTZ | 客户端错误发生时间 |
| created_at | TIMESTAMPTZ | 服务端接收时间 |

索引：`idx_client_error_logs_created(created_at DESC)`、`idx_client_error_logs_occurred(occurred_at DESC)`、`idx_client_error_logs_user(user_id)`、`idx_client_error_logs_level(level)`、`idx_client_error_logs_platform(platform)`。

迁移文件：`migrations/0018_client_error_logs.sql`。上报接口、隐私说明与后台使用见 [客户端错误日志](CLIENT_ERRORS.md)。

### 4.15 新增索引

```sql
idx_w_book(book)
idx_w_unit(unit)
idx_w_status(status)
idx_q_status(status)
idx_q_difficulty(difficulty)
idx_users_score(total_score DESC)
idx_matches_started(started_at DESC)
idx_match_players_user(user_id)
```

## 5. 指纹与幂等

- 作品：`sha1(title + "|" + book)`
- 题目：`sha1(work_id + "|" + question)`
- 管理端新建时使用同样的算法，使导入脚本与管理端共享唯一性约束。
- 管理端修改作品标题/册次或题干时会重算指纹；如与现有行冲突返回 409。
- 导入脚本仍可幂等复用已有作品，不会因为新增列而失败。

## 6. 答案判定

- 选择题：比较 `answerIndex` 与洗牌后的 `CorrectIndex`。
- 输入题：服务端标准化后比较：
  - 去首尾空白
  - 转小写
  - 去空格、标点、符号
  - 依次匹配 `answer_text` 与 `answer_accept` 的分割项

## 7. 迁移

```bash
# 服务启动时自动执行（AUTO_MIGRATE=true）
go run ./cmd/server
```

迁移执行器：

1. 获取 advisory lock（key `721026051`）；
2. 创建 `schema_migrations`；
3. 按文件名排序执行未应用 SQL；
4. 每个文件在事务中执行，失败回滚；
5. 记录版本并释放锁。

查看：

```sql
SELECT * FROM schema_migrations ORDER BY applied_at;
```

**不要**在应用代码中直接写 `CREATE TABLE IF NOT EXISTS`；新增结构请放入新的迁移文件。

## 8. 常用查询

```sql
-- 作品与题量
SELECT id, title, book, unit, question_count
FROM works
WHERE status='published'
ORDER BY book, unit, title;

-- 随机抽 8 题（指定作品）
SELECT id, qtype, question, option_a, option_b, option_c, option_d,
       answer_index, answer_text, explanation
FROM questions
WHERE work_id = $1 AND status='published'
ORDER BY random()
LIMIT 8;

-- 按题型筛选（题型命名不统一时使用模糊匹配）
SELECT id, question
FROM questions
WHERE qtype ILIKE '%默写%'
LIMIT 50;

-- 个人历史
SELECT m.id, m.room_code, mp.score, mp.rank, m.ended_at
FROM match_players mp
JOIN matches m ON m.id = mp.match_id
WHERE mp.user_id = $1
ORDER BY m.ended_at DESC
LIMIT 30;

-- 数据质量
SELECT id FROM questions
WHERE answer_index IS NULL OR answer_index NOT BETWEEN 0 AND 3;
```

## 9. 备份

```bash
pg_dump -h 127.0.0.1 -p 5432 -U game -d game -Fc -f game-$(date +%F).dump
pg_restore -h <host> -U game -d game --clean --if-exists game-2026-12-06.dump
```

应用新增表与题库同库，备份时会一并包含。
