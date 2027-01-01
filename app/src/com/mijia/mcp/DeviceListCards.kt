package com.mijia.mcp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DeviceListLoading(progress: String, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(size = 34.dp, strokeWidth = 3.dp)
            Spacer(Modifier.height(16.dp))
            MiuixText("正在加载设备清单", style = MiuixTheme.textStyles.title3)
            Spacer(Modifier.height(6.dp))
            MiuixText(progress, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
internal fun DeviceListError(message: String, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(20.dp)) {
            MiuixText("加载失败", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            MiuixText(message, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.height(16.dp))
            MiuixButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary()) {
                MiuixText("重新加载")
            }
        }
    }
}

@Composable
internal fun DeviceEmptyState(query: String, filter: DeviceFilter) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(20.dp)) {
        MiuixText("没有找到匹配的设备", style = MiuixTheme.textStyles.title3)
        Spacer(Modifier.height(6.dp))
        MiuixText(
            when {
                query.isNotBlank() -> "试试更短的关键词，或清空搜索条件。"
                filter != DeviceFilter.All -> "当前筛选为「${filter.label}」，切换筛选查看其他设备。"
                else -> "当前账号下没有可显示的设备。"
            },
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
internal fun DeviceStatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MiuixTheme.colorScheme.onSurface) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer).padding(14.dp)
    ) {
        MiuixText(value, style = MiuixTheme.textStyles.headline1, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        MiuixText(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
internal fun DeviceHomeHeader(homeName: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp)
    ) {
        Box(Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(MiuixTheme.colorScheme.primary))
        Spacer(Modifier.width(8.dp))
        MiuixText(homeName, style = MiuixTheme.textStyles.subtitle, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        MiuixText("$count 台", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
internal fun DeviceRoomHeader(roomName: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 2.dp, end = 2.dp)
    ) {
        MiuixText(roomName, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.clip(RoundedCornerShape(50)).background(MiuixTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 8.dp, vertical = 2.dp)) {
            MiuixText("$count", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
internal fun DeviceItemCard(device: DeviceEntry, status: DeviceStatusSnapshot? = null) {
    val statusColor = if (device.online) Color(0xFF12B76A) else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(14.dp),
        cornerRadius = 16.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(statusColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(statusColor))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MiuixText(device.name, style = MiuixTheme.textStyles.body1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                val meta = buildList {
                    add(device.model.ifBlank { "未提供型号" })
                    if (device.shared && device.ownerName.isNotBlank()) add("共享自 ${device.ownerName}")
                }.joinToString(" · ")
                MiuixText(meta, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (status != null) {
                    val summary = status.summary
                    if (summary.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        MiuixText(summary, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val readAt = status.readAtMs
                    if (readAt > 0L) {
                        val note = buildList {
                            add("更新于 ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date(readAt))}")
                            if (!status.error.isNullOrBlank()) add(status.error)
                        }.joinToString(" · ")
                        MiuixText(note, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(statusColor.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                MiuixText(if (device.online) "在线" else "离线", style = MiuixTheme.textStyles.footnote2, color = statusColor)
            }
        }
    }
}
