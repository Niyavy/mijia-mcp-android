# 更新日志

## 1.0.13（versionCode 13）

- 优化高级设置排版：按「连接与自启」「MCP 工具服务」「保活与诊断」分区，统一分区标题与间距。
- 保活与诊断按钮由 6 个全宽竖排改为双列网格，并拆分为「保活设置」「诊断」两个子组；无障碍保活状态改为醒目的色标提示。

## 1.0.12（versionCode 12）

- 修复「划掉后台后进程自启但核心服务未启动」：新增 `MijiaApp` 进程级启动入口、`MijiaService.onTaskRemoved` + AlarmManager 定时补拉 `RestartReceiver`，覆盖 OEM 自启只拉进程、不派发开机广播的场景。
- 启动前台服务被后台限制拒绝时，自动尝试 root 身份拉起并直接兜底启动原生 MCP 进程；补充 `USER_UNLOCKED` 广播与延迟重试。
- 新增 `Prefs.serviceWanted` 状态，手动「停止」后不会被自启、定时补拉或无障碍看护误拉起；原生进程日志增加启动失败原因，便于排查。

## 1.0.9（versionCode 9）

- 新增独立「设备清单」页面：自动循环读取 MCP 分页游标，展示全部设备，不再截断 5000 字。
- 设备清单按家庭与房间分组，支持搜索设备\/型号\/房间、在线\/离线筛选，并显示设备总数、在线\/离线、家庭与房间数量。
- 重做设备卡片排版：状态色块、在线标签、型号与共享来源信息，适配浅色\/深色主题。
- 设备清单支持刷新、加载进度与失败重试。

## 1.0.8（versionCode 8）

- 修复扫码确认后米家会话交换失败：二维码与 STS 交换改用同一稳定安装标识和对应客户端 UA。
- 会话交换失败将显示 HTTP 状态\/无有效 Cookie 分类，便于区分风控、网关与服务端问题；不记录认证响应、Cookie 或登录票据。
- 删除原先落盘完整轮询 JSON 的诊断代码，避免 `ssecurity` 等登录材料明文残留。
- 修复 0002–0004 构建补丁的 EOF\/hunk 格式，CI 现在逐个检查并应用六个 native 补丁。

## 1.0.7（versionCode 7）

- 修复 1.0.6 启动时系统栏初始化过早导致的 `WindowInsetsController` 空指针闪退。
- 补充 targetSdk 35 下 dataSync 前台服务所需权限，并去重权限声明。

## 1.0.6（versionCode 6）

- 主界面迁移到 Kotlin + Jetpack Compose，并真正接入 Miuix 0.9.4：卡片、按钮、输入框、开关、复选框和对话框均使用 Miuix 组件。
- 主题跟随系统深浅色。
- 构建系统迁移到 Gradle + AGP 9.2，保留 Java 服务、原生 headless 进程和现有 SharedPreferences 数据。
- GitHub Actions 继续编译 Rust\/NDK 原生程序，改用 Gradle 组装并签名 APK。

> 升级注意：CI 使用 `CN=Mijia CI` 调试证书；签名不同时需卸载旧版后重装并重新扫码登录。

## 1.0.5（versionCode 5）

- 新增**高级设置 → MCP 工具服务**：先说明九个工具的职责（清单、房间目录、连接状态、工具检索、技能说明只读；控制、场景、自动化经米家云端助手执行），再给出逐项开关，并可一键「全部启用」「仅只读工具」「应用并重启」。
- 停用的工具不再出现在 `tools\/list` 与 `tools_search` 结果中，直接调用返回 `toolDisabled`；工具数量与 schema 随开关变化。
- 原生侧新增 `MIJIA_DISABLED_TOOLS`（逗号分隔）环境变量与 `mcp_core::tool_filter`（`OnceLock` 缓存、空集合零开销），由 App 在启动服务时下发，重启后生效。
- 新增 `patches\/0004-mcp-tool-toggles.patch`，构建链当时变为四个补丁；README 的构建、配置项、故障排查与 1.0.5 版本信息同步更新。
- 版本号提升至 1.0.5 \/ versionCode 5，Release 由 CI 直接发布（`v1.0.5`，产物 `mijia-mcp-1.0.5.apk`）。

> 升级注意：1.0.5 由 CI 调试证书 `CN=Mijia CI` 签名，与 1.0.4 证书不同，无法覆盖安装，需卸载后重装并重新扫码登录。

## 1.0.4（versionCode 4）

- 新增**免鉴权模式**：原生 `bearer_rejection()` 支持 `MIJIA_NO_AUTH=1`，开启后 MCP 端点不校验 `Authorization`。App 高级设置增加开关，配置复制\/自检\/MCP 调用同步适配。
- 新增**无障碍保活服务** `MijiaKeepAliveService`：常驻看护前台服务与原生进程，每分钟检测一次，掉线自动拉起；不读取屏幕内容。高级设置提供入口与开启状态显示。
- 升级 patch 中的 headless 补丁，需要重新编译 `libmijiaexec.so` 才能使用免鉴权模式；release 内的 APK 已内置新原生库。
- 版本号提升至 1.0.4 \/ versionCode 4。
- 完善 README：配置表、控制 API、故障排查、安全说明；新增构建文档与更新日志。

> 升级注意：1.0.4 与 1.0.3 签名不同，无法覆盖安装，需卸载后重装并重新扫码登录。

## 1.0.3（versionCode 3）

- 首个发布版本。
- 移植上游扫码登录与云端助手授权。
- MCP Streamable HTTP + Bearer，七个工具与上游一致。
- 局域网接入、端口\/Bearer\/监听地址配置、开机自启、前台服务保活。
- keyring 替换为 AES-256-GCM 加密文件，凭据存于 App 私有目录。
