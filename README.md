# 米家 MCP · Android（Unofficial）

把 [米家桌面版 mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)（Tauri 2 + Rust 的 Windows 米家客户端）的扫码登录和 MCP 服务移植到 Android 手机，让手机成为一台常开的米家 MCP 服务器。

> 独立第三方移植，与小米/米家无隶属关系；上游原创代码为 MIT 许可。

| 项 | 值 |
| --- | --- |
| 包名 | `com.mijia.mcp` |
| 版本 | 1.0.6（versionCode 6） |
| ABI | arm64-v8a |
| 最低系统 | Android 8.0（API 26） |
| UI | Kotlin + Compose + Miuix 0.9.4，主题跟随系统深浅色 |
| MCP | Streamable HTTP，JSON-RPC 2.0 |

## 特性

- 米家扫码登录、云端助手授权和 MCP 服务。
- 九个工具：云端助手、任务查询/取消、设备清单、房间目录、连接状态、工具检索、技能说明。
- 高级设置：端口、监听地址、Bearer、免鉴权、局域网、自启动、逐项 MCP 工具开关。
- 无障碍保活、前台服务、root 免冻结设置和运行诊断。
- Miuix 卡片、按钮、输入框、开关、复选框和对话框，自动随系统切换浅色/深色。

## 架构

前台页面改为 Kotlin + Compose，直接使用 Miuix 0.9.4。Java `Prefs`、HTTP 控制层、服务管理、保活服务及原生 Rust headless 程序保留；旧 `MainActivity` 作为启动兼容跳板。Rust 可执行文件仍打包为 `lib/arm64-v8a/libmijiaexec.so`，由原有 Deployer 启动。

## 安装与接入

从 [GitHub Releases](https://github.com/Niyavy/mijia-mcp-android/releases) 下载 APK，扫码登录后，在 MCP 接入卡复制 URL、Bearer 或配置。建议仅在可信局域网开启免鉴权。

CI APK 使用 `CN=Mijia CI` 调试证书；与旧版本证书不同导致无法覆盖安装时，需卸载旧版、重新安装并扫码登录。

## 构建

需要 JDK 17、Android SDK Platform 37、Build Tools 36、Gradle 9.4.1、Rust 与 NDK r27c。Miuix 0.9.4 AAR 要求 `minCompileSdk=37`。

```bash
# 编译上游 headless Rust binary 并按 patches/ 应用 Android 补丁后：
mkdir -p app/lib/arm64-v8a
cp upstream/src-tauri/target/aarch64-linux-android/release/mijia-headless app/lib/arm64-v8a/libmijiaexec.so
./gradlew :app:assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`。完整说明见 [docs/BUILD.md](docs/BUILD.md)。GitHub Actions 会编译 native binary、Gradle 打包签名、上传 artifact 并发布版本化 Release。

## 许可

移植代码 MIT（见 [LICENSE](LICENSE)）；各第三方依赖遵循其各自许可。
