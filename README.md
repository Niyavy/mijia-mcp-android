# 米家 MCP · Android（Unofficial）

把 [米家桌面版 mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)（Tauri 2 + Rust 的 Windows 米家客户端）的**扫码登录**和**MCP 服务**移植到 Android 手机，保留云端设备控制能力。

> 参考项目：[ALittlePandaMan/mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)
> 本项目是独立第三方移植，与小米 / 米家无隶属关系；上游原创代码为 MIT 许可。

[![release](https://img.shields.io/badge/APK-1.0.3-2563eb)](release/mijia-mcp-1.0.3.apk)

| 项 | 值 |
| --- | --- |
| 包名 | `com.mijia.mcp` |
| 版本 | 1.0.3（versionCode 3） |
| 体积 | 约 2.9 MB |
| ABI | arm64-v8a |
| 最低系统 | Android 8.0（API 26） |
| 实测设备 | Redmi 25060RK16C，Android 17（API 37），arm64 |

---

## 1. 它做了什么

上游把登录、云端会话、设备控制、MCP 全部放在 Rust 后端（`src-tauri`，约 8 万行），前端只做渲染。因此移植的核心不是改 UI，而是把后端从 Tauri 里取出来单独跑：

- 用 `headless` feature 编出一条独立链路：MCP（Streamable HTTP）+ 环回控制 API（扫码、状态、退出登录）。
- 用一个最小 `AppHandle` 替身（`state()` + 空 `emit()`）让上游 MCP 引擎不需要 Tauri 即可运行。
- keyring 换成 AES-256-GCM 加密文件（Android 没有 keyring 3.6.3 后端）。
- 前端不打包，改用原生 Java 界面：启停服务、扫码登录、MCP 接入信息、自检。

APK 侧的关键点：

- Rust 可执行文件以 `lib/arm64-v8a/libmijiaexec.so` 打进 APK。Android 禁止 App 执行自己数据目录里的文件（API 29+ W^X），但**允许执行 `nativeLibraryDir` 里的文件**，所以无需 root。
- 前台服务拉起子进程，`START_STICKY` + `PARTIAL_WAKE_LOCK`；直接执行失败时回退 `su -c`。
- 数据目录：`/data/user/0/com.mijia.mcp/files/mijia-headless/`（`master.key`、`cred-*.bin`、`run.log`）。

## 2. 功能

已支持：

- 扫码登录（一次扫码同时完成米家登录 + 云端助手授权），登录态持久化
- MCP Streamable HTTP + Bearer，七个工具与上游一致：
  `miot_ask_assistant`、`get_assistant_task`、`cancel_assistant_task`、`miot_list_devices`、`get_status`、`tools_search`、`skills_manage`
- 家庭 / 设备清单（5 分钟缓存、游标翻页）、云端设备控制与读数、场景与自动化
- 局域网接入、端口 / Bearer / 监听地址配置、开机自启、前台服务保活
- 退出登录 / 切换账号（`POST /logout`）

未移植（依赖 Windows 桌面环境）：桌面小组件、多路摄像头监控/回看/对讲、插件运行时（wasmi）、本地直连（miiocli/HID）、应用内更新。

## 3. 构建

前置：Rust 1.98+、`aarch64-linux-android` target、NDK、`aapt2` / `javac` / `zipalign` / `apksigner`、一个 platform `android.jar`（API 34 用于编译）。

```bash
# 1) 取上游源码并打补丁
git clone https://github.com/ALittlePandaMan/mijia-desktop.git
cd mijia-desktop
git apply /path/to/patches/0001-android-headless.patch

# 2) 编译 headless 二进制（链接器指向 NDK clang 包装脚本）
cd src-tauri
CC_aarch64_linux_android=<clang-wrapper> \
CXX_aarch64_linux_android=<clang-wrapper> \
AR_aarch64_linux_android=ar \
CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=<clang-wrapper> \
cargo build --release --no-default-features --features headless \
  --target aarch64-linux-android

# 3) 打进 APK（无 Gradle）
cp target/aarch64-linux-android/release/mijia-headless ../app/lib/arm64-v8a/libmijiaexec.so
cd ../app && sh build.sh
# 产物：app/mijia-mcp-android.apk
```

`app/build.sh` 全流程为 `aapt2 compile/link` → `javac` → `d8` → 自写 `ZipPack` 打包 → `zipalign` → `apksigner`，冷构建约 40 秒。

## 4. 使用

1. 安装 `release/mijia-mcp-1.0.3.apk`，打开「米家 MCP」。
2. 「获取二维码」→ 用米家/扫一扫的**相册**识别（同一台手机），或另一台设备对着屏幕扫。扫码后切回本 App 自动确认。
3. 保活：**应用信息 → 省电策略 → 无限制**，并允许自启动。被系统冻结时端口仍在监听但不响应，MCP 客户端会超时——这是最常见的问题。已 root 设备可用「root 免冻结」按钮一次性加白名单。

MCP 客户端配置：

```json
{
  "mcpServers": {
    "mijia": {
      "type": "streamable-http",
      "url": "http://<手机局域网IP>:8765/mcp",
      "headers": { "Authorization": "Bearer <App 内复制的 Bearer>" }
    }
  }
}
```

App 内「复制配置」直接生成这段。

## 5. 安全

- 账号凭据只存 App 私有目录，AES-256-GCM 加密，key 单独 0600；不出现在 DTO、日志、MCP 结果中。
- MCP 端口默认要求 Bearer；扫码 / 密钥 / 退出登录等控制接口只监听 `127.0.0.1`。
- 局域网模式会关闭 Host/Origin 的 DNS-rebinding 校验（否则手机 IP 直连会被拒），Bearer 是唯一门槛，建议定期「随机密钥」。
- 云端返回按不可信数据处理；MCP 结果的 `outcome=unconfirmed` 表示云端已受理但未做硬件核验。

## 6. 目录

```
app/                 Android 工程（Manifest / res / Java / build.sh / ZipPack）
patches/             针对上游 mijia-desktop 的 headless 补丁
release/             已签名 APK
```

## 7. 许可

移植代码 MIT（见 `LICENSE`），上游米家桌面版同样是 MIT；第三方素材、字体与依赖遵循各自许可。
