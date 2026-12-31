package com.mijia.mcp

internal sealed class DeviceListRow {
    abstract val key: String

    data class HomeHeader(
        val homeKey: String,
        val homeName: String,
        val count: Int
    ) : DeviceListRow() {
        override val key: String = "home:$homeKey"
    }

    data class RoomHeader(
        val homeKey: String,
        val roomKey: String,
        val roomName: String,
        val count: Int
    ) : DeviceListRow() {
        override val key: String = "room:$homeKey|$roomKey"
    }

    data class Device(val device: DeviceEntry) : DeviceListRow() {
        override val key: String = "device:${device.key}"
    }
}

internal fun buildDeviceRows(
    devices: List<DeviceEntry>,
    query: String,
    filter: DeviceFilter
): List<DeviceListRow> {
    val needle = query.trim().lowercase()
    val filtered = devices.filter { device ->
        val matchesFilter = when (filter) {
            DeviceFilter.All -> true
            DeviceFilter.Online -> device.online
            DeviceFilter.Offline -> !device.online
        }
        val matchesQuery = needle.isEmpty() || listOf(
            device.name,
            device.model,
            device.homeName,
            device.roomName,
            device.ownerName
        ).any { it.lowercase().contains(needle) }
        matchesFilter && matchesQuery
    }
    val rows = ArrayList<DeviceListRow>()
    filtered.groupBy { it.homeId.ifBlank { it.homeName } }.forEach { (homeKey, homeDevices) ->
        rows += DeviceListRow.HomeHeader(homeKey, homeDevices.first().homeName, homeDevices.size)
        homeDevices.groupBy { it.roomId.ifBlank { it.roomName } }.forEach { (roomKey, roomDevices) ->
            rows += DeviceListRow.RoomHeader(
                homeKey,
                roomKey,
                roomDevices.first().roomName,
                roomDevices.size
            )
            roomDevices.forEach { rows += DeviceListRow.Device(it) }
        }
    }
    return rows
}
