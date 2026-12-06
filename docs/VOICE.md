# 语音链路设计

## 1. 目标

1. 默认在玩家之间建立 **P2P WebRTC** 音频，减少服务器带宽。
2. 当 NAT / 防火墙 / 浏览器策略导致 P2P 失败时，自动转为 **服务器 WebSocket PCM 中转**。
3. 语音故障不能影响答题主流程。
4. 部署方不需要额外安装媒体服务器即可使用中转。

## 2. 总体结构

```text
              ┌─────────────── WebSocket 信令 ───────────────┐
              │      offer / answer / ICE candidates          │
┌─────────┐   ▼                                              ┌─────────┐
│ Browser │◄──────────────── Go Hub ──────────────────────►│ Browser │
│    A    │                                                │    B    │
└────┬────┘                                                └────┬────┘
     │                                                          │
     │          WebRTC P2P (Opus / DTLS-SRTP)                  │
     └──────────────────────────────────────────────────────────┘
     │                                                          │
     │      P2P 失败：AudioWorklet PCM16LE over WS              │
     └──────────────► Go PCM Relay ────────────────────────────┘
```

## 3. P2P 建连

### 3.1 参与者发现

- 点击开启语音 → `voice_join`。
- 服务端将玩家标记为 `VoiceEnabled`，广播 `voice_roster`：
  - `userId`
  - `slot`（房间内稳定顺序，用于中转帧定位）
  - `mode`（p2p / relay）

### 3.2 发起规则

为避免双方同时 offer（glare）：

```text
if myUserId < peerUserId:
    createOffer()
else:
    wait for offer
```

双方都会预先创建 `RTCPeerConnection`，接收方在收到 offer 时 `setRemoteDescription` 并 `createAnswer`。

### 3.3 ICE

- 默认 STUN：Google / Cloudflare，可在 `.env` 中修改 `STUN_URLS`。
- 可选 TURN：`TURN_URL` / `TURN_USERNAME` / `TURN_CREDENTIAL`。
- 客户端通过 `GET /api/auth/voice-ice` 获取 ICE 配置（需要登录）。
- ICE candidate 在远端描述未就绪时排队，随后批量添加。
- 使用 `RTCPeerConnection({iceCandidatePoolSize: 4})`。

### 3.4 远端播放

- 每个 Peer 的远端流接入同一个 16 kHz `AudioContext`：
  `MediaStreamSource → AnalyserNode → GainNode → destination`
- Analyser 驱动 UI 的说话波动效果。
- 音频元素不直接插入 DOM，避免多路播放策略差异。

### 3.5 麦克风约束

```js
{
  echoCancellation: true,
  noiseSuppression: true,
  autoGainControl: true,
  channelCount: 1
}
```

## 4. 自动降级

### 4.1 触发条件

- 开启语音 9 秒后仍有 Peer 未 `connected`；
- 任一 Peer `connectionState === 'failed'`；
- `disconnected` 持续 2.5 秒仍未恢复；
- 用户手动点击“切换中转”。

### 4.2 降级动作

1. `mode = relay`；
2. 关闭全部 `RTCPeerConnection` 与相关 Analyser；
3. 加载 `pcm-worklet.js`；
4. 启动 PCM 采集与发送；
5. 通过 `voice_mode` 通知服务端更新 roster；
6. UI 显示“服务器中转”和原因。

### 4.3 恢复

用户可点击“重试 P2P”：

1. 停止 PCM 采集；
2. 重新创建 Peer 连接；
3. `voice_mode=p2p`；
4. 再次进入 9 秒超时判断。

## 5. 服务器中转

### 5.1 采集

客户端：

```text
getUserMedia → AudioContext(16kHz)
             → AudioWorklet('wenmo-pcm')
             → 每 20ms / 320 samples
             → Int16Array → WebSocket Binary
```

AudioWorklet 在原生采样率与 16 kHz 之间做分桶均值重采样，因此即使浏览器不支持 16 kHz AudioContext，也能得到统一的 320 samples/帧。

### 5.2 帧格式

```text
0  1  2  3     4..7        8     9        10..
V  M  v  slot  seq(LE)     flags reserved PCM16LE mono
```

共 10 字节头，随后 640 字节 PCM。`slot` 由发送端先填 0，服务端覆写为真实房间槽位。

### 5.3 服务端

- 校验魔术字、版本、长度（≤ 4 KB）。
- 校验发送者仍在房间且 `VoiceEnabled`。
- 按 `Room.Players` 顺序写入 slot。
- 广播给 `VoiceEnabled=true` 且非发送者的其他连接。
- 不解析 PCM，不混音，不落盘。
- 单连接 70 帧/秒限流；发送缓冲满则丢帧，不阻塞题目计时。

### 5.4 接收与播放

- 通过 `slot` 在 roster 中找到发送者。
- 若自己仍为 P2P 且发送者也是 P2P，则该帧视为重复，忽略。
- 将 Int16 转为 Float32，创建 16 kHz mono `AudioBuffer`。
- 使用 60ms 抖动缓冲；若落后超过 450ms 则重新对齐。
- 每帧更新说话音量，衰减后驱动 UI。

### 5.5 带宽估算

| 项目 | 数值 |
| --- | --- |
| 采样率 | 16,000 Hz |
| 位深 | 16 bit |
| 声道 | 1 |
| 帧长 | 20 ms |
| 单路上行 | ≈ 32 KB/s |
| 单路下行 | ≈ 32 KB/s × (N-1) |

6 人房全部中转时，服务器约 6×5×32 KB/s ≈ 960 KB/s 出向流量；P2P 成功时为零。

## 6. 与答题状态机的关系

- 语音与对局解耦：开启/关闭语音不会暂停计时。
- 中途切换题目不影响 Peer 连接。
- 游戏结束回到等待状态时语音保持。
- 离开房间或连接断开时，服务端清除该玩家语音状态并广播新 roster。
- 网络重连后需要重新开启语音（麦克风轨道与 Peer 不跨连接恢复）。

## 7. 安全与隐私

- WebRTC 媒体本身使用 DTLS-SRTP 加密。
- 服务器中转 PCM 未额外加密，依赖 HTTPS/WSS 传输加密。
- SDP 可能包含客户端局域网 ICE 地址，只发送给同房间已加入语音的玩家。
- 语音帧不包含用户名或业务数据，sender slot 由服务端覆写。
- 需要 HTTPS 或 localhost 才能获得麦克风权限。
- 生产环境应设置 `Permissions-Policy: microphone=(self)`，服务端已默认发送该头。

## 8. TURN 与中转的关系

- **TURN** 是 WebRTC 的一种 ICE 候选，媒体仍以 RTP/Opus 传输，适合对称 NAT 场景，但需要部署 coturn。
- 本项目的 **PCM 中转** 不依赖 TURN，使用已有 WebSocket 端口，部署更轻，但为原始 PCM、带宽高于 Opus。
- 两者可同时存在：配置 TURN 后，部分 P2P 失败场景可能直接经 TURN 成功；剩余失败再降级 PCM。

## 9. 浏览器兼容

| 能力 | Chrome / Edge | Safari | Firefox |
| --- | --- | --- | --- |
| WebRTC | ✅ | ✅ | ✅ |
| AudioWorklet | ✅ | ✅ | ✅ |
| 16 kHz AudioContext | ✅ | 通常 ✅ | 通常 ✅ |
| 自动降级 | ✅ | ✅ | ✅ |
| 移动端后台 | 可能挂起 | 可能挂起 | 可能挂起 |

移动浏览器切后台后麦克风可能被系统挂起，回到前台可恢复，必要时重新开启语音。

## 10. 排错

| 现象 | 排查 |
| --- | --- |
| 点击开启无反应 | 是否 HTTPS/localhost；权限是否被拒；控制台 `getUserMedia` 错误 |
| 一直“正在建立 P2P” | STUN 被墙、NAT 类型严格；等待自动中转或手动切换 |
| 中转无声 | 检查网络面板 Binary 帧是否发送；服务端语音名单是否有两人；是否被静音 |
| 只有一边能听见 | 双方是否都点击开启；检查 roster；尝试双方切到中转 |
| 声音断续 | CPU/网络抖动；查看中转帧时间戳和抖动缓冲；考虑 TURN/Opus 方案 |
| 控制台 `Int16Array` offset 错误 | 帧头长度必须为偶数；本项目为 10 字节 |
