# 语文大比拼前端

Vue 3.5 + TypeScript + Vite 8 + Pinia 4 + Vue Router 5。

```bash
npm install
npm run dev        # http://127.0.0.1:5173，代理到 127.0.0.1:8088
npm run type-check
npm run build      # 生成 dist/
npm run lint
```

开发 API 地址由 `VITE_DEV_API_TARGET` 控制，默认 `http://127.0.0.1:8088`。生产构建默认使用同源 `/api` 与 `/ws`。部署到 Vercel 前端时，用 `VITE_API_BASE` / `VITE_WS_URL` 指向独立 Go 后端。

页面：

- `/login` 登录/注册
- `/` 游戏大厅
- `/room/:code` 联机对局
- `/library` 题库
- `/practice` 单人练习（访客可玩）
- `/face-to-face` 面对面 PK（左右双栏同时答题，访客可玩）
- `/leaderboard` 排行榜
- `/profile` 个人中心
- `/admin` 管理后台

背景音乐位于 `public/audio/`，替换说明见 [audio README](public/audio/README.md)。

完整项目说明请阅读上级目录的 [README](../README.md)。
