package com.mijia.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceListRowsTest {
    @Test
    fun keepsIdenticalDevicesWithDistinctListKeys() {
        val first = device("0", "home-1", "room-1", "我的家", "客厅", "筒灯")
        val second = device("1", "home-1", "room-1", "我的家", "客厅", "筒灯")

        val rows = buildDeviceRows(listOf(first, second), "", DeviceFilter.All)

        val devices = rows.filterIsInstance<DeviceListRow.Device>()
        assertEquals(2, devices.size)
        assertEquals(2, devices.map { it.key }.distinct().size)
        val room = rows.filterIsInstance<DeviceListRow.RoomHeader>().single()
        assertEquals(2, room.count)
    }

    @Test
    fun separatesHomesThatShareDisplayName() {
        val first = device("0", "home-1", "room-1", "我的家", "客厅", "灯 A")
        val second = device("1", "home-2", "room-1", "我的家", "客厅", "灯 B")

        val rows = buildDeviceRows(listOf(first, second), "", DeviceFilter.All)

        val homes = rows.filterIsInstance<DeviceListRow.HomeHeader>()
        assertEquals(2, homes.size)
        assertTrue(homes.all { it.count == 1 })
    }

    private fun device(
        key: String,
        homeId: String,
        roomId: String,
        homeName: String,
        roomName: String,
        name: String
    ) = DeviceEntry(
        key = key,
        did = key,
        homeId = homeId,
        roomId = roomId,
        homeName = homeName,
        roomName = roomName,
        name = name,
        model = "mock.light",
        online = true,
        shared = false,
        ownerName = ""
    )
}
