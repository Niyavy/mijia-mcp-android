# 更新日志

## 1.0.6（versionCode 6）

- 主界面迁移到 Kotlin + Jetpack Compose，接入 Miuix 0.9.4 卡片、按钮、输入框、开关、复选框和对话框。
- 主题跟随系统切换浅色/深色。
- Gradle + AGP 9.2 构建；Java 服务、Prefs、控制 API 和 Rust headless 进程继续保留。
- GitHub Actions 继续编译原生程序，改用 Gradle 组装和签名 APK。

> CI 使用 `CN=Mijia CI` 调试证书；签名不同时需卸载旧版后重装并重新扫码登录。

## 1.0.5（versionCode 5）

- 新增高级设置中的 MCP 工具服务开关：逐项启停九个工具，支持「全部启用」「仅只读工具」「应用并重启」。
- 停用的工具不再出现在 `tools/list` 与 `tools_search` 结果中，直接调用返回 `toolDisabled`。
- 原生侧新增 `MIJIA_DISABLED_TOOLS` 环境变量与工具过滤逻辑；重启服务后生效。

## 1.0.4（versionCode 4）

- 新增免鉴权模式，原生 `bearer_rejection()` 支持 `MIJIA_NO_AUTH=1`。
- 新增无障碍保活服务，每分钟检查前台服务与原生进程；不读取屏幕内容。

## 1.0.3（versionCode 3）

- 首个发布版本。
- 移植上游扫码登录与云端助手授权。
- MCP Streamable HTTP + Bearer，局域网接入与后台保活。
