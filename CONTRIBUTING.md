# 贡献指南

感谢你愿意为语文大比拼做出贡献！请先阅读以下约定，帮助改动快速合入。

## 开始之前

- 提交 Bug 或功能建议前，请先搜索已有 [Issues](https://github.com/ischenyu/wenmo-arena/issues)
- 安全问题请不要公开 Issue，按 [SECURITY.md](SECURITY.md) 私下反馈
- 较大的功能或架构改动建议先开 Issue 讨论方向，再提交代码

## 开发环境

```bash
git clone https://github.com/ischenyu/wenmo-arena.git
cd wenmo-arena
cp .env.example .env
cd web && npm install && cd ..
go run ./cmd/server
```

- 后端：Go 1.27+
- 前端：Node.js 24+
- 数据库：PostgreSQL 12+
- Android：JDK 17、Android SDK 37

## 分支与提交

- 基于 `main` 创建分支：`feat/xxx`、`fix/xxx`、`docs/xxx`
- 提交信息使用 Conventional Commits 风格：`feat:`、`fix:`、`docs:`、`refactor:`、`test:`、`chore:`
- 一次提交只做一件事，避免混入无关格式化

## 代码约定

- Go：提交前执行 `gofmt` 与 `go vet ./...`；新增模块放在 `internal/modules/<name>`，业务逻辑不要写进路由层
- Vue：使用 `<script setup lang="ts">` 与组合式 API；页面样式放在 `web/src/styles/views/` 或主题样式中
- Android：使用统一的 `W*` 设计适配组件，MIUI 与 Material You 组件不混用；新增逻辑补齐单元测试
- 数据库结构变更必须新增迁移文件 `migrations/00xx_*.sql`，不要修改已发布的旧迁移

## 测试

提交 PR 前请在本地运行：

```bash
go test ./...
go vet ./...
cd web && npm run type-check && npm run build
cd ../android && ./gradlew testDevDebugUnitTest assembleProdRelease
```

如改动涉及 Android，GitHub Actions 会自动运行测试并发布 `android-vX.Y.Z`。

## Pull Request

- 描述改动内容、关联 Issue、验证方式
- 涉及界面的改动请附上截图或录屏
- 保持改动聚焦，便于评审与回滚

## 许可证

贡献代码即表示你同意你的贡献按本项目 [LICENSE](LICENSE)（MITNC-1.0，MIT + NO CLAUDE License）发布。
