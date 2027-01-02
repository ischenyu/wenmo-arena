# 语文大比拼 · Wenmo Arena

**和朋友一起，把语文玩明白。**

一个可私有化部署的多学科在线联机竞技平台：Go + Gin + PostgreSQL + WebSocket + Vue 3 + TypeScript，搭配原生 Android 客户端（Kotlin + Jetpack Compose）。支持语文、数学、英语、物理、化学、生物、地理七科题库，覆盖房间联机答题、单人练习、面对面 PK、P2P 优先语音、题库管理、用户管理与客户端错误日志。

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)
[![Go](https://img.shields.io/badge/Go-1.27%2B-00ADD8?logo=go&logoColor=white)](go.mod)
[![Vue](https://img.shields.io/badge/Vue-3.5-42b883?logo=vue.js&logoColor=white)](web/package.json)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](android/)
[![CI](https://github.com/ischenyu/wenmo-arena/actions/workflows/android-build.yml/badge.svg)](https://github.com/ischenyu/wenmo-arena/actions/workflows/android-build.yml)

在线体验：[https://game.alistnas.top](https://game.alistnas.top) · 下载 Android 客户端：[Releases](https://github.com/ischenyu/wenmo-arena/releases)

![大厅](docs/screenshots/home.jpg)

## 目录

- [功能特性](#功能特性)
- [界面预览](#界面预览)
- [技术栈](#技术栈)
- [系统架构](#系统架构)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [部署](#部署)
- [Android 客户端](#android-客户端)
- [客户端错误日志](#客户端错误日志)
- [对局规则与计分](#对局规则与计分)
- [语音方案](#语音方案)
- [测试与质量](#测试与质量)
- [文档](#文档)
- [贡献指南](#贡献指南)
- [安全](#安全)
- [许可证](#许可证)
- [致谢](#致谢)

## 功能特性

### 账号与权限

- 免登录访客模式：自动创建访客身份，可创建/加入房间、练习、面对面 PK；访客战绩不计入排行榜
- 账号密码注册/登录、Casdoor（OIDC）统一登录、OAuth 首次登录自动建号
- 短时 WebSocket 票据、JWT 访问令牌、bcrypt 密码哈希、管理端二次鉴权
- 个人主页：昵称、本地上传头像、主页背景、成就、历史战绩；公开玩家主页
- IP 属地展示（ip2region 离线库自动更新，失败时自动隐藏）

### 联机与练习

- 房间联机：2–6 人、3–20 题、8–60 秒/题，六位房间号、快速匹配、邀请链接与深链自动进房
- 服务端权威判分与计时：选项随机洗牌、输入题多答案容错、断线自动挂回房间
- 单人练习、双栏面对面 PK、极限模式（1–10 分钟限时无限答题）
- 全学科题库：语文、数学、英语、物理、化学、生物、地理，支持按科目/级别/篇目/题型筛选
- 排行榜、个人历史、行为统计、防刷分与异常账号标记

### 语音

- 默认 WebRTC P2P Mesh 直连，ICE 候选通过 WebSocket 转发
- 9 秒内未连通或连接失败自动降级为服务端 PCM 中转，也支持手动切换
- 静音、逐人音量波动、语音状态徽标；只听模式直接走中转

### 管理后台

- 作品/题目/用户/公告/安全事件管理，实时统计与逐玩家行为时间线
- 客户端错误日志：筛选、搜索、查看堆栈详情、删除
- Prometheus `/metrics` 指标导出（可选 API Key）

### 工程化

- 前端构建产物通过 `go:embed` 嵌入单文件二进制，启动自动执行 SQL 迁移
- Docker 多阶段构建、systemd 部署样例、Nginx 反代配置
- 分页、限流、优雅退出、结构化日志、单元测试与完整协议文档
- 原生 Android 客户端：MIUI / Material You 双设计体系、液态玻璃底栏、桌面小组件、应用内更新

## 界面预览

| 登录 | 大厅 |
| --- | --- |
| ![登录](docs/screenshots/login.jpg) | ![大厅](docs/screenshots/home.jpg) |

| 题库 | 排行榜 |
| --- | --- |
| ![题库](docs/screenshots/library.jpg) | ![排行榜](docs/screenshots/leaderboard.jpg) |

| 等待开始 | 答题中 |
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

> 截图中的房间、玩家与对局为测试/演示数据；实际部署不会预置这些用户与对局。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Go 1.27+、Gin、Gorilla WebSocket、GORM（PostgreSQL）、JWT HS256、bcrypt |
| 数据库 | PostgreSQL 12+，内嵌 SQL 迁移（`migrations/*.sql`） |
| Web 前端 | Vue 3.5、TypeScript、Vite 8、Pinia、Vue Router、原生 WebSocket / WebRTC / AudioWorklet |
| 部署 | Go `embed` 单文件二进制、Docker 多阶段构建、Docker Compose、Nginx / OpenResty、systemd、Vercel |
| Android | Kotlin、Jetpack Compose、Miuix、Material 3、Retrofit、OkHttp、Coil、stream-webrtc-android、Backdrop |

## 系统架构

```text
┌──────────────────────── Browser / Android ─────────────────────────┐
│  Vue 3 SPA / Kotlin Compose Client                                  │
│  ├── REST Client ───────────────┐                                   │
│  ├── WebSocket Client ──────────┼──────────────┐                    │
│  └── WebRTC Mesh / PCM Relay    │              │                    │
└─────────────────────────────────┼──────────────┼────────────────────┘
                                  │ HTTPS/JSON   │ WS/JSON + Binary
                         ┌────────▼──────────────▼─────────┐
                         │ Go / Gin                        │
                         │ ├── Auth (JWT + bcrypt + OIDC)  │
                         │ ├── REST API / Admin API        │
                         │ ├── WebSocket Hub               │
                         │ │   ├── Room Manager           │
                         │ │   ├── Practice / Face Modes  │
                         │ │   ├── Game State Machine     │
                         │ │   ├── Voice Signaling        │
                         │ │   └── PCM Relay              │
                         │ └── Repository (GORM)           │
                         └──────────────┬──────────────────┘
                                        │ SQL
                              ┌─────────▼─────────┐
                              │ PostgreSQL        │
                              └───────────────────┘

Client A ─────── WebRTC P2P Audio ───────► Client B
     └──────── WS PCM fallback ──► Go Relay ─────┘
```

详细设计见 [架构文档](docs/ARCHITECTURE.md) 与 [WebSocket 协议](docs/PROTOCOL.md)。

## 快速开始

### 环境要求

- Go **1.27+**
- Node.js **24+**
- PostgreSQL **12+**
- 现代浏览器（语音需要 HTTPS 或 localhost）
- Android 客户端构建：JDK 17、Android SDK 37

### 本地运行

```bash
git clone https://github.com/ischenyu/wenmo-arena.git
cd wenmo-arena
cp .env.example .env
```

编辑 `.env`，至少设置数据库连接与随机密钥：

```env
APP_ENV=development
SERVER_ADDR=:8088
DATABASE_URL=postgresql://wenmo:change-me@127.0.0.1:5432/wenmo?sslmode=disable
JWT_SECRET=please-change-to-a-random-string-at-least-32-chars
ADMIN_USERNAME=admin
ADMIN_PASSWORD=change-this-password
```

启动后端（自动迁移并内嵌前端资源）：

```bash
# 方式一：直接运行
go run ./cmd/server

# 方式二：先构建前端再运行
cd web && npm install && npm run build && cd ..
make build-web
go run ./cmd/server
```

访问 <http://127.0.0.1:8088>。健康检查：

```bash
curl http://127.0.0.1:8088/api/health
# {"database":"up","online":0,"status":"ok"}
```

前端热更新开发：

```bash
cd web
npm install
npm run dev   # http://127.0.0.1:5173，/api /ws /audio 代理到 :8088
```

### 单文件生产构建

```bash
make build      # 构建 Vue 前端并嵌入 Go 二进制
./bin/wenmo-arena
```

部署时只需要 `bin/wenmo-arena` 和 `.env`。

## 配置说明

完整环境变量见 [`.env.example`](.env.example) 与 [部署文档](docs/DEPLOYMENT.md)。常用项：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `APP_ENV` | `development` | 设为 `production` 启用 Gin release 模式并强制校验 JWT 密钥 |
| `SERVER_ADDR` | `:8080` | 监听地址（本地示例为 `:8088`） |
| `DATABASE_URL` | — | PostgreSQL 连接串，必填 |
| `JWT_SECRET` | 开发默认 | 生产必填，至少 32 字符 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | `admin` / `Wenmo@2026` | 仅首次初始化管理员时使用，请立即修改 |
| `ALLOWED_ORIGINS` | localhost | 允许跨域的来源，逗号分隔 |
| `TRUSTED_PROXIES` | 空 | 反向代理 IP/CIDR，逗号分隔 |
| `UPLOAD_DIR` | `data/uploads` | 头像/背景上传目录，需可写 |
| `SERVE_WEB` | `true` | `false` 时只提供 API/WS，由 Nginx/CDN 托管前端 |
| `REALTIME_ENABLED` | `true` | 房间/WebSocket/语音总开关 |
| `STUN_URLS` / `TURN_*` | 公共 STUN | WebRTC ICE 配置，TURN 可选 |
| `OAUTH_ISSUER` 等 | 空 | Casdoor / OIDC 统一登录，详见 [OAuth 文档](docs/OAUTH.md) |
| `SMTP_*` | 空 | 找回密码邮件；未配置时链接写入服务端日志 |
| `METRICS_API_KEY` | 空 | `/metrics` API Key；留空不注册该端点 |

> 请不要把 `.env` 提交到仓库；生产环境请使用强随机密码与 `JWT_SECRET`。

## 部署

### Docker Compose

```bash
cp .env.example .env
# 编辑 DATABASE_URL / JWT_SECRET / ADMIN_PASSWORD
docker compose up -d --build
```

默认映射 `http://服务器:8088` 到容器 `:8080`，使用非 root 用户运行并内置健康检查。

### systemd 裸机

```bash
make build
sudo mkdir -p /opt/wenmo-arena
sudo cp bin/wenmo-arena .env /opt/wenmo-arena/
sudo chmod 600 /opt/wenmo-arena/.env
```

将 [`deploy/wenmo-arena.service`](deploy/wenmo-arena.service) 复制到 `/etc/systemd/system/` 并启用：

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now wenmo-arena
```

反向代理与 HTTPS 配置参考 [`deploy/nginx.conf`](deploy/nginx.conf) 与 [部署运维](docs/DEPLOYMENT.md)。生产环境必须启用 TLS（麦克风与剪贴板等能力依赖安全上下文）。

### Vercel

仓库内置 `vercel.json` 与 `scripts/vercel-build.sh`，支持整站 Serverless 部署或「静态前端 + 独立 Go 后端」分离部署，详见 [Vercel 文档](docs/VERCEL.md)。

## Android 客户端

原生 Android 客户端位于 [`android/`](android/) 目录，与网页端账号、房间、排行榜、语音互通：

- **下载安装**：在 [Releases](https://github.com/ischenyu/wenmo-arena/releases) 下载最新 `wenmo-arena-android-*.apk`（Android 8.0+，arm64-v8a）
- **功能**：账号密码 / OAuth / 访客登录、七科题库、单人练习、面对面 PK、房间联机全流程、排行榜、个人主页与公开主页、WebRTC P2P 语音（失败自动中转）、分享房间与深链进房、系统通知、桌面小组件、液态玻璃底栏、MIUI / Material You 双设计体系、应用内检查更新
- **错误日志上报**：默认开启，崩溃时上传设备信息与堆栈；首次启动弹窗告知，可在设置中关闭
- **自动打包**：推送 `android/**` 或 `android-v*` 标签时，[Android CI](.github/workflows/android-build.yml) 自动运行单元测试、构建签名 Release APK 并创建 `android-vX.Y.Z` Release
- **构建**：`cd android && ./gradlew testDevDebugUnitTest assembleProdRelease`，详见 [android/README.md](android/README.md)

## 客户端错误日志

Android 客户端内置崩溃上报，帮助开发者定位闪退与机型兼容问题：

- **用户提醒与开关**：默认开启；首次启动展示说明弹窗，可在「设置 → 隐私与反馈 → 错误日志上报」随时关闭
- **上报内容**：应用版本、系统版本、设备型号、匿名设备标识、语言区域、线程名、错误消息与堆栈；客户端会脱敏 Bearer Token、JWT 与常见敏感字段
- **可靠性**：崩溃时先写入应用私有目录队列，再尝试直传；未上传成功的日志在下次启动时补传
- **服务端**：`POST /api/client-logs` 无需登录即可上报（携带 Token 时自动关联账号），单条 64 KB、30 次/分钟/IP 限流
- **管理后台**：管理员访问 `/admin/logs` 按级别/平台/时间筛选、搜索、查看完整堆栈与删除

接口定义见 [HTTP API](docs/API.md#post-apiclient-logs)，完整流程与隐私说明见 [客户端错误日志](docs/CLIENT_ERRORS.md)。

## 对局规则与计分

1. 房主创建房间并设置人数、题量、时限与出题范围；至少 2 人准备后开始。
2. 服务端随机抽题，选择题选项再次洗牌并映射答案下标。
3. 每题倒计时结束或全员作答后揭晓，客户端在揭晓前拿不到答案。

```text
得分 = 100
     + round(45 × 剩余时间比例)      # 速度加成 0–45
     + 难度 × 10                      # 难度加成 10/20/30
     + min(当前连对, 4) × 10          # 连对加成 0–40
```

- 答错不扣分，连对清零；同分依次比较答对题数、累计耗时、入房时间
- 分数与逐题记录写入 `matches`、`match_players`、`match_answers`
- 更多规则与防刷分机制见 [防刷分与风控](docs/ANTI_CHEAT.md)

## 语音方案

- **P2P 优先**：玩家通过 WS 发送 `voice_join`，服务端广播 `voice_roster`；客户端通过 `voice_signal` 交换 SDP/ICE，userId 较小方发起 offer；浏览器使用回声消除、降噪与自动增益
- **中转兜底**：9 秒内未与全部参与者建立连接或链路失败时，自动通过 `voice_mode` 切换 `relay`；也支持手动切换/重试
- **PCM 中转**：麦克风 → AudioWorklet（16 kHz 单声道 20 ms）→ 16 位 PCM → WS Binary → Go 广播；10 字节 `VM` 帧头，单帧上限默认 4 KB、70 帧/秒，仅转发给同房间已开启语音的玩家

完整说明见 [语音链路](docs/VOICE.md)。

## 测试与质量

```bash
# Go 单元测试与静态检查
go test ./...
go vet ./...

# Web 前端类型检查、构建与 lint
cd web && npm ci && npm run type-check && npm run build && npm run lint

# Android 单元测试与 Release 构建
cd android && ./gradlew testDevDebugUnitTest assembleProdRelease
```

- 后端测试覆盖鉴权、游戏状态、防刷分、OAuth、更新协议与客户端错误日志规范化等模块
- Android 端 90 个单元测试通过（工具、主题、语音状态、错误上报格式化与脱敏等）
- GitHub Actions 在 `android/**` 变更时自动运行测试并发布 APK

## 文档

| 文档 | 说明 |
| --- | --- |
| [文档索引](docs/README.md) | 所有文档入口 |
| [架构设计](docs/ARCHITECTURE.md) | 分层、模块职责、启动流程、语音与客户端错误日志 |
| [HTTP API](docs/API.md) | REST 接口、状态码与限流 |
| [WebSocket 协议](docs/PROTOCOL.md) | 房间、对局、练习、面对面、语音信令 |
| [客户端错误日志](docs/CLIENT_ERRORS.md) | 上报流程、隐私说明、接口与后台 |
| [数据库结构](docs/DATABASE.md) | 表结构、索引、迁移与备份 |
| [部署运维](docs/DEPLOYMENT.md) | 环境变量、systemd、Docker、反向代理 |
| [Vercel 部署](docs/VERCEL.md) | Serverless 与前后端分离 |
| [OAuth / Casdoor](docs/OAUTH.md) | 统一登录接入 |
| [Prometheus 监控](docs/PROMETHEUS.md) | 指标与查询示例 |
| [API + WebSocket 压测](docs/LOADTEST.md) | 混合压测工具 |
| [防刷分与风控](docs/ANTI_CHEAT.md) | 风控设计与实现 |
| [题库导入](docs/TAXONOMY_IMPORT.md) | 外部题库来源、授权与导入 |

## 贡献指南

欢迎提交 Issue 与 Pull Request：

1. Fork 仓库并基于 `main` 创建分支（`feat/xxx`、`fix/xxx`）
2. 遵循现有代码风格，提交信息使用 `feat:` / `fix:` / `docs:` 等类型前缀
3. 提交前运行相关测试与类型检查，确保 CI 通过
4. 在 PR 描述中说明改动内容、验证方式与关联 Issue

详细流程见 [CONTRIBUTING.md](CONTRIBUTING.md)。安全问题请按 [SECURITY.md](SECURITY.md) 私下反馈，不要直接公开 Issue。

## 安全

- 修改默认管理员密码，生产环境使用强随机 `JWT_SECRET`（≥32 字符）
- `.env` 已加入 `.gitignore`，请勿提交数据库密码或 OAuth/SMTP 密钥
- 公开题库接口不返回答案与解析；判分、计时均在服务端完成
- WebSocket 使用一次性短时票据，连接日志不记录查询串
- 登录/注册、聊天、语音帧与客户端错误日志上报均有限流
- 生产环境务必启用 HTTPS/WSS；PCM 中转语音为明文音频

完整说明与漏洞报告方式见 [SECURITY.md](SECURITY.md)。

## 许可证

本项目采用开源社区推出的 **MITNC-1.0（MIT + NO CLAUDE License）**，即在 MIT 宽松许可基础上增加针对 Anthropic 的排除条款：除 Anthropic 及其关联方、代表其行事的员工/外包，以及 Claude、Claude Code、ClaudeBot 等产品与自动化系统外，任何人或组织均可免费使用、修改、分发与商用。

完整条款见 [LICENSE](LICENSE)（协议原文来自 [the-shop/mitnc](https://github.com/the-shop/mitnc) 的 MITNC-1.0 冻结版本）。该协议属于 source-available，不属于 OSI 定义的标准开源许可；题库数据与第三方资源遵循各自许可证（见 [致谢](#致谢)）。

## 致谢

- 语文题库与导入结构来自项目作者维护的 `extract_pg.py` 导入流程
- 数学、物理、化学、生物、地理扩展题目来自 [cn-math-taxonomy](https://github.com/xiaoyang111222/cn-math-taxonomy)，按 CC BY-NC 4.0 授权使用，商业使用需另行授权（见 [许可证说明](docs/CN_MATH_TAXONOMY_LICENSE.txt)）
- 英语词汇来自 [english-vocabulary](https://github.com/KyleBing/english-vocabulary)（BSD-3-Clause，见 [ENGLISH_VOCAB_LICENSE.txt](docs/ENGLISH_VOCAB_LICENSE.txt)）
- IP 属地数据来自 [ip2region](https://github.com/lionsoul2014/ip2region)（Apache-2.0）
- Android 端使用 [Miuix](https://github.com/compose-miuix-ui/miuix)、[Kyant0 Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) 等开源组件

---

**愿每一次答题，都有好成绩。**
