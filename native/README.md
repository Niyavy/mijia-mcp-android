# 原生 MCP 后端

本目录是基于 [ALittlePandaMan/mijia-desktop](https://github.com/ALittlePandaMan/mijia-desktop)
提交 `4034ec900869f95c6f9fadfef95468c57418fb93`（`v0.1.4`）维护的 Android headless 源码。
上游代码以 MIT 许可发布，许可文本见 `UPSTREAM_LICENSE`。

与上游相比，本目录直接包含以下 Android 适配：

- 无 Tauri 窗口的 `mijia-headless` 可执行入口、文件凭据存储和前台 MCP 服务。
- 本机控制接口令牌校验，以及从私有文件读取 MCP Bearer。
- 房间目录、房间设备、可读目录投影和逐项 MCP 工具开关。
- 稳定的客户端安装标识和二维码登录客户端身份。
- MCP 工具调用耗时与结果日志。

构建方式和产物路径见仓库根目录的 `docs/BUILD.md`。
