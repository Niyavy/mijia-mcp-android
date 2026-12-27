package com.mijia.mcp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal sealed class DeviceListRow {
    abstract val key: String

    data class HomeHeader(val homeName: String, val count: Int) : DeviceListRow() {
        override val key: String = "home:$homeName"
    }

    data class RoomHeader(val homeName: String, val roomName: String, val count: Int) : DeviceListRow() {
        override val key: String = "room:$homeName|$roomName"
    }

    data class Device(val device: DeviceEntry) : DeviceListRow() {
        override val key: String = "device:${device.key}"
    }
}

@Composable
internal fun DeviceListScreen(
    state: DeviceListUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (DeviceFilter) -> Unit
) {
    val snapshot = state.snapshot
    val subtitle = when {
        state.loading && snapshot == null -> "正在加载…"
        snapshot == null -> "暂无数据"
        else -> "${snapshot.devices.size} 台设备 · ${snapshot.online} 台在线"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = "设备清单",
                largeTitle = "设备清单",
                subtitle = subtitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MiuixIcons.Basic.ArrowRight, "返回", Modifier.size(22.dp).rotate(180f))
                    }
                },
                actions = {
                    MiuixButton(
                        onClick = onRefresh,
                        enabled = !state.loading,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        cornerRadius = 12.dp
                    ) {
                        MiuixText(if (state.loading) "加载中" else "刷新", style = MiuixTheme.textStyles.footnote1)
                    }
                }
            )
        },
        containerColor = MiuixTheme.colorScheme.background
    ) { insets ->
        when {
            snapshot == null && state.loading -> DeviceListLoading(state.progress, Modifier.fillMaxSize().padding(insets))
            snapshot == null -> DeviceListError(state.error ?: "设备清单加载失败", onRefresh, Modifier.fillMaxSize().padding(insets))
            else -> {
                val rows = remember(snapshot, state.query, state.filter) {
                    buildDeviceRows(snapshot.devices, state.query, state.filter)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(insets),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "summary") {
                        DeviceSummaryCard(snapshot, state.loading, state.progress, state.error)
                    }
                    item(key = "search") {
                        DeviceSearchCard(state.query, state.filter, snapshot, onQueryChange, onFilterChange)
                    }
                    if (rows.isEmpty()) {
                        item(key = "empty") { DeviceEmptyState(state.query, state.filter) }
                    }
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is DeviceListRow.HomeHeader -> DeviceHomeHeader(row.homeName, row.count)
                            is DeviceListRow.RoomHeader -> DeviceRoomHeader(row.roomName, row.count)
                            is DeviceListRow.Device -> DeviceItemCard(row.device)
                        }
                    }
                    if (snapshot.devices.isNotEmpty()) {
                        item(key = "footer") {
                            DeviceListFooter(snapshot, rows.count { it is DeviceListRow.Device })
                        }
                    }
                }
            }
        }
    }
}

private fun buildDeviceRows(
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
            device.name, device.model, device.homeName, device.roomName, device.ownerName
        ).any { it.lowercase().contains(needle) }
        matchesFilter && matchesQuery
    }
    val rows = ArrayList<DeviceListRow>()
    filtered.groupBy { it.homeName }.forEach { (home, homeDevices) ->
        rows += DeviceListRow.HomeHeader(home, homeDevices.size)
        homeDevices.groupBy { it.roomName }.forEach { (room, roomDevices) ->
            rows += DeviceListRow.RoomHeader(home, room, roomDevices.size)
            roomDevices.forEach { rows += DeviceListRow.Device(it) }
        }
    }
    return rows
}
