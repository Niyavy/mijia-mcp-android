# 米家 MCP · Android（Unofficial）

把 [米家桌面版 mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)（Tauri 2 + Rust 的 Windows 米家客户端）的**扫码登录**和 **MCP 服务**移植到 Android 手机，让手机成为一台常开的米家 MCP 服务器，保留云端设备控制能力。

> 参考项目：[ALittlePandaMan/mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)
> 本项目是独立第三方移植，与小米/米家无隶属关系；上游原创代码为 MIT 许可。

[![APK 1.0.4](https://img.shields.io/badge/APK-1.0.4-2563eb)](release/mijia-mcp-1.0.4.apk)
[![License](https://img.shields.io/badge/license-MIT-green)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%208%2B-orange)](https://developer.android.com)

| 项 | 值 |
| --- | --- |
| 包名 | `com.mijia.mcp` |
| 最新版本 | 1.0.4（versionCode 4） |
| 体积 | 约 2.9 MB |
| ABI | arm64-v8a |
| 最低系统 | Android 8.0（API 26） |
| 实测设备 | Redmi 25060RK16C，Android 17（API 37），arm64 |
| MCP 协议 | Streamable HTTP，JSON-RPC 2.0 |

---

## 目录

- [特性](#特性)
- [工作原理](#工作原理)
- [安装与升级](#安装与升级)
- [使用指南](#使用指南)
  - [扫码登录](#扫码登录)
  - [MCP 客户端接入](#mcp-客户端接入)
  - [免鉴权模式](#免鉴权模式)
  - [后台保活](#后台保活)
- [配置项](#配置项)
- [控制 API](#控制-api)
- [构建](#构建)
- [安全](#安全)
- [故障排查](#故障排查)
- [目录结构](#目录结构)
- [许可](#许可)

## 特性

- 扫码登录：一次扫码同时完成米家登录 + 云端助手授权，登录态持久化
- MCP Streamable HTTP：九个工具：`miot_ask_assistant`、`get_assistant_task`、`cancel_assistant_task`、`miot_list_devices`、`get_status`、`tools_search`、`skills_manage`，新增 `list_rooms`、`get_room_devices` 房间目录查询
- 家庭/设备清单（5 分钟缓存、游标翻页），以及按家庭与房间查询设备目录；云端设备控制与读数、场景与自动化
- 局域网接入：端口、Bearer、监听地址均可配置
- **免鉴权模式**：客户端无需 Bearer，直接按 URL 连接
- **无障碍保活**：系统无障碍服务常驻看护，前台服务或原生进程掉线自动拉起
- 开机自启、前台服务 + `PARTIAL_WAKE_LOCK`、root 免冻结白名单
- 退出登录/切换账号（`POST /logout`）

未移植（依赖 Windows 桌面环境）：桌面小组件、多路摄像头监控/回看/对讲、插件运行时（wasmi）、本地直连（miiocli/HID）、应用内更新。

## 工作原理

上游把登录、云端会话、设备控制、MCP 全部放在 Rust 后端（`src-tauri`，约 8 万行），前端只做渲染。移植的核心不是改 UI，而是把后端从 Tauri 里取出来单独跑：

- 用 `headless` feature 编出一条独立链路：MCP（Streamable HTTP）+ 环回控制 API（扫码、状态、退出登录）。
- 用一个最小 `AppHandle` 替身（`state()` + 空 `emit()`）让上游 MCP 引擎不需要 Tauri 即可运行。
- keyring 换成 AES-256-GCM 加密文件（Android 没有 keyring 3.6.3 后端）。
- 前端不打包，改用原生 Java 界面：启停服务、扫码登录、MCP 接入信息、自检。

APK 侧的关键点：

- Rust 可执行文件以 `lib/arm64-v8a/libmijiaexec.so` 打进 APK。Android 禁止 App 执行自己数据目录里的文件（API 29+ W^X），但**允许执行 `nativeLibraryDir` 里的文件**，所以无需 root。
- 前台服务拉起子进程，`START_STICKY` + `PARTIAL_WAKE_LOCK`；直接执行失败时回退 `su -c`。
- 数据目录：`/data/user/0/com.mijia.mcp/files/mijia-headless/`（`master.key`、`cred-*.bin`、`run.log`）。

1.0.4 起，鉴权判定集中在 `src-tauri/src/mcp/transport.rs` 的 `bearer_rejection()`：headless 构建读取 `MIJIA_NO_AUTH`，为 `1` / `true` 时直接放行，不比对 `Authorization`。

## 安装与升级

1. 下载 [release/mijia-mcp-1.0.4.apk](release/mijia-mcp-1.0.4.apk) 并安装。
2. 打开「米家 MCP」，点「获取二维码」扫码登录。
3. 在「高级设置」里按需开启局域网、免鉴权、无障碍保活。

**从 1.0.3 升级**：1.0.3 与 1.0.4 的签名证书不同（1.0.3 为 `CN=MijiaLauncher`，1.0.4 为调试签名），Android 不允许覆盖安装。需先卸载旧版，再安装新版，然后重新扫码登录。如果你持有旧版签名 keystore，可用它重新签名 1.0.4 实现无缝升级。

## 使用指南

### 扫码登录

1. 打开 App →「获取二维码」。
2. 用米家 App/系统扫一扫的**相册识别**功能识别屏幕上的二维码（同一台手机最方便），或用另一台设备对着屏幕扫。
3. 扫码后切回本 App，登录流程会自动确认。
4. 顶部状态卡片显示「账号 · 已登录」和「助手 · 已授权」即完成。

### MCP 客户端接入

默认鉴权模式的配置：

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

App 内「复制配置」按钮会直接生成这段 JSON，包含当前局域网 IP、端口和 Bearer。同一局域网内的 Claude Desktop、Cursor、Cline 等支持 Streamable HTTP 的客户端均可使用。

### 免鉴权模式

在「高级设置」勾选「免鉴权模式（客户端无需 Bearer）」并保存后：

- 原生进程收到 `MIJIA_NO_AUTH=1`，MCP 端点不再校验 `Authorization`；
- 客户端配置只需要 URL，不需要 `headers`；
- App 内「复制配置」自动省略 `headers` 字段，「复制 Bearer」会提示当前为免鉴权模式；
- App 自检请求也不再发送 Bearer。

```json
{
  "mcpServers": {
    "mijia": {
      "type": "streamable-http",
      "url": "http://<手机局域网IP>:8765/mcp"
    }
  }
}
```

> 此功能需要 1.0.4 或更新版本的原生库。旧版 `libmijiaexec.so` 不识别 `MIJIA_NO_AUTH`，即使 App 端打开开关也不会生效。

### 后台保活

Android OEM 会冻结后台进程：端口仍在监听、TCP 能建连，但没有响应，MCP 客户端表现为超时。按以下顺序加固：

1. 系统设置 → 应用信息 → 省电策略 → **无限制**，并允许自启动。
2. App「高级设置 → 保活」→「root 免冻结」（需 root）：把包名加入 `deviceidle` 白名单，并放行 `RUN_IN_BACKGROUND` / `RUN_ANY_IN_BACKGROUND`。
3. 点「无障碍保活」→ 系统无障碍列表 → 打开「米家 MCP 保活」。该服务不读取屏幕内容、不执行手势，只订阅窗口状态事件，每分钟检查一次前台服务与原生进程，掉线即自动拉起。设置页下方会显示「无障碍保活 · 已开启 / 未开启」。

## 配置项

所有配置保存在 App 私有 `SharedPreferences`（`mijia_cfg`），启动服务时转换为环境变量传给原生进程：

| App 设置 | SharedPreferences 键 | 环境变量 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| MCP 端口 | `port` | `MIJIA_MCP_PORT` / `MIJIA_BIND_ADDR` | `8765` | MCP 监听端口 |
| 监听地址 | `bind` | `MIJIA_BIND_ADDR` | `0.0.0.0` | `0.0.0.0` 允许局域网 |
| 允许局域网 | `allow_lan` | `MIJIA_ALLOW_LAN` | `true` | 关闭 Host/Origin DNS-rebinding 校验 |
| Bearer 密钥 | `bearer` | `MIJIA_BEARER_KEY` | 首次生成 24 位 | 鉴权模式下的访问令牌 |
| 免鉴权 | `no_auth` | `MIJIA_NO_AUTH` | `false` | `1` / `true` 时跳过 Bearer 校验 |
| 开机自启 | `autostart` | — | `true` | 接收 `BOOT_COMPLETED` 后拉起服务 |

控制 API 固定监听 `127.0.0.1:<port+1>`（默认 `8766`），不对外暴露。

## 控制 API

仅供 App 本机使用，全部监听回环地址：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/status` | 服务状态、会话、助手授权状态 |
| GET | `/mcp/key` | 读取当前 Bearer |
| POST | `/login` | 发起扫码登录，返回 attemptId/二维码 |
| POST | `/login/poll` | 轮询登录结果 |
| POST | `/assistant/start` | 发起云端助手授权 |
| POST | `/assistant/poll` | 轮询助手授权结果 |
| POST | `/logout` | 退出登录 |

## 构建

详见 [docs/BUILD.md](docs/BUILD.md)。简要流程：

```bash
# 1) 取上游源码并打补丁
git clone --branch v0.1.4 https://github.com/ALittlePandaMan/mijia-desktop.git
# 锁定 headless 补丁对应的上游基线：4034ec900869f95c6f9fadfef95468c57418fb93
cd mijia-desktop
git apply /path/to/patches/0001-android-headless.patch
git apply /path/to/patches/0002-room-directory-tools.patch

# 2) 编译 headless 二进制（链接器指向 clang 包装脚本）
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

## 安全

- 账号凭据只存 App 私有目录，AES-256-GCM 加密，master key 单独 0600；不出现在 DTO、日志、MCP 结果中。
- 默认要求 Bearer；扫码/密钥/退出登录等控制接口只监听 `127.0.0.1`。
- 局域网模式会关闭 Host/Origin 的 DNS-rebinding 校验（否则手机 IP 直连会被拒），Bearer 是唯一门槛，建议定期点「随机密钥」。
- **免鉴权模式会移除唯一门槛**：同网段任何设备都能直接调用设备控制。仅在可信局域网或本机回环场景开启；开启后建议把监听地址改成 `127.0.0.1`，至少不要在公共 Wi-Fi 上使用。
- 无障碍保活服务不读取屏幕内容、不执行手势、不采集用户数据。
- 云端返回按不可信数据处理；MCP 结果的 `outcome=unconfirmed` 表示云端已受理但未做硬件核验。

## 故障排查

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| MCP 客户端超时，App 显示「运行中」 | 后台进程被 OEM 冻结，端口仍在但没有响应 | 完成上面「后台保活」三步；看 App「运行日志」确认 |
| 请求返回 401 | Bearer 不匹配，或未开启免鉴权却没带 Authorization | 用「复制 Bearer」重新获取；或开启免鉴权模式 |
| 开启免鉴权后仍返回 401 | 使用的是旧版原生库 | 升级到 1.0.4 APK（内置新原生库） |
| 启动失败，日志出现 `portInUse` | 端口被占用 | 在高级设置换一个端口 |
| 手机 IP 直连被拒绝 | Host/Origin 校验 | 打开「允许局域网访问」 |
| 无法覆盖安装旧版 | 签名证书不同 | 先卸载旧版再安装，见「安装与升级」 |

查看日志：App「高级设置 → 诊断 → 运行日志」，或直接读 `/data/user/0/com.mijia.mcp/files/mijia-headless/run.log`。

## 目录结构

```
app/                     Android 工程（Manifest / res / Java / build.sh / ZipPack）
  src/com/mijia/mcp/      Java 源码
    MainActivity.java      界面与配置
    MijiaService.java      前台服务
    MijiaKeepAliveService.java  无障碍保活看护
    Deployer.java          原生进程管理
    Prefs.java             配置存储
    Net.java               本机 HTTP 客户端
    BootReceiver.java      开机自启
  res/xml/                无障碍服务配置
patches/                 针对上游 mijia-desktop 的 headless 补丁
  0001-android-headless.patch
  0002-room-directory-tools.patch
  README.md、docs/BUILD.md 锁定可应用补丁的上游 v0.1.4
release/                 已签名 APK
```

## 许可

移植代码 MIT（见 [LICENSE](LICENSE)），上游米家桌面版同样是 MIT；第三方素材、字体与依赖遵循各自许可。
