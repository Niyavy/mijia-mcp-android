package com.mijia.mcp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal enum class DeviceFilter(val label: String) {
    All("全部"),
    Online("在线"),
    Offline("离线")
}

internal data class DeviceEntry(
    val key: String,
    val did: String,
    val homeId: String,
    val roomId: String,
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

internal object DeviceListLoader {
    private const val MAX_PAGES = 200

    fun load(context: Context, onProgress: (String) -> Unit): DeviceListSnapshot {
        var attempts = 0
        while (true) {
            try {
                return loadOnce(context, onProgress)
            } catch (e: McpToolException) {
                if (e.kind != "staleCursor" || ++attempts >= 2) throw e
                onProgress("设备目录已更新，正在重新加载…")
            }
        }
    }

    private fun loadOnce(context: Context, onProgress: (String) -> Unit): DeviceListSnapshot {
        val client = McpClient(context)
        client.initialize()
        val devices = ArrayList<DeviceEntry>()
        val seenCursors = HashSet<String>()
        var cursor: String? = null
        var total = 0
        var partial = false
        var warnings = 0
        var pages = 0

        while (true) {
            if (pages >= MAX_PAGES) throw IOException("设备清单页数超过上限（$MAX_PAGES），已停止加载。")
            val args = JSONObject()
            if (cursor != null) args.put("cursor", cursor)
            val result = client.callTool("miot_list_devices", args)
            val structured = result.optJSONObject("structuredContent")
                ?: throw IOException("设备清单缺少结构化数据。")
            val items = structured.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                devices += parseDevice(item, devices.size)
            }
            val summary = structured.optJSONObject("summary")
            if (summary != null) {
                total = maxOf(total, summary.optInt("total", 0))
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

        val online = devices.count { it.online }
        val homes = devices.map { it.homeId.ifBlank { it.homeName } }.distinct().size
        val rooms = devices.map {
            it.homeId.ifBlank { it.homeName } + "\u0000" + it.roomId.ifBlank { it.roomName }
        }.distinct().size
        return DeviceListSnapshot(
            devices = devices,
            total = maxOf(total, devices.size),
            online = online,
            offline = devices.size - online,
            homes = homes,
            rooms = rooms,
            partial = partial || total > devices.size,
            warningCount = warnings,
            pages = pages
        )
    }

    private fun parseDevice(obj: JSONObject, index: Int): DeviceEntry {
        val did = obj.scalar("did") ?: ""
        val homeId = obj.scalar("home_id") ?: ""
        val roomId = obj.scalar("room_id") ?: ""
        val homeName = obj.scalar("homeName") ?: if (homeId.isBlank()) "共享设备" else "未命名家庭"
        val roomName = obj.scalar("roomName") ?: "未分配房间"
        val name = obj.scalar("name") ?: "未命名设备"
        val model = obj.scalar("model") ?: ""
        val online = obj.optBoolean("online", false)
        val shared = obj.optBoolean("shared", false)
        val ownerName = obj.scalar("ownerName") ?: ""
        // 服务端已经按真实设备 ID 去重；这里保留每一条目录行，避免同名同型号设备被错误合并。
        val key = index.toString()
        return DeviceEntry(key, did, homeId, roomId, homeName, roomName, name, model, online, shared, ownerName)
    }

    private fun JSONObject.scalar(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        val text = value.toString().trim()
        return text.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
