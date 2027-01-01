<div align="center">

# 语文大比拼

**和朋友一起，把语文玩明白。**

一个可私有化部署的语文、数学、英语、物理、化学、生物、地理七科在线联机竞技平台：Go + Gin + PostgreSQL + WebSocket + Vue 3 + TypeScript，支持多学科题库、房间联机答题、选择题/输入题、服务端权威判分、P2P 优先语音、服务器音频中转、题库管理与用户管理。

</div>

![大厅](docs/screenshots/home.jpg)

## Android 客户端

仓库 [`android/`](android/) 目录是原生 Android 客户端（Kotlin + Jetpack Compose + Miuix），与网页端账号、房间、排行榜、语音互通：

- **下载安装**：在 [Releases](https://github.com/ischenyu/wenmo-arena/releases) 下载最新 `wenmo-arena-android-*.apk`（Android 8.0+），App 内「设置 → 关于与检查更新」可自动检查更新并从 GitHub 或国内代理下载。
- **已实现功能**：账号密码 / 天空岛通行证 OAuth / 访客登录、首页、七科题库、单人练习、双栏面对面、房间联机全流程、排行榜、我的主页与公开主页（头像/背景/成就/历史）、联机语音（服务器 PCM 中转）、分享房间与深链进房、系统通知、毛玻璃悬浮底栏与完整外观设置。
- **自动打包**：推送 `android/**` 相关提交到 `main` 或推送 `android-v*` 标签时，[Android CI](.github/workflows/android-build.yml) 会自动运行单元测试、构建签名 Release APK、上传构建产物，并按 `versionName` 自动创建/更新 `android-vX.Y.Z` Release 与安装包。
- **源码与构建说明**：见 [android/README.md](android/README.md)。本地构建：`cd android && ./gradlew testDevDebugUnitTest assembleProdRelease`。


## 目录

- [项目亮点](#项目亮点)
- [界面预览](#界面预览)
- [技术栈](#技术栈)
- [系统架构](#系统架构)
- [功能清单](#功能清单)
- [快速开始](#快速开始)
- [默认管理员](#默认管理员)
- [对局规则与计分](#对局规则与计分)
- [语音方案](#语音方案)
- [题库与数据库](#题库与数据库)
- [目录结构](#目录结构)
- [测试与质量](#测试与质量)
- [Docker 部署](#docker-部署)
- [Vercel 部署](#vercel-部署)
- [文档索引](#文档索引)
- [安全注意事项](#安全注意事项)
- [常见问题](#常见问题)
- [致谢](#致谢)

---

## 项目亮点

- **完整可运行**：登录注册、房间创建/加入/快速匹配、联机答题、实时计分、对局结算、排行榜、历史战绩、管理后台全链路打通。
- **两种作答方式**：选择题由服务端随机打乱选项；输入题忽略空格与中英文标点，并支持配置多个可接受答案。
- **个人主页背景**：我的页面可上传主页背景图，公开主页顶部展示；背景仅接受本地上传图片。
- **构建版本与更新提醒**：构建时注入 Git 提交哈希和历史提交摘要，前端显示当前版本；发现新构建时弹出功能更新说明。
- **多学科题库**：语文、数学、英语、物理、化学、生物、地理七科；练习、面对面 PK、房间联机、题库都支持先选科目和初中/高中级别，高级别自动包含低级别。数学/物理/化学/生物/地理使用按章聚合的外部题库，英语继续保留分级词汇。
- **免登录访客模式**：默认直接进入，可创建/加入房间、练习、面对面 PK；访客战绩不落排行榜，登录后自动保存。
- **单人练习与双栏面对面**：无需等待房间即可自己刷题；面对面 PK 在班级大屏上左右分屏，两位玩家同时答题，无需登录。练习与面对面题目、答案统一走 WebSocket `mode_request`，不再每题发起 POST。
- **极限模式**：单人、面对面、房间联机均支持 1-10 分钟限时无限答题，服务端倒计时，结束后按累计得分结算。
- **行为分析与 Prometheus**：记录注册/登录、练习、面对面、房间的细分行为；后台可按玩家查看时间线，`/metrics` 使用 API Key 实时导出 Prometheus 指标。
- **英语词义选择题**：英语词汇没有原始选项，系统用同级别词义、词性和相似汉字自动生成三个干扰项，服务端判分。
- **面对面访客对局**：即使双方都是访客，也记录到全局对局统计；访客账号清理后对局主记录仍保留。
- **服务端权威**：题目 DTO 不向对局客户端暴露答案；判分、计时、连击、速度加成、名次与成绩持久化均在服务端完成。
- **统一的得分体系**：房间联机、面对面 PK 采用同一套速度/连击计分公式；练习与对局得分都计入账号总得分。
- **头像上传**：仅支持 JPG/PNG/GIF/WebP 本地上传，不再接受头像外链；所有位置只显示本地上传头像。
- **IP 属地**：启动后自动下载 ip2region 离线库，个人中心、排行榜、房间玩家与聊天展示属地；下载或校验失败时自动隐藏，不影响任何其他功能。
- **重复窗口提示**：同一账号打开多个窗口时，旧窗口会收到明确的关闭提示，不会反复重连。
- **静态资源缓存 + 版本自更新**：带哈希的 JS/CSS/音频与头像长期缓存；`index.html` 不缓存，前端通过 `buildId` 发现新版本后提示并自动刷新。
- **全站延迟显示**：所有页面顶部实时显示 WebSocket 往返延迟（`xx ms`），面对面/登录等无头部页面使用悬浮胶囊。
- **语音优先 P2P**：WebRTC Mesh 直连；9 秒内无法建立或链路失败时自动降级为 WebSocket PCM 服务器中转，也可手动切换。
- **题库无缝接入**：兼容现有 `works` / `questions` 导入结构与 SHA-1 指纹，不破坏 `extract_pg.py` 的幂等导入。
- **公告与邮箱找回**：后台发布大厅公告；账号可绑定邮箱，通过 30 分钟一次性链接重置密码。
- **OAuth / 统一登录**：登录页只自动跳转自建 Casdoor（OIDC），注册与登录统一由 Casdoor 处理；首次通行证登录自动创建游戏账号。支持在 Casdoor 配置 GitHub/Google 等上游身份源。游戏内原有的注册/改密同步接口保留兼容。详见 [OAuth 登录](docs/OAUTH.md)。
- **安全防护**：请求频率熔断、答题速度异常检测、自动封禁与安全事件记录；管理员可在后台查看。随机作答零期望计分、服务端答题计时、每小时对局上限、准确率排行榜与异常账号标记已接入；支持 `LOADTEST_EXEMPT_IPS` / `LOADTEST_EXEMPT_ACCOUNTS` 压测豁免列表，详见 [防刷分改造](docs/ANTI_CHEAT.md) 与 [压测工具](docs/LOADTEST.md)。
- **统一管理**：管理员可管理作品、题目、公告、玩家角色与账号状态，查看实时统计和逐玩家行为时间线。
- **视觉与氛围**：清新明亮的薄荷绿 UI、页面过渡、题卡揭晓动画、倒计时环、彩带动效、Web Audio 音效与双场景背景音乐。
- **工程化**：前端资源 `go:embed` 单文件交付、嵌入式数据库迁移、分页、限流、JWT 短时 WebSocket 票据、优雅关闭、Docker 多阶段构建、单元测试与协议文档。
- **响应式**：桌面、平板、手机布局均可用；已实测 390px 宽度无横向溢出。

## 界面预览

| 登录 | 大厅 |
| --- | --- |
| ![登录](docs/screenshots/login.jpg) | ![大厅](docs/screenshots/home.jpg) |

| 题库 | 排行榜 |
| --- | --- |
| ![题库](docs/screenshots/library.jpg) | ![排行榜](docs/screenshots/leaderboard.jpg) |

| 等待开始（P2P 语音已连接） | 答题中 |
| --- | --- |
| ![房间](docs/screenshots/room-waiting-voice.jpg) | ![答题](docs/screenshots/room-question.jpg) |

| 答案揭晓 | 对局结算 |
| --- | --- |
| ![揭晓](docs/screenshots/room-reveal.jpg) | ![结算](docs/screenshots/game-result.jpg) |

| 个人中心 | 管理后台 |
| --- | --- |
| ![个人](docs/screenshots/profile.jpg) | ![管理](docs/screenshots/admin.jpg) |

| 单人练习 | 面对面 PK |
| --- | --- |
| ![练习](docs/screenshots/practice.jpg) | ![面对面](docs/screenshots/face-to-face.jpg) |

> 截图中的房间、玩家与对局为测试/演示数据；实际数据库不会预置这些用户与对局。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Go 1.27+、Gin、Gorilla WebSocket、GORM（PostgreSQL）、JWT HS256、bcrypt |
| 数据库 | PostgreSQL 12+（已在 PostgreSQL 18.7 验证），嵌入式 SQL 迁移 |
| 前端 | **Vue 3.5.47**、TypeScript、Vite 8.4、Pinia 4.1、Vue Router 5.6 |
| 前端脚手架 | 官方 `npm create vue@latest`（`create-vue` 3.24，当前官方 Vue CLI；旧的 `@vue/cli` 已停止维护） |
| 实时通信 | 原生 WebSocket（JSON 控制帧 + Binary 语音帧） |
| 语音 | WebRTC Mesh、STUN/TURN、AudioWorklet、16 kHz PCM16LE 服务器中转 |
| 部署 | Go embed 单文件二进制、Docker 多阶段构建、Docker Compose、Nginx/Caddy、Vercel |

> 前端依赖使用最新主版本组合，`vue` 锁定为 `^3.5.42`，实际安装为 **3.5.47**；`vite` 为 **8.4.1**。

## 系统架构

```text
┌────────────────────────────── Browser ──────────────────────────────┐
│  Vue 3 + TS SPA                                                     │
│  ├── Router / Pinia / 页面与动效                                      │
│  ├── REST Client ───────────────┐                                   │
│  ├── WebSocket Client ──────────┼──────────────┐                    │
│  └── WebRTC Mesh / AudioWorklet │              │                    │
└─────────────────────────────────┼──────────────┼────────────────────┘
                                  │ HTTPS/JSON   │ WS/JSON + Binary
                         ┌────────▼──────────────▼─────────┐
                         │ Go / Gin                        │
                         │ ├── Auth (JWT + bcrypt)         │
                         │ ├── REST API / Admin API        │
                         │ ├── WebSocket Hub               │
                         │ │   ├── Room Manager           │
                         │ │   ├── Practice/Face Modes    │
                         │ │   ├── Game State Machine     │
                         │ │   ├── Voice Signaling        │
                         │ │   └── PCM Relay              │
                         │ └── Repository (GORM)            │
                         └──────────────┬──────────────────┘
                                        │ SQL
                              ┌─────────▼─────────┐
                              │ PostgreSQL        │
                              │ works/questions   │
                              │ users/matches ... │
                              └───────────────────┘

Browser A ─────── WebRTC P2P Audio ───────► Browser B
     │                                          │
     └──────── WS PCM fallback ──► Go Relay ─────┘
```

详细设计见 [架构文档](docs/ARCHITECTURE.md)。

## 功能清单

### 账号与权限

- 默认自动创建访客身份，不强制登录
- 访客可创建房间、练习、面对面 PK；访客数据不计入排行榜
- 注册 / 登录 / JWT 续用 / 退出
- 修改昵称、上传本地头像（不支持外链）
- IP 属地展示（省级 / 国家，数据库不可用时隐藏）
- 玩家 / 管理员角色，账号启用 / 停用
- 登录、注册限流；管理员接口二次鉴权
- 一次性 90 秒 WebSocket 票据，避免长期 JWT 出现在连接 URL

### 联机对局

- 创建房间（2–6 人、3–20 题、8–60 秒/题）
- 按篇目 / 题型 / 难度筛选出题范围
- 六位房间号加入、快速匹配、邀请链接
- 准备 / 取消准备 / 房主开始
- 断线重连：同一账号重连后自动回到原房间与当前题目
- 实时聊天与系统消息
- 答题进度广播、全员作答提前揭晓
- 服务器计时、自动下一题、掉线不暂停
- 成绩写入 `matches` / `match_players` / `match_answers`
- 排行榜、个人对战记录与胜率
- 公开玩家主页：从排行榜、房间玩家/聊天、面对面结果查看任意已注册玩家的资料与最近对局
- 单人练习：HTTP + PostgreSQL 会话，答对得分计入账号总得分，不写入排行榜对局
- 面对面 PK：左右双栏、同时答题、适配班级大屏与 1920×1080 投影
- 面对面默认访客对战不保存；任一方为正式账号时计入该账号对局轮次与总得分
- 面对面每题使用与房间相同的速度/连击计分
- 面对面双方完赛后都显示完成态；先答完的一侧可收起解析等待对手，重复点击“下一题”不会触发 404
- 大屏模式关闭动态模糊背景、全屏噪点与高成本阴影/过渡，降低高分屏核显占用
- 访客房间对局不写入 `matches`，访客练习完成后即清理

### 题目

- 兼容导入题库的 `实词`、`虚词`、`情境默写`、`内容理解` 等自由题型
- 管理员新增/编辑/删除作品与题目
- 选择题：四选项，服务端随机打乱，答案下标随选项重排
- 输入题：忽略空格、标点、英文大小写；支持多可接受答案
- 难度 1–3、发布 / 草稿状态
- 公开题库 API 不返回答案与解析

### 语音

- 麦克风权限申请与设备兼容提示
- P2P 优先，自动 ICE，连接失败 9 秒自动中转
- 手动“切换中转 / 重试 P2P”
- 静音、参与者音量波动、语音状态徽标
- 服务器中转帧限长、限速、只转发给同房间已开启语音的玩家

### 体验

- 清新薄荷绿视觉、柔和渐变、柔和玻璃卡片、轻盈动效
- 页面切换、卡片入场、选项揭晓、错误抖动、计分弹跳、彩带
- 双场景 BGM（大厅「轻松模式」/ 对局「答题时间」）与合成音效
- 支持替换音乐文件；音量与开关本地记忆
- `prefers-reduced-motion` 降级
- 移动端适配

## 快速开始

> 默认打开首页即为访客模式，不需要登录；访客可正常创建/加入房间、练习和面对面 PK，但战绩不会保存。管理员在 `/admin` 登录后台。



### 1. 环境要求

- Go **1.27+**
- Node.js **24+**（`create-vue` 当前要求；本项目在 Node 26 验证）
- PostgreSQL **12+**
- 现代浏览器：Chrome / Edge / Safari / Firefox 最新版（语音需要 HTTPS 或 localhost）

### 2. 配置

```bash
cd wenmo-arena
cp .env.example .env
```

编辑 `.env`：

```env
DATABASE_URL=postgresql://neondb_owner:<password>@ep-cold-star-bilzov78-pooler.c-5.ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require
JWT_SECRET=至少32位的随机字符串
ADMIN_USERNAME=admin
ADMIN_PASSWORD=请修改为强密码
SERVER_ADDR=:8088
```

> `.env` 当前连接 Neon PostgreSQL；迁移在启动时自动执行并记录到 `schema_migrations`。完整 SQL 已导出到 `backup/latest.sql`，也可导入 1panel 自建库。

### 3. 启动后端

```bash
go run ./cmd/server
# 或
make dev-server
```

启动时自动：

1. 连接 PostgreSQL；
2. 按文件名顺序执行 `migrations/*.sql`，使用 advisory lock 防止并发迁移；
3. 在管理员不存在时创建 `ADMIN_USERNAME` 账号；
4. 监听 `:8088`，同时提供 REST、WebSocket 与**内嵌在二进制里的前端**。

健康检查：

```bash
curl http://127.0.0.1:8088/api/health
# {"database":"up","online":0,"status":"ok"}
```

### 4. 启动前端开发服务器

```bash
cd web
npm install
npm run dev
```

访问 <http://127.0.0.1:5173>。Vite 已代理：

- `/api` → `http://127.0.0.1:8088`
- `/ws` → `ws://127.0.0.1:8088`
- `/audio` → `http://127.0.0.1:8088`

### 5. 生产构建（单文件二进制）

```bash
make build
./bin/wenmo-arena
```

`make build` 会：

1. 构建 Vue 前端；
2. 把 `web/dist` 同步到 `internal/webui/dist`；
3. 通过 `go:embed` 把 HTML、JS、CSS、音频、AudioWorklet 全部嵌入 Go 二进制；
4. 通过 `scripts/git_build_info.py` 读取最近 Git 提交与提交哈希，注入构建信息；
5. 生成 `bin/wenmo-arena`。

因此部署时**只需要一个二进制和 `.env`**，不需要携带 `web/dist`。可以用下面的方式验证：

```bash
mv web/dist /tmp/web-dist-backup
./bin/wenmo-arena
curl -I http://127.0.0.1:8088/      # 200，页面仍可访问
```

也可以单独刷新内嵌前端：

```bash
go generate ./internal/webui
go build -o bin/wenmo-arena ./cmd/server
```

如果希望临时使用外部前端目录（例如调试构建产物），设置：

```env
WEB_DIST=/absolute/path/to/dist
```

内置前端与外部目录共用同一套静态文件路由。

### 6. 前后端分离部署（可选）

后端可以只提供 API 与 WebSocket，由 Nginx/CDN 独立托管前端：

```env
# Go 服务
SERVE_WEB=false
ALLOWED_ORIGINS=https://game.example.com
# 可选：由前端 CI 将构建标识同步过来，用于旧页面自动刷新
FRONTEND_BUILD_ID=xxxx
```

```env
# 前端构建
VITE_SERVER_URL=https://api.example.com
# 或分别指定
# VITE_API_BASE=https://api.example.com/api
# VITE_WS_URL=wss://api.example.com/ws
```

`VITE_SERVER_URL` 会同时用于 API、WebSocket、`/uploads` 头像和 `/audio` 资源；
前端不再假设与后端同源。Nginx 只需把 `/api/`、`/ws`、`/uploads/`、`/audio/`
转发到 Go 服务（参考 `deploy/nginx.conf`）。架构细节见
[架构说明](docs/ARCHITECTURE.md)。

## 默认管理员

首次启动且数据库中不存在该用户名时自动创建：

```text
用户名：admin
密码：Wenmo@2026
```

**请立即修改**。`ADMIN_PASSWORD` 只在创建时使用，之后修改环境变量不会覆盖已有密码。可在数据库中生成 bcrypt 哈希后更新：

```bash
# 示例：使用 htpasswd 或任意 bcrypt 工具生成 $2a$... 哈希后
UPDATE users SET password_hash='<bcrypt-hash>' WHERE username='admin';
```

## 对局规则与计分

1. 房主创建房间并设定人数、题量、时限、篇目/题型/难度范围。
2. 至少 2 人、所有在线玩家准备后，房主开始。
3. 服务端随机抽题；选择题选项会再次洗牌，答案下标随之映射。
4. 每题倒计时结束或全员作答后揭晓；揭晓展示 5 秒后进入下一题。
5. 答案由服务端判定，客户端在揭晓前拿不到答案。

计分公式（仅答对时）：

```text
得分 = 100
     + round(45 × 剩余时间比例)      # 速度加成 0–45
     + 难度 × 10                      # 难度加成 10/20/30
     + min(当前连对, 4) × 10          # 连对加成 0–40
```

- 答错不扣分，连对清零。
- 同分时依次比较：答对题数 → 累计作答耗时（更少者优先）→ 入房时间。
- 第一名记 1 个胜局；所有玩家累计总积分与对局数。
- 分数与逐题记录分别写入 `matches`、`match_players`、`match_answers`。

## 语音方案

### P2P 优先

- 玩家点击“开启语音”后，通过 WS 发送 `voice_join`。
- 服务端广播 `voice_roster`（参与者、房间槽位、当前线路）。
- 客户端通过 `voice_signal` 转发 SDP / ICE，建立 WebRTC Mesh。
- 用户 ID 较小的一方发起 offer，避免双方同时协商。
- 使用浏览器回声消除、降噪与自动增益。

### 服务器中转兜底

- 9 秒内未与全部参与者建立连接，或 `connectionState=failed`，客户端自动调用 `voice_mode` 切换到 `relay`。
- 也支持手动切换与重试 P2P。
- 中转采集链路：麦克风 → AudioWorklet（16 kHz / 单声道 / 20 ms）→ PCM16LE → WebSocket Binary → Go 广播。
- 帧头 10 字节：

```text
0  1  2  3     4..7        8     9        10..
V  M  v  slot  seq(LE)     flags reserved PCM16LE mono
```

- 单帧约 650 字节；服务端只改写发送者槽位，不解码音频；单帧上限默认 4 KB、70 帧/秒。
- 同一房间内仅转发给开启语音的玩家。

> 服务器中转不依赖 TURN。若配置了 `TURN_URL`，也会作为额外 ICE 候选提供给 WebRTC。语音完整说明见 [VOICE.md](docs/VOICE.md)。

## 题库与数据库

当前数据库（2026-12-19）有 **585 部作品 / 26,426 道题**，覆盖语文、数学、英语、物理、化学、生物、地理七科：

- 原有语文题库（69 部作品、2,714 题）和英语分级词汇（7 部作品、14,624 题）继续保留；
- 从 `cn-math-taxonomy` 导入初中及以上题目 **9,088 道**，按「学科 + 章」聚合为 509 部作品；
- `works`：作品/章；`questions`：题目、选项、答案、解析、图形、指纹
- 新增业务表：`users`、`matches`、`match_players`、`match_answers`
- 新增列（不破坏导入）：`difficulty`、`status`、`source`、`created_by`、`updated_at`、`answer_accept`、
  `external_id`、`figure`、`option_figures`、`hide_choice_text`

迁移文件位于 [`migrations/0001_init.sql`](migrations/0001_init.sql) 起的 `migrations/`，使用 `schema_migrations` 记录版本。外部题库的来源、授权、映射和重新导入方法见 [TAXONOMY_IMPORT.md](docs/TAXONOMY_IMPORT.md)；其数据使用 CC BY-NC 4.0，商业使用需另行授权，见 [许可证说明](docs/CN_MATH_TAXONOMY_LICENSE.txt)。

- 作品指纹保持 `sha1(title|book)`
- 题目指纹保持 `sha1(work_id|question)`
- 管理员创建/编辑题目时同步维护指纹与 `works.question_count`
- 公开题库端点绝不返回 `answer_index` / `answer_text` / `explanation`

详见 [DATABASE.md](docs/DATABASE.md)。数据访问统一通过 GORM 连接池；迁移仍使用版本化 SQL。

## 目录结构

```text
wenmo-arena/
├── cmd/server/                  # 仅负责启动、迁移、信号处理
├── internal/
│   ├── server/                  # 组装层：路由、静态资源、模块注册
│   ├── httpx/                   # 共享 HTTP 内核：鉴权、限流、响应、依赖容器
│   ├── modules/                 # 按业务边界拆分的后端模块
│   │   ├── account/             # 注册登录、邮箱、会话、个人资料、头像
│   │   ├── catalog/             # 学科、题库、作品、公开题目
│   │   ├── practice/            # 单人练习
│   │   ├── duel/                # 面对面 PK
│   │   ├── admin/               # 后台：作品/题目/用户/公告/安全事件
│   │   ├── system/              # 配置、健康检查、排行榜、公告
│   │   └── realtime/            # WebSocket Hub、房间、语音中转
│   ├── modes/                   # 练习/对战共享的出题与判分规则
│   ├── models/                  # 领域 DTO
│   ├── store/                   # GORM 数据访问与迁移执行器
│   ├── auth/ config/ iploc/ mailer/  # 可复用基础服务
│   └── webui/                   # go:embed 前端构建产物（可选）
├── migrations/                  # 嵌入式 SQL 迁移
├── web/                         # Vue 3 + TS 前端（可独立部署）
│   ├── public/audio/            # BGM 与 AudioWorklet
│   └── src/
│       ├── api/                 # client + auth/catalog/practice/duel/admin
│       ├── config/              # 独立部署时的 API/WS/资源地址
│       ├── types/               # 按领域拆分的类型定义
│       ├── components/          # common/layout/user/game/voice/media/notices
│       ├── features/            # 页面 + 页面组件 + 组合式函数
│       │   └── room/            # RoomView.vue + composables/useRoom.ts
│       ├── stores/              # Pinia：auth / room / voice / ui
│       ├── lib/                 # Socket / 音乐 / 音效
│       └── styles/              # base/theme/views/components/features
├── deploy/                      # Nginx / systemd 部署样例
├── docs/                        # 架构、协议、语音、API、部署、数据库
├── Dockerfile
├── docker-compose.yml
├── vercel.json                  # 整站 Vercel 入口
├── scripts/vercel-build.sh      # Vercel 构建脚本
├── .vercelignore
├── Makefile
└── .env.example
```

## 测试与质量

```bash
# Go 单元测试
go test ./...

# 前端类型检查 + 生产构建
cd web && npm run type-check && npm run build

# Go vet + lint
go vet ./...
cd web && npm run lint
```

本次交付已实际验证：

- PostgreSQL 18.7 迁移成功，语文 69 部作品 / 2714 道题、英语 7 级 / 14624 道词义题可读；
- 两个真实 WebSocket 客户端创建房间、准备、开始、3 题对局、揭晓、结算；
- 选择题正确选项洗牌与输入题多答案判分（330 分用例）；
- 语音信令转发与 Binary 中转帧广播；
- 访客自动进入、访客创建房间、访客练习与访客面对面；
- 单人练习与左右双栏面对面 PK 的 HTTP 会话、判分、同时答题与结算；
- 语文 / 英语科目选择、英语 7 级筛选（高级包含低级）、英语练习 / 面对面 / 房间出题；
- 英语词义题 14,624 道，四选一选项由同级别词义、词性、相似汉字生成；
- 两个 Chromium 实例 **WebRTC P2P 连接成功**；
- 手动切换服务器中转后，PCM 音频帧端到端播放无控制台错误；
- 将 `web/dist` 移走后，单文件二进制仍能正常返回首页与静态资源；
- 移动端 390px 布局无横向溢出；
- Vercel 环境返回 `realtimeEnabled=true`，在线房间与语音入口保持开放；
- 公告发布/大厅展示、邮箱绑定与一次性密码重置；
- IP 属地离线库自动下载、校验、缓存与失败降级；
- 静态资源长期缓存、`buildId` 版本检测与自动刷新；
- 全站 WebSocket 延迟显示、公开玩家主页、面对面计入总对局次数；
- 请求频率熔断触发自动封禁，安全事件写入后台；
- Neon 数据库迁移、完整 SQL 导出与 1panel 导入文件。

## Docker 部署

```bash
cp .env.example .env
# 修改 DATABASE_URL / JWT_SECRET / ADMIN_PASSWORD
docker compose up -d --build
```

默认映射 `http://服务器:8088`。容器内部服务监听 `:8080`，使用非 root 用户，内置健康检查。数据库仍使用 `.env` 中配置的外部 PostgreSQL。

反向代理（Nginx）示例：

```nginx
server {
    listen 443 ssl http2;
    server_name quiz.example.com;

    location / {
        proxy_pass http://127.0.0.1:8088;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location /ws {
        proxy_pass http://127.0.0.1:8088;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_read_timeout 3600s;
    }
}
```

> 麦克风仅在 HTTPS 或 localhost 下可用。生产环境务必启用 TLS。
> 若由 Nginx 传递客户端 IP，请设置 `TRUSTED_PROXIES`，否则 Gin 会忽略 `X-Forwarded-For`。

更多内容见 [DEPLOYMENT.md](docs/DEPLOYMENT.md)。

## Vercel 部署

仓库已包含：

- 根目录 [`vercel.json`](vercel.json)：短命令入口，调用构建脚本；
- [`scripts/vercel-build.sh`](scripts/vercel-build.sh)：安装依赖、构建前端、复制 `go:embed`、编译 Go 函数；
- [`web/vercel.json`](web/vercel.json)：仅前端静态部署时的 SPA fallback；
- [`.vercelignore`](.vercelignore)；
- [Vercel 部署文档](docs/VERCEL.md)。

### 整站模式

Vercel 导入仓库，Root Directory 保持根目录，配置 `DATABASE_URL`、`JWT_SECRET`、`ADMIN_PASSWORD` 即可。

```text
Vercel → Go 函数
  ├── 登录 / 题库 / 排行榜 / 管理后台
  ├── 在线房间 / WebSocket
  ├── 单人练习
  ├── 面对面 PK
  └── P2P / 服务器中转语音
```

Vercel Functions 已支持 WebSocket，整站模式会返回 `realtimeEnabled=true`，所有功能默认开放。连接会在 Function 最大时长（通常 300 秒）后关闭，前端会自动重连；长时间语音房间或严格的多实例房间共享建议使用独立 Go 后端。详见 [VERCEL.md](docs/VERCEL.md)。

### 推荐生产模式：静态前端 + 独立 Go 后端

如果对局时间较长，或需要稳定支持多实例扩容，可以使用静态前端 + 独立 Go 服务：

```text
Vercel（web/ 静态前端） ── WSS/HTTPS ──► 独立 Go 服务（房间 + 语音）
```

Vercel Root Directory 选择 `web`，配置：

```env
VITE_API_BASE=https://api.example.com/api
VITE_WS_URL=wss://api.example.com/ws
```

并在 Go 服务的 `ALLOWED_ORIGINS` 中加入 Vercel 域名。

## 邮箱与安全配置

密码重置需要配置 SMTP（587 STARTTLS）：

```env
APP_BASE_URL=https://your-domain.com
SMTP_HOST=smtp.example.com
SMTP_PORT=587
SMTP_USERNAME=noreply@example.com
SMTP_PASSWORD=...
MAIL_FROM=noreply@example.com
```

未配置 SMTP 时，重置链接会写入服务端日志，方便本地验证；生产环境请配置发件服务。

账号绑定邮箱需要当前密码。访客不能绑定邮箱。

## IP 属地配置

默认启用，服务启动后自动从 jsDelivr / GitHub 下载 `ip2region_v4.xdb`（约 11 MB）到 `IP_DB_PATH`，校验通过后才替换旧库。库文件按 `IP_DB_MAX_AGE` 定期更新；下载失败会按退避策略重试，期间页面不显示 IP 属地，登录、答题、房间、语音等功能均不受影响。

```env
IP_LOCATION_ENABLED=true
IP_DB_PATH=data/ip2region_v4.xdb
# IP_DB_URLS=https://fastly.jsdelivr.net/gh/lionsoul2014/ip2region@master/data/ip2region_v4.xdb
IP_DB_MAX_AGE=168h
```

服务端只保存最近一次请求 IP（`users.last_ip`），不会把原始 IP 下发给客户端；页面只展示省份或国家。IPv6 地址暂不展示属地。IP 数据来自 [ip2region](https://github.com/lionsoul2014/ip2region)（Apache-2.0）。

## 英语词汇数据

英语词库来自 [english-vocabulary](https://github.com/KyleBing/english-vocabulary)（BSD-3-Clause，完整许可见 [ENGLISH_VOCAB_LICENSE.txt](docs/ENGLISH_VOCAB_LICENSE.txt)），导入时只取单词、词性和释义，使用同级别词汇的释义生成干扰项。数据按 `初中 → 高中 → 四级 → 六级 → 考研 → 托福 → SAT` 分为 7 级，等级筛选使用 `level_rank <= maxLevel`，因此高级别会自动包含低级别。

- 数据表：`subjects`（科目）、`subject_levels`（级别）、`works.subject/level_rank/level_name`
- 题目：`questions` 中 `qtype='英语词汇'`，题型为选择题，单词为题干，四个释义为选项
- 详细 API 见 [HTTP API](docs/API.md)

## 数据库导出（1panel 迁移）

已导出当前生产数据库的完整 SQL：

- [backup/latest.sql](backup/latest.sql)
- [backup/wenmo-arena-20261212.sql](backup/wenmo-arena-20261212.sql)
- [backup/wenmo-arena-20261211.sql](backup/wenmo-arena-20261211.sql)（历史版本）
- [backup/wenmo-arena-20261210.sql](backup/wenmo-arena-20261210.sql)（历史版本）
- [backup/wenmo-arena-20261209.sql](backup/wenmo-arena-20261209.sql)（历史版本）

包含表结构、迁移记录（0001–0014）、正式账号与临时访客、七科题库、对局和公告。1panel 中新建 PostgreSQL 数据库后直接导入 `latest.sql`，把 `.env` 的 `DATABASE_URL` 指向新库即可；头像文件需另外复制 `UPLOAD_DIR/avatars/`。详细步骤见 [backup/README.md](backup/README.md)。

## 文档索引

- [架构设计](docs/ARCHITECTURE.md)
- [HTTP API](docs/API.md)
- [WebSocket 协议](docs/PROTOCOL.md)
- [语音链路](docs/VOICE.md)
- [数据库结构](docs/DATABASE.md)
- [部署运维](docs/DEPLOYMENT.md)
- [Prometheus 监控](docs/PROMETHEUS.md)
- [API + WebSocket 压测工具](docs/LOADTEST.md)
- [防刷分与风控改造](docs/ANTI_CHEAT.md)
- [OAuth / Casdoor 登录](docs/OAUTH.md)
- [防刷分勘察记录](SURVEY.md)
- [Vercel 部署](docs/VERCEL.md)
- [1panel 数据迁移](backup/README.md)

## 安全注意事项

- 修改默认管理员密码；生产环境使用强随机 `JWT_SECRET`（≥32 字符）。
- `.env` 包含数据库密码，已被 `.gitignore` / `.dockerignore` 排除，请勿提交。
- 公开题目 API 不返回答案；对局答案只随揭晓事件下发。
- WebSocket 使用一次性短时票据；连接日志不记录查询串。
- 登录/注册、聊天、语音帧均有进程内限流。
- 本项目使用 localStorage 保存 JWT，若面向公网高安全场景，建议改为 HttpOnly Cookie + CSRF 防护。
- 服务器中转语音为明文 PCM，请始终在 HTTPS/WSS 下部署；如需端到端加密可替换为插入式 SFU/Opus 方案。

## 常见问题

**Q：为什么前端项目里没有 `@vue/cli`？**
A：`@vue/cli` 已停止维护。当前官方推荐且实际使用的脚手架是 `npm create vue@latest`（`create-vue`），它会安装最新 Vue 3.5.x + Vite。项目即由该 CLI 创建并继续开发。

**Q：语音没有声音？**
A：确认使用 HTTPS/localhost；在地址栏允许麦克风；先点“开启语音”；若显示“P2P 连接中”超过 9 秒会自动切换服务器中转。浏览器自动播放策略也可能要求先与页面交互。

**Q：房间刷新后会丢吗？**
A：不会。同一账号重连后服务端自动将其挂回原房间和当前题目；语音需要重新开启。

**Q：能否使用 CDN 托管前端？**
A：可以。设置 `SERVE_WEB=false` 后把 `web/dist` 单独部署到 CDN，前端配置 `VITE_SERVER_URL`（或 `VITE_API_BASE` / `VITE_WS_URL`），后端配置 `ALLOWED_ORIGINS`。也可以保留默认模式，让一个二进制自带全部资源。

**Q：音乐/音效怎么替换？**
A：替换 `web/public/audio/lobby.wav` 与 `game.wav`，或在 `web/src/lib/music.ts` 修改路径。详见 [audio README](web/public/audio/README.md)。

**Q：如何新增管理员？**
A：在管理后台将玩家角色改为“管理员”，或直接更新 `users.role='admin'`。

## 致谢

- 现有语文题库与导入结构由用户的 `extract_pg.py` 生成；
- 数学、英语、物理、化学、生物扩展题目来自 [cn-math-taxonomy](https://github.com/xiaoyang111222/cn-math-taxonomy)，按 CC BY-NC 4.0 授权使用；
- WebSocket 读写泵、心跳、房间广播与重连思路参考了同目录 `fight-the-landlord` 的工程实践，本项目为独立实现并针对答题场景重写；
- 视觉使用系统内置中文字体回退，不依赖外部字体 CDN。

---

**愿每一次答题，都有好成绩。**
