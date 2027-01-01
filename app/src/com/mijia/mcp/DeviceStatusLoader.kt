package com.mijia.mcp

import android.content.Context
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal enum class PropertyState(val label: String) {
    Ok(""), Unavailable("暂未读到"), Error("读取失败"), Offline("离线"),
    Unsupported("不支持"), Stale("过期")
}

internal data class PropertyValue(
    val name: String,
    val state: PropertyState,
    val text: String,
    val unit: String = "",
    val stale: Boolean = false
) {
    val display: String
        get() = when (state) {
            PropertyState.Ok -> if (unit.isBlank()) text else "$text$unit"
            PropertyState.Stale -> "$text（过期）"
            else -> state.label
        }
}

internal data class DeviceStatusSnapshot(
    val did: String,
    val readAtMs: Long,
    val status: String,
    val properties: List<PropertyValue>,
    val error: String? = null
) {
    val summary: String
        get() = properties
            .sortedBy { indexOfPriority(it.name) }
            .take(MAX_SUMMARY_PROPERTIES)
            .joinToString(" · ") { "${DeviceStatusLoader.labelOf(it.name)} ${it.display}" }

    private fun indexOfPriority(name: String): Int {
        val index = PRIORITY_NAMES.indexOf(name)
        return if (index < 0) PRIORITY_NAMES.size else index
    }

    companion object {
        private const val MAX_SUMMARY_PROPERTIES = 6
        private val PRIORITY_NAMES = listOf(
            "on", "switch", "temperature", "humidity", "target-temperature",
            "battery-level", "power", "electric-power", "brightness",
            "door-state", "occupancy", "illuminance", "mode",
            "fan-level", "wind-speed", "color-temperature", "voltage",
            "energy", "pm2.5-density", "filter-remaining", "current-position"
        )
    }
}

internal data class StatusLoadResult(
    val statuses: Map<String, DeviceStatusSnapshot>,
    val errors: List<String>
)

internal object DeviceStatusLoader {
    private const val MAX_DEVICES_PER_CALL = 5

    private val LABELS = mapOf(
        "on" to "开关", "switch" to "开关", "brightness" to "亮度",
        "color-temperature" to "色温", "target-temperature" to "目标温度",
        "mode" to "模式", "fan-level" to "风速", "wind-speed" to "风速",
        "temperature" to "温度", "humidity" to "湿度", "illuminance" to "光照",
        "battery-level" to "电量", "power" to "功率", "voltage" to "电压",
        "electric-power" to "功率", "energy" to "用电量",
        "pm2.5-density" to "PM2.5", "filter-remaining" to "滤芯余量",
        "door-state" to "门窗", "occupancy" to "有人", "current-position" to "位置",
        "co2-density" to "CO2", "tvoc" to "TVOC", "water-level" to "水位",
        "alarm" to "告警", "remaining-time" to "剩余时间"
    )

    fun labelOf(name: String): String = LABELS[name] ?: name

    fun loadWithDiagnostics(context: Context, devices: List<DeviceEntry>): StatusLoadResult {
        val candidates = devices.filter { it.did.isNotBlank() && it.homeId.isNotBlank() }
        if (candidates.isEmpty()) return StatusLoadResult(emptyMap(), emptyList())
        val client = McpClient(context)
        client.initialize()
        val result = HashMap<String, DeviceStatusSnapshot>()
        val errors = ArrayList<String>()
        for ((homeId, group) in candidates.groupBy { it.homeId }) {
            for (chunk in group.distinctBy { it.did }.chunked(MAX_DEVICES_PER_CALL)) {
                val loaded = try {
                    readChunk(client, homeId, chunk)
                } catch (e: Exception) {
                    if (chunk.size <= 1) {
                        val device = chunk.first()
                        errors += "${device.name}: ${describe(e)}"
                        mapOf(device.did to errorSnapshot(device.did, e.message))
                    } else {
                        // 单台设备的 scope / spec / 超时问题不应让同批其它设备全部失去状态。
                        val fallback = HashMap<String, DeviceStatusSnapshot>()
                        for (device in chunk) {
                            try {
                                fallback.putAll(readChunk(client, homeId, listOf(device)))
                            } catch (single: Exception) {
                                errors += "${device.name}: ${describe(single)}"
                                fallback[device.did] = errorSnapshot(device.did, single.message)
                            }
                        }
                        fallback
                    }
                }
                for (device in chunk) {
                    if (!loaded.containsKey(device.did)) {
                        errors += "${device.name}: 服务端未返回状态"
                        result[device.did] = errorSnapshot(device.did, "服务端未返回状态")
                    }
                }
                result.putAll(loaded)
            }
        }
        return StatusLoadResult(result, errors.distinct())
    }

    private fun readChunk(
        client: McpClient,
        homeId: String,
        chunk: List<DeviceEntry>
    ): Map<String, DeviceStatusSnapshot> {
        val args = JSONObject()
            .put("home_id", homeId)
            .put("dids", JSONArray(chunk.map { it.did }))
        val response = client.callTool("miot_read_properties", args)
        val structured = response.optJSONObject("structuredContent")
            ?: throw IOException("实时状态缺少结构化数据。")
        val items = structured.optJSONArray("devices") ?: JSONArray()
        val result = HashMap<String, DeviceStatusSnapshot>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val did = item.scalar("did") ?: continue
            result[did] = parseDeviceStatus(item, structured.optLong("readAtMs", 0L))
        }
        return result
    }

    internal fun errorSnapshot(did: String, reason: String?): DeviceStatusSnapshot = DeviceStatusSnapshot(
        did = did,
        readAtMs = System.currentTimeMillis(),
        status = "error",
        properties = emptyList(),
        error = reason?.takeIf { it.isNotBlank() } ?: "读取失败"
    )

    private fun describe(e: Exception): String =
        e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    fun parseDeviceStatus(item: JSONObject, fallbackMs: Long): DeviceStatusSnapshot {
        val props = ArrayList<PropertyValue>()
        val list = item.optJSONArray("properties") ?: JSONArray()
        for (i in 0 until list.length()) {
            val row = list.optJSONObject(i) ?: continue
            val name = row.scalar("name") ?: continue
            val state = when (row.scalar("status")) {
                "ok" -> PropertyState.Ok
                "unavailable" -> PropertyState.Unavailable
                "offline" -> PropertyState.Offline
                "error" -> PropertyState.Error
                else -> PropertyState.Unsupported
            }
            val unit = row.scalar("unit") ?: ""
            val text = if (state == PropertyState.Ok) {
                formatValue(row, name)
            } else {
                ""
            }
            props += PropertyValue(name, state, text, unit)
        }
        val readAt = item.optLong("readAtMs", fallbackMs)
        return DeviceStatusSnapshot(
            did = item.scalar("did") ?: "",
            readAtMs = readAt,
            status = item.scalar("status") ?: "unknown",
            properties = props,
            error = item.scalar("reason")
        )
    }

    private fun formatValue(row: JSONObject, name: String): String {
        if (!row.has("value") || row.isNull("value")) return ""
        val raw = row.opt("value") ?: return ""
        val list = row.optJSONArray("valueList")
        if (list != null) {
            for (i in 0 until list.length()) {
                val entry = list.optJSONObject(i) ?: continue
                if (entry.opt("value") == raw) {
                    return entry.scalar("description") ?: entry.scalar("label") ?: raw.toString()
                }
            }
        }
        if (raw is Boolean) {
            return if (name == "on" || name == "switch") {
                if (raw) "开" else "关"
            } else if (raw) "是" else "否"
        }
        return raw.toString()
    }

    internal fun mergeStale(
        previous: Map<String, DeviceStatusSnapshot>,
        fresh: Map<String, DeviceStatusSnapshot>
    ): Map<String, DeviceStatusSnapshot> {
        val merged = HashMap(previous)
        for ((did, snapshot) in fresh) merged[did] = snapshot
        for ((did, old) in previous) {
            if (merged.containsKey(did)) continue
            val staleProps = old.properties.filter { it.state == PropertyState.Ok || it.state == PropertyState.Stale }
                .map { it.copy(state = PropertyState.Stale, stale = true) }
            if (staleProps.isNotEmpty()) {
                merged[did] = old.copy(
                    status = "stale",
                    properties = staleProps,
                    error = old.error ?: "暂未读到最新状态"
                )
            }
        }
        return merged
    }

    private fun JSONObject.scalar(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        val text = value.toString().trim()
        return text.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
