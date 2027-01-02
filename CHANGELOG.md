# 更新日志

本项目主要更新记录，完整提交历史见 GitHub Commits。

## [Android v0.9.0] - 2026-01-02

### 新增

- Android 客户端错误日志上报：崩溃时自动采集设备信息、系统版本、应用版本与脱敏后的错误堆栈，落盘队列后上传并在下次启动补传
- 首次启动错误日志说明弹窗；设置页新增「隐私与反馈 → 错误日志上报」开关（默认开启，可关闭并清空本地队列）
- 服务端新增 `client_error_logs` 表（迁移 `0018`）、`POST /api/client-logs` 上报接口，以及管理端日志查询/详情/删除接口
- Vue 管理后台新增「客户端错误日志」页面（`/admin/logs`）：级别/平台/时间筛选、搜索、堆栈详情与删除
- 仓库开源规范完善：新增 LICENSE（MITNC-1.0，MIT + NO CLAUDE License）、CONTRIBUTING、SECURITY、CODE_OF_CONDUCT、CHANGELOG 与 Issue/PR 模板

### 服务端

- 新增 `internal/modules/clientlog` 模块与 `internal/store/clientlogs.go`
- 更新 `docs/API.md`、`docs/DATABASE.md`、`docs/ARCHITECTURE.md`、`docs/DEPLOYMENT.md`，新增 `docs/CLIENT_ERRORS.md` 与 `docs/README.md`

## [Android v0.8.0] - 2026-01-01

### 修复

- 桌面小组件加载失败：移除 RemoteViews 不支持的 `<Space>` 占位，改由 `layout_marginStart` 控制间距，补充 Android 12+ 预览布局

### 新增与优化

- 液态玻璃悬浮底栏：基于 Kyant0 Backdrop 2.0.1 实现真实折射、模糊、色散高光与滑动胶囊；Android 13 以下或减弱动效时回退毛玻璃
- WebRTC P2P 语音直连：默认 P2P，SDP/ICE 走现有 WebSocket 信令；超时、失败或断线自动降级服务器 PCM 中转，支持手动切换
- 仅保留 `arm64-v8a` 原生库，APK 约 15 MB

## [Android v0.7.0] - 2026-01-01

- MIUI / Material You 双设计体系，组件严格成套不混用
- 触感振动反馈
- 桌面小组件：「战绩速览」与「快捷入口」
- 登录按钮确认弹窗并直接跳转登录页

## [v1.2.0] - 2026-01-01

- 多学科题库与分级筛选、极限模式、单人练习与面对面 PK
- 房间联机、服务端权威判分、P2P 优先语音与 PCM 中转
- Casdoor OAuth 统一登录、邮箱找回密码、IP 属地
- Prometheus 监控、防刷分与风控、管理后台

[Android v0.9.0]: https://github.com/ischenyu/wenmo-arena/releases/tag/android-v0.9.0
[Android v0.8.0]: https://github.com/ischenyu/wenmo-arena/releases/tag/android-v0.8.0
[Android v0.7.0]: https://github.com/ischenyu/wenmo-arena/releases/tag/android-v0.7.0
[v1.2.0]: https://github.com/ischenyu/wenmo-arena/releases
