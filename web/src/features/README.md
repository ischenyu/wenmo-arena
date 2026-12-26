# 前端功能目录约定

页面按业务能力放在 `src/features/<feature>/`，路由入口仍然是该目录下的
`XxxView.vue`。目录内按以下方式拆分：

```text
features/room/
├── RoomView.vue              # 页面：模板 + 组件装配，不写请求/计时逻辑
├── composables/
│   ├── useRoom.ts            # 页面状态、生命周期、socket 事件
│   └── useRoomTimer.ts       # 可独立复用的倒计时（示例）
└── components/
    ├── RoomChat.vue          # 只属于房间页的组件
    └── PlayerSeat.vue
```

约定：

1. 页面级状态和副作用放在 `composables/useXxx.ts`，通过返回值暴露给模板。
2. 只被一个功能使用的视觉块放 `features/<feature>/components/`。
3. 被两个以上功能使用的组件才提升到 `src/components/<domain>/`。
4. 样式放在 `src/styles/`，SFC 通过
   `<style scoped src="../../styles/views/XxxView.css"></style>` 引用，避免
   `<script>`/`<template>`/`<style>` 混在几百行文件里。
5. 接口调用只通过 `src/api/`，不要在组件里直接 `fetch`。
6. 跨域/独立部署的地址统一从 `src/config/server.ts` 读取，不要硬编码域名。

## 现有功能

| 功能 | 页面 | 组合式函数 |
| --- | --- | --- |
| 通行证登录 | `features/auth/` | Casdoor 重定向 / `useForgotPassword` / `useVerifyEmail` |
| 大厅 | `features/home/` | `useHome` |
| 房间对战 | `features/room/` | `useRoom` |
| 单人练习 | `features/practice/` | `usePractice` |
| 面对面 PK | `features/face/` | `useFace` |
| 题库 | `features/library/` | `useLibrary` |
| 排行榜 | `features/leaderboard/` | `useLeaderboard` |
| 个人主页 | `features/profile/` | `useProfile` / `usePublicProfile` |
| 后台 | `features/admin/` | `useAdmin` / `useAnnouncements` |

## 样式分层

- `styles/base/`：设计令牌、reset、布局、按钮/表单、动画、响应式。
- `styles/theme/`：页面主题覆盖（大厅、房间、题库、排行榜等）。
- `styles/components/`：通用组件的 scoped CSS。
- `styles/features/`：功能专属组件的 scoped CSS。
- `styles/views/`：页面级 scoped CSS。
