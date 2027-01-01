package com.mijia.mcp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DeviceSummaryCard(
    snapshot: DeviceListSnapshot,
    loading: Boolean,
    progress: String,
    error: String?,
    statusError: String? = null
) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DeviceStatTile("设备总数", snapshot.devices.size.toString(), Modifier.weight(1f))
            DeviceStatTile("在线", snapshot.online.toString(), Modifier.weight(1f), Color(0xFF12B76A))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DeviceStatTile("离线", snapshot.offline.toString(), Modifier.weight(1f), MiuixTheme.colorScheme.onSurfaceVariantSummary)
            DeviceStatTile("家庭 / 房间", "${snapshot.homes} / ${snapshot.rooms}", Modifier.weight(1f))
        }
        if (loading) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                MiuixText(progress, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.errorContainer).padding(10.dp)
            ) {
                MiuixText("刷新失败：$error", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onErrorContainer)
            }
        }
        if (!statusError.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.tertiaryContainer).padding(10.dp)
            ) {
                MiuixText(
                    "实时状态读取异常：$statusError",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        if (snapshot.partial) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.tertiaryContainer).padding(10.dp)
            ) {
                MiuixText(
                    if (snapshot.warningCount > 0) "部分家庭目录读取失败（${snapshot.warningCount} 条警告），设备清单可能不完整。"
                    else "设备清单可能未完全返回，请刷新重试。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
internal fun DeviceSearchCard(
    query: String,
    filter: DeviceFilter,
    snapshot: DeviceListSnapshot,
    onQueryChange: (String) -> Unit,
    onFilterChange: (DeviceFilter) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
        MiuixTextField(
            value = query,
            onValueChange = onQueryChange,
            label = "搜索设备、房间或型号",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = {
                Box(Modifier.padding(start = 14.dp, end = 8.dp)) {
                    Icon(MiuixIcons.Basic.Search, null, Modifier.size(20.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(MiuixIcons.Basic.Close, "清除搜索", Modifier.size(18.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            } else null
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DeviceFilter.values().forEach { item ->
                val count = when (item) {
                    DeviceFilter.All -> snapshot.devices.size
                    DeviceFilter.Online -> snapshot.online
                    DeviceFilter.Offline -> snapshot.offline
                }
                MiuixButton(
                    onClick = { onFilterChange(item) },
                    modifier = Modifier.weight(1f),
                    colors = if (item == filter) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                    insideMargin = PaddingValues(horizontal = 4.dp, vertical = 9.dp),
                    cornerRadius = 12.dp
                ) {
                    MiuixText("${item.label} $count", style = MiuixTheme.textStyles.footnote1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun DeviceListFooter(snapshot: DeviceListSnapshot, visibleCount: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        MiuixText(
            "已加载 ${snapshot.devices.size} 台设备" + if (snapshot.total > snapshot.devices.size) " / 共 ${snapshot.total} 台" else "",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        if (visibleCount != snapshot.devices.size) {
            MiuixText("当前筛选显示 $visibleCount 台", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        MiuixText("数据来自米家设备目录 · 共 ${snapshot.pages} 页", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}
