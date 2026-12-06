# 更新日志

## 1.0.4（versionCode 4）

- 新增**免鉴权模式**：原生 `bearer_rejection()` 支持 `MIJIA_NO_AUTH=1`，开启后 MCP 端点不校验 `Authorization`。App 高级设置增加开关，配置复制 / 自检 / MCP 调用同步适配。
- 新增**无障碍保活服务** `MijiaKeepAliveService`：常驻看护前台服务与原生进程，每分钟检测一次，掉线自动拉起；不读取屏幕内容。高级设置提供入口与开启状态显示。
- 升级 patch 中的 headless 补丁，需要重新编译 `libmijiaexec.so` 才能使用免鉴权模式；release 内的 APK 已内置新原生库。
- 版本号提升至 1.0.4 / versionCode 4。
- 完善 README：配置表、控制 API、故障排查、安全说明；新增构建文档与更新日志。

> 升级注意：1.0.4 与 1.0.3 签名不同，无法覆盖安装，需卸载后重装并重新扫码登录。

## 1.0.3（versionCode 3）

- 首个发布版本。
- 移植上游扫码登录与云端助手授权。
- MCP Streamable HTTP + Bearer，七个工具与上游一致。
- 局域网接入、端口 / Bearer / 监听地址配置、开机自启、前台服务保活。
- keyring 替换为 AES-256-GCM 加密文件，凭据存于 App 私有目录。
