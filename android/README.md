# WenmoArena Android（语文大比拼）

Kotlin + Jetpack Compose + [Miuix](https://compose-miuix-ui.github.io/miuix/zh_CN) 原生 Android 客户端，对接 [wenmo-arena](https://github.com/ischenyu/wenmo-arena) 服务端（默认部署地址 https://game.alistnas.top）。

## 当前状态：v0.9.0（错误日志上报 + 隐私开关 + 首次提醒，含 90 个单元测试）

- 构建链：AGP 9.5.3 + Gradle 9.6.0 + Kotlin 2.4.21 + compileSdk 37.1（Miuix 0.9.4 依赖链要求）
- 依赖注入：**ServiceLocator 轻量 DI**（Hilt 与 AGP 9 内置 Kotlin 存在兼容问题，已弃用；引入复杂模块时可再评估）
- 单元测试：90 个用例全部通过（`./gradlew testDevDebugUnitTest`）
- 已产出签名 release APK（V2 签名，密钥库见下文）
- UI 设计令牌与组件库见 `/workspace/语文大比拼-UI设计方案.md`

### v0.9.0 新增与优化

- **错误日志上报**：新增 `ErrorReporter` 与 `ErrorReportFormatter`。通过 `Thread.UncaughtExceptionHandler` 捕获未处理异常，记录应用版本、Android 版本/API 级别、设备厂商与型号、匿名设备标识、语言地区、线程名、错误消息与完整堆栈；上报前自动脱敏 Bearer Token、JWT 与常见 `password/token/secret` 字段值。崩溃时先把 JSON 写入应用私有目录队列（最多保留 20 份），再启动守护线程在 2.2 秒内直传 `POST /api/client-logs`（携带当前登录 Token，若可读取）；未上传成功的日志在下次启动时通过 Retrofit 补传，成功或明确 4xx（408/429 除外）后删除本地文件。
- **用户提醒与开关**：首次启动弹出「错误日志上报」说明弹窗，说明收集范围与关闭入口，可选择「保持开启」或「关闭上报」；设置页新增「隐私与反馈 → 错误日志上报」开关，默认开启，关闭时清空本地待上传队列；「恢复默认外观」不会重置该开关。设置项说明明确不收集聊天内容、账号密码或支付信息。
- **接口**：`WenmoApi.reportClientError` 对应服务端 `POST /api/client-logs`；`UiSettings.isErrorReport` 默认 `true`，持久化键 `error_report`。

### v0.8.0 新增与优化

- **修复桌面小组件加载失败**：「战绩速览」布局里使用了 `<Space>` 作为间距占位。Android 官方 RemoteViews 白名单只支持 LinearLayout/FrameLayout/RelativeLayout/GridLayout/TextView/ImageView/Button/ProgressBar 等，`Space`（以及 `View`）不在白名单内，桌面（ColorOS 等）inflate 直接失败并提示「载入桌面小组件时出现问题」，且应用进程日志无任何报错。现改为给按钮设置 `layout_marginStart` 间距、移除 `Space`；Android 12+ 另加 `previewLayout` 让小组件选择器显示真实预览。
- **底栏毛玻璃升级为液态玻璃**：引入 [Kyant0 Backdrop](https://github.com/Kyant0/AndroidLiquidGlass)（`io.github.kyant0:backdrop:2.0.1`，已于 Maven Central 发布）的 AGSL 着色器实现：页面内容通过 `Modifier.layerBackdrop` 录制，底栏用 `drawBackdrop` 做真实折射（`lens`）、背景模糊（`blur`）、增艳（`vibrancy`）与边缘高光（`Highlight`）+ 阴影；选中项是一枚带色散（`chromaticAberration`）的滑动液态胶囊，切换时弹簧跟随并带图标缩放回弹。Android 13+ 且未开启减弱动效时启用；更低版本或减弱动效时自动回退原有毛玻璃胶囊。Material You 风格仍固定使用 MD3 药丸导航栏，不混用。设置项更名为「液态玻璃悬浮底栏」。
- **P2P 语音直连（WebRTC）**：新增 `WebRtcP2p`，按 docs/VOICE.md 与 Web 端 `stores/voice.ts` 协议实现：开始语音默认先建 WebRTC P2P（`voice_mode=p2p`，userId 较小方发起 offer，避免 glare），SDP/ICE 通过现有 WebSocket `voice_signal{target,data:{kind,sdp|candidate}}` 转发；ICE 服务器取自 `GET /api/auth/voice-ice`（失败回退公共 STUN）；使用 `JavaAudioDeviceModule` 带硬件回声消除与降噪、静音走 `AudioTrack.setEnabled`；远端音量通过 `getStats` 的 `inbound-rtp.audioLevel` 驱动说话高亮。**9 秒未全部连通、连接失败或断线超过 2.5 秒自动降级服务器 PCM 中转**并提示原因；面板显示「P2P 直连 x/y / 正在建立 P2P / 服务器中转」与「切到中转 / 重试 P2P」按钮；只听模式（无麦克风权限或未授权）直接走中转以便收听。
- **依赖仓库**：`backdrop:2.0.1` 要求 compileSdk ≥ 37，与工程一致；R8 已补充 `com.kyant.backdrop` / `com.kyant.shapes` 保留规则。

### v0.7.0 新增与优化

- **MIUI / Material You 双设计体系**：设置 → 设计体系 → 界面风格可选「MIUI 风格」或「Material You」。通过 `WenmoDesign` 适配层严格分支：MIUI 只使用 Miuix 组件，Material You 只使用 Material 3 组件（`Button`、`Card`、`OutlinedTextField`、`Switch`、`Checkbox`、`Slider`、`FilterChip`、`LargeTopAppBar`、`NavigationBar`、`ModalBottomSheet` 等），不混用。Material You 支持系统壁纸动态取色（Android 12+，可关闭改用自选主题色），MD3 色板同步映射给扩展色令牌，避免颜色不一致；底栏在 Material You 下为 MD3 药丸导航栏，MIUI 下为毛玻璃胶囊或 Miuix 底栏。
- **振动反馈**：新增 `WenmoHaptics` 与「设置 → 动效 → 振动反馈」开关。按钮点击、开关切换、底栏切换、选项点选、答题正确/揭晓均有对应 `HapticFeedbackConstants` 触感，Android 11+ 使用 CONFIRM/REJECT 精细反馈。
- **桌面小组件**：新增两个 AppWidget（RemoteViews 实现，无额外三方库）：
  - 「战绩速览」（4×2，可缩放）：头像首字、昵称、总积分、对局数、胜率，内置「开始练习」「联机房间」按钮，点卡片进「我的」；账号资料每次拉取成功自动同步刷新小组件。
  - 「快捷入口」（4×1）：一键跳转首页、练习、房间、排行榜，通过 `MainActivity` 的 `wenmo_widget_route` 参数交 `AppRoot` 路由跳转。
- **APK 架构瘦身**：`defaultConfig.ndk.abiFilters` 只保留 `arm64-v8a`，剔除 WebRTC 带入的 `x86_64`（AMD64）、`x86` 与 `armeabi-v7a`（arm32）原生库，安装包由约 45 MB 降至约 15 MB。
- **登录按钮修正**：「我的」页大「登录 / 注册」改为主色按钮，不再误触访客资料编辑弹窗；点击先弹确认弹窗（取消 / 前往登录），确认后直接跳转登录页；头像右下角「登」角标同样走该流程。

### v0.6.1 修复

- **关于页崩溃**：关于页头像使用 `painterResource(R.mipmap.ic_launcher)`，该资源在 API 26+ 解析为 adaptive-icon XML，而 Compose 的 `painterResource` 仅支持 VectorDrawable 与位图，打开页面即抛 `IllegalArgumentException: Only VectorDrawables and rasterized asset types are supported` 导致退出。改用独立的位图资源 `drawable-nodpi/ic_about_logo.png`（512×512），恢复正常。
- **长选项排版**：答题选项卡（练习、房间、面对面）原本固定 48dp 高度且文本无行高，选项文本过长换行后会被裁切/压出卡片。改为最小高度 `heightIn(min = 48dp)`，文本可多行自适应增高（15sp/22sp 行高），字母角标与对错图标顶部对齐；面对面选项统一复用 `OptionItem`。

### v0.6.0 新增与优化

- **OAuth 登录态即时同步**：新增进程级 `AccountSession`（全站共享登录态与资料），`AuthViewModel` 改为薄代理；OAuth/账号密码/注册登录成功后立刻写入 Token、重连 WebSocket 并用新身份拉取资料，「我的」页面与其他页面当场从访客切换为正式账号；登录页会自动返回并提示「登录成功，账号状态已同步」。
- **毛玻璃悬浮底栏**：新增 `GlassBottomBar` 替代原悬浮底栏并设为默认。半透明磨砂胶囊叠在页面内容之上（Tab 页底部不再预留内边距，内容从玻璃下透出），带顶部高光渐变、主色/信息色模糊色晕、上亮下暗描边、外阴影，选中项有胶囊底、颜色过渡与按压回弹缩放。可在「设置 → 导航」切回标准底栏。
- **关于页面**：新增 `about` 路由与页面，包含应用图标/版本/构建号、软件更新卡片、GitHub 仓库、在线体验、历史版本、问题反馈入口与开源组件说明；设置页与「我的」页均有入口。
- **应用内检查更新**：`UpdateManager` 读取 GitHub Releases 最新版本，按语义化版本比较当前版本；有新版本时展示更新说明与安装包大小，提供「国内代理优先」开关；下载支持 GitHub 直连与 ghfast/gh-proxy/ghproxy 镜像自动回退、实时进度与断点复用（同版本完整包直接复用）；下载完成后通过 FileProvider 调起系统安装器，并引导授予「安装未知应用」权限。
- **GitHub Actions 自动打包**：仓库新增 `.github/workflows/android-build.yml`，推送 `android/**` 或 `android-v*` 标签时自动运行单元测试、构建签名 Release APK，上传构建产物，并在 main 分支按 `versionName` 自动创建 `android-vX.Y.Z` Release 并附上 `wenmo-arena-android-X.Y.Z.apk`，供应用内更新直接下载。
- **源码已合并进主仓库**：Android 工程位于 `ischenyu/wenmo-arena` 仓库的 `android/` 目录。

### v0.5.0 新增与优化

- **应用图标**：以角色插画生成全密度启动图标（`mipmap-mdpi` ~ `xxxhdpi` 的 `ic_launcher` / `ic_launcher_round`），并按 Android 8+ 自适应图标规范提供 108dp 前景 + 浅白底色（`mipmap-anydpi-v26`），圆形/圆角/异形遮罩均可正常裁切。
- **分享房间**：等待大厅房间号卡片新增分享按钮，调起系统分享面板发送「房间号 + 邀请链接 `https://game.alistnas.top/room/{code}`」；同时补齐 App Links 深链处理（`MainActivity` 解析 `/room/{code}` 并自动进房，`onNewIntent` 支持应用已启动时再次打开）。
- **系统通知**：新增 `RoomNotifier` 与通知渠道「对局与房间通知」，应用在后台且实时连接保持时提醒：对局开始、新题目（第 N/M 题）、对局结束、房间聊天；点击通知回到应用，离开房间/清空状态自动撤销。Android 13+ 进入房间与开关设置时申请 `POST_NOTIFICATIONS` 权限；「设置 - 通知」可关闭，开关持久化。
- **返回动画重做**：`WenmoMotion` 全部改用强调减速曲线（CubicBezier 0.2,0,0,1）与分层视差：默认 MIUIX 风格进入时新页由右滑入并带轻微缩放，旧页微缩淡出让位；返回时当前页右滑放大淡出、底层页从 0.94 缩放回弹淡入；SLIDE / SCALE / FADE 也补充缓动与缩放过渡，减少生硬切页。
- **OAuth 登录（天空岛通行证 / Casdoor）**：登录页新增「使用天空岛通行证登录」主按钮（按 `/api/config` 的 `oauthEnabled` / `oauthProviderName` 动态显示），`OAuthActivity` 内嵌 WebView 打开 `/api/auth/oauth/start`，拦截 `/oauth/callback?code=...` 取一次性换票码并调用 `/api/auth/oauth/exchange` 换取本站 Token；拦截 `/login?oauth_error=...` 并映射为中文提示（state/denied/exchange/not_linked/disabled/unavailable）。原账号密码登录与注册保留为备用入口。

### v0.4.0 修复与新增

- **崩溃修复**：服务端离开房间/被踢时下发 `{"type":"room_state","payload":{"room":null}}`，旧代码把显式 `JsonNull` 当对象解码导致崩溃。新增 `SafeJson` 容错层（仅 `JsonObject`/`JsonArray` 才解码，异常吞掉）并重写 `RoomViewModel` 全部下行分支；`room:null` 正确回到房间列表并停止语音。另修复访客身份被误判为已登录的问题。
- **延迟计算修复**：上行 WS 信封补 `ts`，pong 优先用本地发送时刻计算 RTT，`LatencyMath` 丢弃回显 0 / 负数 / 超 10 秒等异常值；并用 `connected/question/answer_ack/voice_roster` 的 `serverNow` 校准服务端时钟；首页在测速完成前显示"正在测速"。
- **转场穿透修复**：`WenmoPage` 根容器与 `AppRoot` 各路由统一包一层不透明 `surface` 背景，返回/进入动画期间旧页面不再从卡片间隙透出。
- **我的主页**：头像（上传/更换，≤2MB）、主页背景（≤5MB，可移除）、昵称修改、加入日期、总积分/对局/胜局/胜率、成就（初/十/魁/胜）、最近对局，以及编辑资料弹窗。
- **玩家公开主页**：新增 `users/{id}` 路由与页面（资料、成就、最近对局、最高单局/最佳名次）；排行榜领奖台与榜单行、房间大厅/对局记分条、揭晓面板、结算榜、聊天消息均可点击头像进入主页；本人访问时显示"编辑我的资料"。
- **全站头像**：新增 `PlayerAvatar` 统一组件（`/uploads/avatars/` 图片 + 按 userId 生成的 HSL 兜底色 + 首字、说话光环、静音角标、在线点），排行榜/房间/聊天/结算/资料页全部接入。
- **注册**：登录页支持切换到注册（用户名 ≥3、密码 ≥6、昵称 ≥2），注册成功即登录。
- **联机语音**：`VoiceEngine` 实现 WS 二进制 PCM 中转（16kHz 单声道，20ms/帧，10 字节 `VM` 帧头，`voice_join/voice_leave/voice_mode` 握手，`voice_roster` 同步成员），`VoicePanel` 提供开启/静音/关闭与逐人音量条，需 `RECORD_AUDIO` 权限；断线自动停止，被移出语音自动退出。**当前仅实现服务器中转（relay）模式，未实现 WebRTC P2P**；与 Web 端互通时双方均会走中转。

### v0.3.0 界面改版要点

- 页面骨架统一为 `WenmoPage`：Miuix `TopAppBar` 大标题 + 副标题 + 卡片分组，对齐 KernelSU / SukiSU 的 Miuix 原生写法（`SmallTitle` 分组、`Card` 组内行组件、圆角 20–24dp）
- 首页：渐变状态卡（在线人数/延迟/全站统计 + 呼吸状态点）+ 模式入口分组 + 公告
- 题库 / 排行榜 / 我的 / 登录：重构为设置行、领奖台、分组卡片；统一下拉刷新与空/错/载入态
- **设置页（外观自定义）**：
  - 主题：跟随系统 / 浅色 / 深色、纯黑夜间（AMOLED）
  - 主题色：6 套预设 + 自定义色相/饱和度滑块（HSL 推导整套 Miuix 色板）
  - 导航：悬浮导航栏（`FloatingNavigationBar`）与标准底栏切换动画
  - 动效：5 种返回/转场动画风格（MIUIX 默认 / 滑动 / 缩放 / 淡入淡出 / 关闭）+ 减弱动效开关
- 预测性返回：Manifest 开启 `enableOnBackInvokedCallback`，转场走 NavHost 可回溯过渡（Android 14+ 手势随进度预览）
- 设置通过 `SharedPreferences` 同步持久化，启动首帧即生效

| 模块 | 状态 |
| --- | --- |
| 工程骨架（version catalog / dev+prod flavor） | ✅ |
| Miuix 薄荷绿主题（含语义扩展色/间距令牌）+ 深色模式 | ✅ |
| 底部五 Tab 导航 + 首页模式入口 | ✅ |
| REST 网络层（config/meta/subjects/announcements/works/leaderboard/auth/history/question-types） | ✅ |
| WebSocket 客户端（一次性票据、5s 心跳测延迟、服务端时间同步、指数退避重连） | ✅ |
| mode_request 通道（requestId 配对 + 超时 + 类型化解码） | ✅ |
| 访客身份自动创建 + 登录 + 退出 | ✅ |
| 首页统计/公告/延迟/在线人数（真实 API） | ✅ |
| 题库作品列表与搜索（真实 API） | ✅ |
| 排行榜（真实 API） | ✅ |
| 单人练习（标准/极限模式、选项+输入题、揭晓解析、作答回顾） | ✅ |
| 面对面 PK（同机轮换 / 账号对战、双记分牌、揭晓、结算） | ✅ |
| 房间全流程（列表/加入/创建/快速匹配、大厅准备、房主设置、聊天） | ✅ |
| 房间对局（服务端权威判分、倒计时环、实时计分条、揭晓明细、连击） | ✅ |
| 结算排名 / 再来一局 / 断线自动挂回房间 | ✅ |
| 我的（资料/头像/背景/昵称/积分胜率/成就/最近对局/退出） | ✅ |
| 玩家公开主页 + 全站头像 | ✅ |
| 注册（用户名/密码/昵称） | ✅ |
| OAuth 登录（Casdoor / 天空岛通行证） | ✅ |
| 分享房间 + 邀请链接深链自动进房 | ✅ |
| 系统通知（对局开始/新题/结算/聊天） | ✅ |
| 语音（WebRTC P2P） | ✅ |
| 语音（服务器 PCM 中转） | ✅ |
| 管理端精简后台 / 版本更新提醒 | ✅ |
| 客户端错误日志上报与开关 | ✅ |

## 构建

要求 JDK 17、Android Studio（Ladybug 以上即可）。

```bash
./gradlew testDevDebugUnitTest   # 运行单元测试
./gradlew assembleDevDebug       # 开发版
./gradlew assembleProdRelease    # 正式版（release 签名）
```

构建产物：`app/build/outputs/apk/`。

### 签名

release 签名密钥库：`keystore/wenmo-release.jks`（alias `wenmo`，store/key 密码均为 `wenmo-arena-2027`，**发布前请更换密码并妥善保管**）。证书 SHA-256 指纹用于服务端 `assetlinks.json`：

```
49:E4:83:9A:6D:2B:92:93:11:23:3F:97:93:FB:DC:28:23:CF:0E:ED:B6:98:70:B0:11:D5:23:E3:31:7C:51:A8
```

## 测试

单元测试位于 `app/src/test/`，使用线上真实响应样本：

| 测试类 | 覆盖内容 |
| --- | --- |
| `ApiDtosTest` | config / leaderboard / works 真实 JSON 反序列化、缺省字段可空、登录请求编码 |
| `WsProtocolTest` | WS 上行 payload 构造（ping/join/answer/chat）、信封编解码回环、pong/error 帧解析、畸形帧容错 |
| `UiStateTest` | 状态机流转 |
| `LatencyMathTest` | RTT 回显优先级、异常回显过滤、服务端时钟偏移半程补偿 |
| `SafeJsonTest` | `room:null` 崩溃复现、类型错配容错、对象/数组/基础类型访问器 |
| `VoiceProtocolTest` | 语音帧头布局、服务端改写 slot 回读、非法帧拒绝、PCM 换算、音量 RMS、roster 解码 |
| `ProfileModelsTest` | 胜率取整、成就解锁规则、日期格式化、公开主页 JSON 解码 |
| `OAuthErrorsTest` | OAuth 错误码中文提示映射 |
| `RoomShareTest` | 房间邀请链接与分享文案 |
| `UpdateModelsTest` | 版本号比较、Release 解析、代理候选顺序、文件名与大小格式化 |
| `WenmoHapticsTest` | 触感常量映射与 Android 11 以下回退 |
| `DesignStyleTest` | 默认设计体系、双体系标签与持久化枚举 |
| `WidgetTextsTest` | 小组件胜率/文案格式化与路由白名单 |
| `VoiceP2pStateTest` | 语音默认 P2P 模式、模式/状态常量与降级提示字段 |

## 服务端对接

- API 基地址在 `app/build.gradle.kts` 的 productFlavors `API_BASE_URL` 中配置，默认 `https://game.alistnas.top`
- 接口契约对照后端 `docs/API.md` 与 `docs/PROTOCOL.md`，DTO 字段全部可空并给默认值
- App Links：`https://game.alistnas.top/room/{code}` 已在 Manifest 注册，需服务端补 `/.well-known/assetlinks.json`（放入应用签名指纹）

## 目录结构

```text
app/src/main/java/top/wenmo/arena/
├── base/          # UiState 等基础组件
├── common/        # LogUtil、常量
├── di/            # ServiceLocator 轻量 DI、SessionCache
├── network/       # Retrofit API、DTO、TokenStore、WsClient、WsModels
├── ui/            # 主题（薄荷绿）、导航骨架
└── feature/       # auth home library practice face leaderboard profile room
```

## 里程碑

- M1 ✅ 工程脚手架 + 主题 + 导航 + 账号 + 首页/题库/排行
- M2 ✅ 练习与面对面（WS mode_request 协议）
- M3 ✅ 房间全流程对局状态机
- M4 🚧 语音（16kHz PCM 中转已实现；WebRTC P2P 未实现）
- M4.5 ✅ 我的主页 / 公开主页 / 全站头像 / 注册（v0.4.0）
- M4.8 ✅ 应用图标 / 分享房间 / 系统通知 / 柔和转场 / OAuth 登录（v0.5.0）
- M4.9 ✅ 登录态同步 / 毛玻璃底栏 / 关于页 / 应用内更新 / CI 自动发布（v0.6.0）
- M4.95 ✅ 双设计体系 / 振动反馈 / 小组件加载修复 / 液态玻璃底栏 / WebRTC P2P 语音（v0.8.0）
- M5 管理端 + 邮箱验证/找回密码 + 音乐音效 + 打磨发布
