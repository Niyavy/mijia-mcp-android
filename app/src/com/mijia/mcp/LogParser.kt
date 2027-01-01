package com.mijia.mcp

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class LogFilter(val label: String) {
    All("全部"),
    Tool("工具调用"),
    Service("服务事件"),
    Error("异常提醒"),
    Raw("原始日志")
}

internal data class LogEntry(
    val time: String,
    val title: String,
    val detail: String,
    val raw: String,
    val filter: LogFilter,
    val badge: String,
    val success: Boolean? = null
)

internal data class LogSummary(
    val entries: List<LogEntry>,
    val toolCalls: Int,
    val toolErrors: Int,
    val serviceEvents: Int,
    val errors: Int
)

private val TOOL_LINE = Regex("\\[tool\\]\\s+ts=(\\d+)\\s+name=(\\S+)\\s+ms=(\\d+)\\s+status=(\\S+)")
private val TOOL_TITLES = mapOf(
    "miot_ask_assistant" to "云端助手",
    "get_assistant_task" to "任务查询",
    "cancel_assistant_task" to "取消任务",
    "miot_list_devices" to "设备清单",
    "list_rooms" to "房间目录",
    "get_room_devices" to "房间设备",
    "get_status" to "连接状态",
    "tools_search" to "工具检索",
    "skills_manage" to "技能说明"
)

internal object LogParser {
    fun parse(text: String): LogSummary {
        val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
        val entries = ArrayList<LogEntry>()
        var toolCalls = 0
        var toolErrors = 0
        var serviceEvents = 0
        var errors = 0
        var lastTime = ""

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val match = TOOL_LINE.find(line)
            if (match != null) {
                val ts = match.groupValues[1].toLongOrNull() ?: 0L
                val time = if (ts > 0) timeFormat.format(Date(ts)) else ""
                if (time.isNotEmpty()) lastTime = time
                val name = match.groupValues[2]
                val ms = match.groupValues[3].toLongOrNull() ?: 0L
                val ok = match.groupValues[4] == "ok"
                val title = TOOL_TITLES[name] ?: name
                toolCalls++
                if (!ok) toolErrors++
                entries += LogEntry(
                    time = time,
                    title = "MCP 工具 · $title",
                    detail = "${if (ok) "调用成功" else "调用失败"} · 耗时 ${ms} ms · $name",
                    raw = line,
                    filter = LogFilter.Tool,
                    badge = if (ok) "成功" else "失败",
                    success = ok
                )
                continue
            }

            val friendly = translate(line)
            val isError = friendly.second
            val isService = friendly.third
            if (isError) errors++
            if (isService) serviceEvents++
            entries += LogEntry(
                time = lastTime,
                title = friendly.first,
                detail = line,
                raw = line,
                filter = when {
                    isError -> LogFilter.Error
                    isService -> LogFilter.Service
                    else -> LogFilter.All
                },
                badge = if (isError) "异常" else if (isService) "服务" else "记录",
                success = if (isError) false else null
            )
        }
        return LogSummary(entries.asReversed(), toolCalls, toolErrors, serviceEvents, errors)
    }

    /** 返回：友好标题、是否异常、是否服务事件。 */
    private fun translate(line: String): Triple<String, Boolean, Boolean> {
        val lower = line.lowercase(Locale.ROOT)
        return when {
            line.startsWith("[app]") -> Triple("应用操作", false, true)
            line.startsWith("mijia-headless ready:") -> Triple("MCP 核心服务已就绪", false, true)
            line.contains("[deployer] started as app uid") -> Triple("核心服务已启动（App 身份）", false, true)
            line.contains("[deployer] started via su") -> Triple("核心服务已启动（root 身份）", false, true)
            line.contains("[deployer] app-uid start timed out") || line.contains("[deployer] root start timed out") ->
                Triple("核心服务启动超时", true, true)
            line.contains("[deployer] 缺少可执行文件") -> Triple("缺少原生程序，请重新安装 APK", true, true)
            line.contains("[deployer] app-uid exec failed") || line.contains("[deployer] su exec failed") ->
                Triple("核心服务启动失败", true, true)
            line.contains("[service] startForegroundService rejected") ->
                Triple("系统限制了后台启动前台服务", true, true)
            line.contains("[service] root start-foreground-service") ->
                Triple("root 兜底启动前台服务", false, true)
            line.contains("[service] root fallback failed") ->
                Triple("root 兜底启动未成功", true, true)
            line.startsWith("[deployer]") || line.startsWith("[service]") ->
                Triple("服务状态变化", false, true)
            lower.contains("panic") || lower.contains("exception") || lower.contains("error") ||
                lower.contains("failed") || lower.contains("timeout") || line.contains("失败") ||
                line.contains("异常") || line.contains("超时") || line.contains("拒绝") ->
                Triple("运行异常", true, false)
            else -> Triple("运行记录", false, false)
        }
    }
}
