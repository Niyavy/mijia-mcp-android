# 更新日志

## 1.0.18（versionCode 18）

- 启动 App 时自动检查 GitHub 最新 Release（默认开启）；高级设置新增「启动时自动检查更新」开关，关闭后不再自动请求，但仍可手动检查更新。
- 启动图标改为指定绿色 MCP 图标，按 mipmap 密度提供 PNG：`app/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi}/app_icon.png`，Manifest 统一引用 `@mipmap/app_icon`。
- 修复图标资源提交与校验问题，确保 GitHub Actions 使用有效 PNG 构建 APK。

## 1.0.17（versionCode 17）

- 取代误发布的 1.0.16（当时 Release 里的资产是调试包）；下列 1.0.16 条目全部已包含在本版，1.0.16 不再作为正式包提供。
- 本版启用新的固定发布证书（CN=Mijia MCP Release，SHA-256 `b6293455997008e640a2965c63048595e01dc8e4280dd45358f9f46ff83dd289`，已存入仓库 Actions Secrets）；旧发布证书未入库，从旧版升级需先卸载再安装并重新扫码登录。

- 统一服务启动、停止和重启流程，配置修改后真正以新端口、Bearer 和工具开关启动原生服务；手动停止后自动恢复入口不会再次拉起。
- 设备清单改为保留服务端按设备 ID 去重后的每条目录记录，修复同名同型号设备被合并、统计数量不一致和同名家庭分组冲突；房间设备汇总只统计目标房间。
- 本机控制接口增加独立令牌，移除返回 MCP Bearer 的接口；Bearer 和控制令牌改由应用私有文件传入原生进程。默认仅监听回环地址，局域网访问必须启用 Bearer。
- Android 15 起使用 `specialUse` 前台服务并处理系统超时，精确定时不可用时降级为普通唤醒闹钟；root 模式需要用户明确启用，并能按记录的 PID 正确停止。
- 抽出统一 MCP 客户端，补齐 `notifications/initialized`、协议版本头、会话标识和结构化错误处理；自检不再把 JSON-RPC 错误显示为成功。
- Android 界面和 Rust headless 源码直接提交到仓库，移除 `ui-patches`、`patches` 构建步骤、旧版 `MainActivity`、历史 APK 和一次性工作流。普通提交构建调试包，标签发布使用固定签名证书。
- 发布链路只保留标签一条路：删除监听 `release-trigger` 的发布工作流（它会把 master 的调试包 `--clobber` 上传成 Release）；缺发布证书时 `assembleRelease` 直接失败，资产名禁止含 `debug`；启动图标改为仓库内矢量图，不再从旧 APK 提取。
- 恢复 `app/tests` 下被误删的 JVM 单测（`ServiceConfigTest`、`DeviceListRowsTest`），并新增“单测必须真实执行”断言；CI 新增 `native-tests` job 运行 `cargo test --no-default-features --features headless --lib`。
- 明文流量收紧：移除全局 `usesCleartextTraffic`，改用 `network_security_config`，只对回环地址放行明文。局域网模式下 MCP 端点不再关闭 Host/Origin 校验，改为只接受回环与私网地址并带监听端口（附 Rust 单测），免鉴权在局域网下不生效。
- `Deployer.alive()` 改为按记录的 PID 与 `/proc/<pid>/cmdline` 确认，不再因控制端口被其他应用占用而误判为已在运行；`ci/build-native.sh` 不再联网拉取上游资源，改为校验仓库内已提交的文件。

## 1.0.15（versionCode 15）

- 保活设置新增「隐藏后台卡片」开关：通过 `AppTask.setExcludeFromRecents` 隐藏最近任务卡片，避免平时清理后台时误划掉卡片导致服务中断；再次点击「显示后台卡片」即可恢复，状态持久化保存。
- 保活设置由四个按钮重排为五个：两行双列（忽略电池优化 / 自启动设置、root 免冻结 / 无障碍保活）+ 一行全宽「隐藏后台卡片 / 显示后台卡片」，并附当前状态与恢复方式提示。

## 1.0.14（versionCode 14）

- 移除高级设置中的「数据目录」按钮（普通用户无法查看该目录），诊断区改为全宽主按钮「查看运行日志」。
- 新增独立运行日志页面，风格参考设备清单：统计卡（工具调用/服务事件/异常提醒/记录总数）、搜索与分类筛选、友好中文摘要折叠原文、完整日志加载与清空确认。
- 原生 headless 侧记录每次 MCP 工具调用的时间、名称、耗时与成功/失败状态，日志页面直观展示工具使用记录。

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
