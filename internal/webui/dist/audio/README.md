# 背景音乐说明

当前 `lobby.wav` 与 `game.wav` 是为演示生成的无版权占位音乐，分别用于大厅和牌局。

替换方式：

1. 保留文件名 `lobby.wav` / `game.wav`，替换本目录的同名文件即可；或
2. 修改 `src/lib/music.ts` 中的 `sourceFor()` 指向新的路径，并同步修改后端 `/api/config` 的音乐地址说明。

建议：

- 使用可无缝循环（seamless loop）的纯音乐；
- 码率 96–160 kbps 的 OGG/MP3 可显著减小包体；
- 若改为 `.mp3`，请同时更新 `src/lib/music.ts` 中两处扩展名；
- 确认音乐版权与授权范围，避免商用侵权。

`pcm-worklet.js` 是语音服务器中转使用的 AudioWorklet，**不要替换**。
