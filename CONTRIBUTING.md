# 贡献指南

感谢你愿意改进云匣！

## 开始之前

- 较大的改动（新功能、调整模块契约、引入新依赖）请先开一个 Issue 讨论，避免白做。
- 开发环境、构建命令和代码约定见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)，架构见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 提交 Pull Request

1. Fork 仓库，从 `main` 拉出功能分支，例如 `feat/version-browser`、`fix/rename-progress`。
2. 保持改动聚焦：一个 PR 只做一件事。
3. 本地确认通过：
   ```bash
   ./gradlew :app:assembleDebug testDebugUnitTest
   ```
4. 新增或修改的逻辑请补充单元测试；界面改动请附截图。
5. 按 PR 模板填写说明，CI 通过后等待审查。

## 提交信息

使用 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/) 格式：

```
<type>(<scope>): <简要说明>
```

- `type`：`feat`、`fix`、`refactor`、`perf`、`test`、`docs`、`build`、`ci`、`chore`
- `scope`：模块名，例如 `oss`、`data`、`browser`、`upload`、`app`

示例：`fix(transfer): show move tasks as 移动 instead of 复制`

## 安全与隐私红线

- 不要提交任何真实的 AccessKey、Token、签名证书或 `local.properties`。
- 不要引入统计、埋点、广告或崩溃上报 SDK。
- 不要在日志中输出密钥、Token 或签名。

## 行为准则

请友善、尊重地交流，对事不对人。
