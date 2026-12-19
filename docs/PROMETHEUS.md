# Prometheus 监控

服务提供受 API Key 保护的 `/metrics` 端点，Prometheus 可以定时拉取并分析玩家行为、
房间/WebSocket、题库规模与 HTTP 延迟。

## 配置

`.env`：

```env
METRICS_API_KEY=long-random-secret
```

留空时 `/metrics` 不注册（返回 404）。请求可使用：

```bash
curl -H "X-API-Key: $METRICS_API_KEY" https://game.example.com/metrics
# 或
curl -H "Authorization: Bearer $METRICS_API_KEY" https://game.example.com/metrics
```

错误的 Key 返回 401。Key 使用常量时间比较，不会写入日志。

## Prometheus 配置

```yaml
scrape_configs:
  - job_name: wenmo-arena
    scrape_interval: 15s
    metrics_path: /metrics
    http_headers:
      X-API-Key:
        values:
          - long-random-secret
    static_configs:
      - targets: ['game.example.com']
```

如果使用 Bearer：

```yaml
    authorization:
      type: Bearer
      credentials: long-random-secret
```

## 主要指标

| 指标 | 说明 |
| --- | --- |
| `wenmo_ws_online` | 当前已认证 WebSocket 连接数 |
| `wenmo_http_requests_total{method,route,status}` | HTTP 请求数与状态码 |
| `wenmo_http_request_duration_seconds` | HTTP 请求延迟直方图 |
| `wenmo_ws_messages_total{type}` | WebSocket 消息类型计数 |
| `wenmo_db_works/questions/players/matches` | 数据库当前规模 |
| `wenmo_activity_events_total{event_type}` | 各行为类型累计次数 |
| `wenmo_activity_events_by_mode_total{mode}` | standard / extreme / practice / face / room 等模式行为 |
| `wenmo_activity_total_events` | 行为事件总数 |
| `wenmo_activity_today_events` | 当日行为事件 |
| `wenmo_activity_active_users` | 有记录的活跃玩家数 |
| `wenmo_activity_answers_total` | 已记录作答次数 |
| `wenmo_activity_correct_answers_total` | 正确作答次数 |
| `wenmo_activity_points_total` | 行为积分合计 |
| Go/进程指标 | `go_*`、`process_*` |

## 行为事件

所有统计来自 PostgreSQL `activity_events` 表。当前记录：

- 账号：`register`、`guest`、`login`、`profile_update`
- 单人：`practice_start`、`practice_answer`、`practice_finish`
- 面对面：`face_start`、`face_answer`、`face_finish`
- 房间：`room_create`、`room_join`、`room_leave`、`room_ready`、`room_update`、
  `room_start`、`room_answer`、`room_chat`

后台 `行为统计` 页面按玩家聚合，并可展开查看最近 200 条行为时间线。

## 示例查询

```promql
# 最近 5 分钟答题速率
sum(rate(wenmo_activity_events_total{event_type=~".*_answer"}[5m]))

# 各模式答题占比
sum by (mode) (rate(wenmo_activity_events_by_mode_total[5m]))

# 正确率
sum(rate(wenmo_activity_correct_answers_total[5m]))
/
sum(rate(wenmo_activity_answers_total[5m]))

# 在线 WebSocket
wenmo_ws_online

# 最高延迟路由（p95）
histogram_quantile(0.95, sum by (le, route) (rate(wenmo_http_request_duration_seconds_bucket[5m])))
```
