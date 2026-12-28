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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LogScreen(
    state: LogUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (LogFilter) -> Unit,
    onAskClear: () -> Unit,
    onDismissClear: () -> Unit,
    onConfirmClear: () -> Unit
) {
    val summary = state.summary
    val subtitle = when {
        state.loading && summary.entries.isEmpty() -> "正在读取…"
        else -> "${summary.entries.size} 条记录 · ${summary.toolCalls} 次工具调用"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = "运行日志",
                largeTitle = "运行日志",
                subtitle = subtitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MiuixIcons.Basic.ArrowRight, "返回", Modifier.size(22.dp).rotate(180f))
                    }
                },
                actions = {
                    MiuixButton(
                        onClick = onRefresh,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        cornerRadius = 12.dp
                    ) { MiuixText("刷新", style = MiuixTheme.textStyles.footnote1) }
                }
            )
        },
        containerColor = MiuixTheme.colorScheme.background
    ) { insets ->
        val entries = remember(summary.entries, state.query, state.filter) {
            val needle = state.query.trim().lowercase()
            summary.entries.filter { entry ->
                val matchFilter = when (state.filter) {
                    LogFilter.All -> true
                    LogFilter.Tool -> entry.filter == LogFilter.Tool
                    LogFilter.Service -> entry.filter == LogFilter.Service
                    LogFilter.Error -> entry.filter == LogFilter.Error
                    LogFilter.Raw -> true
                }
                val matchQuery = needle.isEmpty() || listOf(entry.title, entry.detail, entry.raw)
                    .any { it.lowercase().contains(needle) }
                matchFilter && matchQuery
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") {
                LogSummaryCard(summary, state.loading, onAskClear)
            }
            item(key = "filter") {
                LogFilterCard(state.query, state.filter, onQueryChange, onFilterChange)
            }
            if (entries.isEmpty()) {
                item(key = "empty") { LogEmptyCard(state.loading, state.query, state.filter) }
            }
            items(count = entries.size, key = { it }) { index ->
                LogEntryCard(entries[index], state.filter == LogFilter.Raw)
            }
            item(key = "footer") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    MiuixText("共 ${summary.entries.size} 条记录，当前显示 ${entries.size} 条", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    MiuixText("日志自动轮转，最多保留近期 2 MB", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
        if (state.confirmClear) {
            OverlayDialog(
                show = true,
                title = "清空运行日志",
                summary = "将删除全部当前与历史日志记录，此操作不可撤销。服务会继续运行并写入新日志。",
                onDismissRequest = onDismissClear,
                content = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MiuixButton(onClick = onDismissClear, modifier = Modifier.weight(1f)) { MiuixText("取消") }
                        MiuixButton(onClick = onConfirmClear, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColorsPrimary()) { MiuixText("清空") }
                    }
                }
            )
        }
    }
}

@Composable
private fun LogStatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MiuixTheme.colorScheme.onSurface) {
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
private fun LogSummaryCard(summary: LogSummary, loading: Boolean, onAskClear: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            LogStatTile("工具调用", summary.toolCalls.toString(), Modifier.weight(1f))
            LogStatTile("服务事件", summary.serviceEvents.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            LogStatTile("异常提醒", summary.errors.toString(), Modifier.weight(1f),
                if (summary.errors > 0) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary)
            LogStatTile("记录总数", summary.entries.size.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        MiuixButton(
            onClick = onAskClear,
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            cornerRadius = 12.dp
        ) { MiuixText(if (loading) "读取中…" else "清空日志", style = MiuixTheme.textStyles.footnote1) }
    }
}

@Composable
private fun LogFilterCard(
    query: String,
    filter: LogFilter,
    onQueryChange: (String) -> Unit,
    onFilterChange: (LogFilter) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
        MiuixTextField(
            value = query,
            onValueChange = onQueryChange,
            label = "搜索工具、事件或原文",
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
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            LogFilter.values().forEach { item ->
                MiuixButton(
                    onClick = { onFilterChange(item) },
                    modifier = Modifier.weight(1f),
                    colors = if (item == filter) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                    insideMargin = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    cornerRadius = 12.dp
                ) {
                    MiuixText(item.label, style = MiuixTheme.textStyles.footnote2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun LogEmptyCard(loading: Boolean, query: String, filter: LogFilter) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(20.dp)) {
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(size = 20.dp, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                MiuixText("正在读取日志…", style = MiuixTheme.textStyles.body2)
            }
        } else {
            MiuixText("没有匹配的日志", style = MiuixTheme.textStyles.title3)
            Spacer(Modifier.height(6.dp))
            MiuixText(
                if (query.isNotBlank()) "试试更短的关键词，或清空搜索条件。"
                else if (filter != LogFilter.All) "当前筛选为「${filter.label}」，切换到「全部」查看其他记录。"
                else "暂无日志记录。启动 MCP 服务并调用工具后，这里会显示运行记录。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}

@Composable
private fun LogEntryCard(entry: LogEntry, rawOnly: Boolean) {
    val color = when {
        entry.success == false -> MiuixTheme.colorScheme.error
        entry.success == true -> Color(0xFF12B76A)
        entry.filter == LogFilter.Service -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp), cornerRadius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MiuixText(if (rawOnly) "原始日志" else entry.title, style = MiuixTheme.textStyles.body1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                MiuixText(
                    if (rawOnly) entry.raw else entry.detail,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            if (entry.time.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                MiuixText(entry.time, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        if (!rawOnly && entry.raw != entry.detail && entry.detail != entry.title) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                MiuixText(entry.raw, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}
