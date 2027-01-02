# 客户端错误日志

客户端错误日志用于收集 Android 端崩溃与未捕获异常，帮助定位闪退、机型兼容性与网络异常。网页端当前不上报错误日志。

## 1. 用户告知与开关

- 默认开启。首次启动（v0.9.0 起）会弹出说明弹窗，告知上报内容与关闭入口，用户可选择「保持开启」或「关闭上报」。
- 设置入口：**设置 → 隐私与反馈 → 错误日志上报**，可随时关闭；关闭后不再捕获与上报，并清空本地待上传队列。
- 只收集：应用版本、Android 版本/API 级别、设备厂商与型号、匿名设备标识、语言区域、线程名、错误消息与堆栈。
- 不收集：聊天内容、账号密码、Token/JWT、支付信息、通讯录、相册或定位。堆栈与消息中的 `Bearer` 凭证、JWT 与常见 `password/token/secret` 字段值会在客户端脱敏。

## 2. 客户端流程（Android）

1. `ErrorReporter.install()` 在 `Application.onCreate()` 中设置 `Thread.UncaughtExceptionHandler`。
2. 发生未捕获异常时，`ErrorReportFormatter` 生成 `ClientErrorLogReq`：
   - `level=fatal`、`kind=exception`
   - `message` 最长 1000 字符，`stackTrace` 最长 20000 字符
   - `context` 包含 `locale`、`sdkInt`、`debug`、`thread`
3. 报告以 JSON 写入应用私有目录 `files/error_reports/`（最多保留 20 份，超出丢弃最旧文件）。
4. 启动守护线程在 2.2 秒内尝试直传 `POST /api/client-logs`（携带当前登录 Token，若可读取）；成功或收到明确的 4xx（408/429 除外）后删除本地文件。
5. 进程退出时未上传成功的文件保留到下次启动，由 `ErrorReporter.flushAsync()` 通过 Retrofit 队列补传；网络异常与 5xx 会继续保留。

本地队列重试不会无限增长：成功上传、参数错误（4xx，408/429 除外）或解析失败的文件会被删除。

## 3. 服务端

- 路由：`POST /api/client-logs`，无需登录；携带有效 `Authorization: Bearer <token>` 时自动关联 `users.id`。
- 限制：请求体 64 KB、`stackTrace` 20000 字符、`message` 1000 字符、`context` 8 KB、30 次 / 分钟 / IP。
- 存储：表 `client_error_logs`（迁移 `migrations/0018_client_error_logs.sql`），同时记录来源 IP 与 IP 属地供管理端排查。
- 管理接口：
  - `GET /api/admin/client-logs?page=&pageSize=&search=&level=&platform=&days=`
  - `GET /api/admin/client-logs/:id`
  - `DELETE /api/admin/client-logs/:id`

## 4. 管理后台

管理员登录后访问 `/admin/logs`（后台首页右上角「错误日志」入口）：

- 按级别、平台、时间范围筛选，支持搜索错误信息、堆栈、设备型号、版本、设备标识与用户昵称；
- 显示当前筛选结果总数与近 24 小时上报数；
- 点击「详情」查看完整设备信息、上下文与堆栈，可一键复制堆栈；
- 支持删除单条日志。

示例上报：

```bash
curl -X POST https://game.example.com/api/client-logs \
  -H 'Content-Type: application/json' \
  -d '{
    "deviceId": "demo-device",
    "platform": "android",
    "appVersion": "0.9.0",
    "osVersion": "Android 15 (API 35)",
    "deviceModel": "Xiaomi 23127PN0CC",
    "level": "fatal",
    "kind": "exception",
    "message": "java.lang.IllegalStateException: boom",
    "stackTrace": "java.lang.IllegalStateException: boom\n\tat ..."
  }'
```
