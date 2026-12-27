package com.mijia.mcp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.HashMap

internal enum class DeviceFilter(val label: String) {
    All("全部"),
    Online("在线"),
    Offline("离线")
}

internal data class DeviceEntry(
    val key: String,
    val homeId: String,
    val homeName: String,
    val roomName: String,
    val name: String,
    val model: String,
    val online: Boolean,
    val shared: Boolean,
    val ownerName: String
)

internal data class DeviceListSnapshot(
    val devices: List<DeviceEntry>,
    val total: Int,
    val online: Int,
    val offline: Int,
    val homes: Int,
    val rooms: Int,
    val partial: Boolean,
    val warningCount: Int,
    val pages: Int
)

internal class DeviceListException(val kind: String, message: String) : IOException(message)

internal object DeviceListLoader {
    private const val MAX_PAGES = 200

    fun load(context: Context, onProgress: (String) -> Unit): DeviceListSnapshot {
        var attempts = 0
        while (true) {
            try {
                return loadOnce(context, onProgress)
            } catch (e: DeviceListException) {
                if (e.kind != "staleCursor" || ++attempts >= 2) throw e
                onProgress("设备目录已更新，正在重新加载…")
            }
        }
    }

    private fun loadOnce(context: Context, onProgress: (String) -> Unit): DeviceListSnapshot {
        val url = mcpUrl(context)
        val session = initialize(context, url)
        val devices = LinkedHashMap<String, DeviceEntry>()
        val seenCursors = HashSet<String>()
        var cursor: String? = null
        var total = 0
        var onlineFromSummary: Int? = null
        var partial = false
        var warnings = 0
        var pages = 0

        while (true) {
            if (pages >= MAX_PAGES) throw IOException("设备清单页数超过上限（$MAX_PAGES），已停止加载。")
            val args = JSONObject()
            if (cursor != null) args.put("cursor", cursor)
            val structured = callTool(context, url, session, args)
            val items = structured.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val entry = parseDevice(item)
                devices.putIfAbsent(entry.key, entry)
            }
            val summary = structured.optJSONObject("summary")
            if (summary != null) {
                total = maxOf(total, summary.optInt("total", 0))
                onlineFromSummary = summary.optInt("online", 0)
                partial = partial || summary.optBoolean("partial", false)
                warnings = maxOf(warnings, summary.optJSONArray("warnings")?.length() ?: 0)
            }
            total = maxOf(total, structured.optInt("total", 0), devices.size)
            pages++
            onProgress("正在加载设备清单… 第 $pages 页 · 已获取 ${devices.size}/${maxOf(total, devices.size)} 台")
            val next = structured.scalar("cursor")
            if (next == null) break
            if (!seenCursors.add(next)) throw IOException("设备清单分页游标重复，已停止加载。")
            cursor = next
        }

        val list = devices.values.toList()
        val online = onlineFromSummary ?: list.count { it.online }
        val homes = list.map { it.homeName }.distinct().size
        val rooms = list.map { it.homeName + "\u0000" + it.roomName }.distinct().size
        return DeviceListSnapshot(
            devices = list,
            total = maxOf(total, list.size),
            online = online,
            offline = maxOf(list.size - online, 0),
            homes = homes,
            rooms = rooms,
            partial = partial || total > list.size,
            warningCount = warnings,
            pages = pages
        )
    }

    private fun parseDevice(obj: JSONObject): DeviceEntry {
        val homeId = obj.scalar("home_id") ?: ""
        val homeName = obj.scalar("homeName") ?: if (homeId.isBlank()) "共享设备" else "未命名家庭"
        val roomName = obj.scalar("roomName") ?: "未分配房间"
        val name = obj.scalar("name") ?: "未命名设备"
        val model = obj.scalar("model") ?: ""
        val online = obj.optBoolean("online", false)
        val shared = obj.optBoolean("shared", false)
        val ownerName = obj.scalar("ownerName") ?: ""
        val key = listOf(homeId, homeName, roomName, name, model).joinToString("|")
        return DeviceEntry(key, homeId, homeName, roomName, name, model, online, shared, ownerName)
    }

    private fun initialize(context: Context, url: String): String? {
        val params = JSONObject()
            .put("protocolVersion", "2025-06-18")
            .put("capabilities", JSONObject())
            .put("clientInfo", JSONObject().put("name", "android-app").put("version", "1.2"))
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1)
            .put("method", "initialize").put("params", params)
        val session = arrayOfNulls<String>(1)
        val raw = Net.request("POST", url, body.toString(), headers(context, null), 15000, session)
        if (Net.payload(raw).isEmpty()) throw IOException("MCP 握手无响应。")
        return session[0]
    }

    private fun callTool(context: Context, url: String, session: String?, args: JSONObject): JSONObject {
        val params = JSONObject().put("name", "miot_list_devices").put("arguments", args)
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 3)
            .put("method", "tools/call").put("params", params)
        val raw = Net.request("POST", url, body.toString(), headers(context, session), 60000, null)
        val payload = Net.payload(raw)
        if (payload.isEmpty()) throw IOException("MCP 未返回设备清单。")
        val response = JSONObject(payload)
        val rpcError = response.optJSONObject("error")
        if (rpcError != null) throw IOException(rpcError.optString("message", "MCP 调用失败。"))
        val result = response.optJSONObject("result") ?: throw IOException("MCP 返回格式无效。")
        val structured = result.optJSONObject("structuredContent")
        if (result.optBoolean("isError", false)) {
            val kind = structured?.scalar("kind") ?: ""
            val message = structured?.scalar("message")
                ?: result.optJSONArray("content")?.optJSONObject(0)?.scalar("text")
                ?: "设备清单加载失败。"
            if (kind.isNotBlank()) throw DeviceListException(kind, message)
            throw IOException(message)
        }
        return structured ?: throw IOException("设备清单缺少结构化数据。")
    }

    private fun headers(context: Context, session: String?): HashMap<String, String> =
        HashMap<String, String>().apply {
            if (!Prefs.noAuth(context)) put("Authorization", "Bearer ${Prefs.bearer(context)}")
            put("Accept", "application/json, text/event-stream")
            put("Content-Type", "application/json")
            if (!session.isNullOrBlank()) put("mcp-session-id", session)
        }

    private fun mcpUrl(context: Context): String {
        val configured = Prefs.mcpBindHost(context)
        val host = if (configured == "0.0.0.0" || configured == "::") "127.0.0.1" else configured
        return "http://$host:${Prefs.port(context)}/mcp"
    }

    private fun JSONObject.scalar(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        val text = value.toString().trim()
        return text.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
