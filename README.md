# 米家 MCP · Android（Unofficial）

把 [米家桌面版 mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)（Tauri 2 + Rust 的 Windows 米家客户端）的扫码登录和 MCP 服务移植到 Android 手机，让手机成为一台常开的米家 MCP 服务器。

> 独立第三方移植，与小米/米家无隶属关系；上游原创代码为 MIT 许可。

| 项 | 值 |
| --- | --- |
| 包名 | `com.mijia.mcp` |
| 版本 | 1.0.17（versionCode 17） |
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

前台页面使用 Kotlin + Compose 和 Miuix 0.9.4。配置、进程管理和系统服务由 Android 层负责，米家业务和 MCP 核心来自固定版本的上游 Rust 程序。原生可执行文件打包为 `lib/arm64-v8a/libmijiaexec.so`，由 `Deployer` 统一启动、停止和重启。

## 安装与接入

从 [GitHub Releases](https://github.com/Niyavy/mijia-mcp-android/releases) 下载 APK，扫码登录后，在 MCP 接入卡复制 URL、Bearer 或配置。服务默认只监听本机回环地址。开启局域网访问时必须保留 Bearer 鉴权，HTTP 接入应限制在可信网络内。局域网模式下 MCP 端点会校验 `Host` 与 `Origin`：只接受回环和私网地址（`127.0.0.1`、`localhost`、`10/8`、`172.16/12`、`192.168/16`、`169.254/16`、`fe80::/10`、`fc00::/7`）并带监听端口，公网域名、公网 IP 或 `Origin: null` 会被 403 拒绝；免鉴权模式在局域网下不生效。APK 内只对回环地址放行明文流量。

正式版本通过仓库 Secrets 中固定的发布证书签名。若旧安装使用了不同的临时证书，首次切换需要卸载并重新扫码登录。

## 开发约定

- 本仓库的所有操作（读文件、提交、建分支、发 PR、查 CI、发 Release/tag）一律通过 GitHub MCP / GitHub API 完成，不要克隆或改动本地副本。
- 不在本机构建 APK 或原生库；构建、测试、打包、签名、发布一律由 GitHub Actions（`.github/workflows/android.yml`）完成，本地只做只读检查。
- 版本号只改 `gradle.properties`（`MIJIA_VERSION_NAME` / `MIJIA_VERSION_CODE`），并通过推送 `v<versionName>` 标签发布。

## 构建

需要 JDK 17、Android SDK Platform 37、Build Tools 36、Gradle 9.4.1、Rust 与 NDK r27c。Miuix 0.9.4 AAR 要求 `minCompileSdk=37`。启动图标 `app/res/drawable/app_icon.xml` 已提交在仓库里，原生构建所需的 JSON/技能资源也已入库，构建过程无需联网抓取。

```bash
mkdir -p app/lib/arm64-v8a
cp native/src-tauri/target/aarch64-linux-android/release/mijia-headless app/lib/arm64-v8a/libmijiaexec.so
./gradlew :app:assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`。本地缺少发布证书时 `assembleRelease` 会直接失败；非发布用途可显式传 `-PallowDebugReleaseSigning=true` 退回调试签名。完整说明见 [docs/BUILD.md](docs/BUILD.md)。GitHub Actions 在普通提交上构建调试 APK，在 `v*` 标签上使用固定证书构建并发布 Release。

## 许可

移植代码 MIT（见 [LICENSE](LICENSE)）；各第三方依赖遵循其各自许可。
