package com.mijia.mcp

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.state.ToggleableState

@Composable
internal fun MiuixMainScreen(
    state: MiuixUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRequestQr: () -> Unit,
    onSaveQr: () -> Unit,
    onPollLogin: () -> Unit,
    onLogout: () -> Unit,
    onSwitchAccount: () -> Unit,
    onCopyUrl: () -> Unit,
    onCopyBearer: () -> Unit,
    onCopyConfig: () -> Unit,
    onSelfTest: () -> Unit,
    onListDevices: () -> Unit,
    onAdvancedToggle: () -> Unit,
    onPortChange: (String) -> Unit,
    onBindChange: (String) -> Unit,
    onBearerChange: (String) -> Unit,
    onNoAuthChange: (Boolean) -> Unit,
    onAllowLanChange: (Boolean) -> Unit,
    onAutoStartChange: (Boolean) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onSaveSettings: () -> Unit,
    onRandomBearer: () -> Unit,
    onToolChange: (String, Boolean) -> Unit,
    onEnableAllTools: () -> Unit,
    onReadOnlyTools: () -> Unit,
    onApplyTools: () -> Unit,
    onAskBattery: () -> Unit,
    onAutostart: () -> Unit,
    onRootKeepAlive: () -> Unit,
    onAccessibility: () -> Unit,
    onToggleHideRecents: () -> Unit,
    onShowLog: () -> Unit,
    onDismissDialog: () -> Unit,
    onConfirmDialog: () -> Unit,
    onOpenRepo: () -> Unit,
    onCopyRepo: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onOpenRelease: () -> Unit
) {
    Scaffold(
        topBar = { TopAppBar(title = "米家 MCP", largeTitle = "米家 MCP", subtitle = "扫码登录 · 云端设备控制 · MCP 服务") },
        containerColor = MiuixTheme.colorScheme.background
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiuixCard("服务状态") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        MiuixText(if (state.serviceRunning) "● 运行中" else "○ 未运行", style = MiuixTheme.textStyles.headline1, color = if (state.serviceRunning) Color(0xFF12B76A) else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Spacer(Modifier.height(4.dp))
                        MiuixText(state.serviceDetail, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                    MiuixButton(onClick = onStart, modifier = Modifier.padding(start = 8.dp)) { MiuixText("启动") }
                    MiuixButton(onClick = onStop, modifier = Modifier.padding(start = 6.dp)) { MiuixText("停止") }
                }
                Spacer(Modifier.height(10.dp))
                MiuixText(state.accountSummary, style = MiuixTheme.textStyles.body1)
                MiuixText(state.assistantSummary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }

            if (!state.loggedIn) {
                MiuixCard("扫码登录") {
                    MiuixText("用米家扫一扫识别本机二维码，或在另一台设备上扫描。", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(10.dp))
                    MiuixButton(onClick = onRequestQr, modifier = Modifier.fillMaxWidth(), enabled = !state.qrLoading) { MiuixText(if (state.qrLoading) "正在获取…" else "获取二维码") }
                    state.qr?.let { bitmap ->
                        Spacer(Modifier.height(12.dp))
                        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "米家登录二维码", modifier = Modifier.fillMaxWidth().height(240.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            MiuixButton(onClick = onSaveQr, modifier = Modifier.weight(1f)) { MiuixText("保存到相册") }
                            MiuixButton(onClick = onPollLogin, modifier = Modifier.weight(1f)) { MiuixText("我已扫码") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    MiuixText(state.qrInfo, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            } else {
                MiuixCard("账号") {
                    MiuixText("已登录 · 小米账号 ${state.userId.ifBlank { "—" }} · ${state.region}", style = MiuixTheme.textStyles.body1)
                    Spacer(Modifier.height(3.dp))
                    MiuixText(state.assistantDetail, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MiuixButton(onClick = onLogout, modifier = Modifier.weight(1f)) { MiuixText("退出登录") }
                        MiuixButton(onClick = onSwitchAccount, modifier = Modifier.weight(1f)) { MiuixText("切换账号") }
                    }
                }
            }

            MiuixCard("MCP 接入") {
                InfoValue("地址", state.mcpUrl)
                Spacer(Modifier.height(8.dp))
                InfoValue("Bearer", state.bearer)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MiuixButton(onClick = onCopyUrl, modifier = Modifier.weight(1f)) { MiuixText("复制地址") }
                    MiuixButton(onClick = onCopyBearer, modifier = Modifier.weight(1f)) { MiuixText("复制 Bearer") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MiuixButton(onClick = onCopyConfig, modifier = Modifier.weight(1f)) { MiuixText("复制配置") }
                    MiuixButton(onClick = onSelfTest, modifier = Modifier.weight(1f)) { MiuixText("自检") }
                    MiuixButton(onClick = onListDevices, modifier = Modifier.weight(1f)) { MiuixText("设备清单") }
                }
                if (state.busy.isNotBlank()) { Spacer(Modifier.height(8.dp)); MiuixText(state.busy, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
            }

            MiuixCard("高级设置") {
                MiuixButton(onClick = onAdvancedToggle, modifier = Modifier.fillMaxWidth()) { MiuixText(if (state.advancedExpanded) "收起设置" else "展开设置") }
                if (state.advancedExpanded) {
                    Spacer(Modifier.height(12.dp))
                    SettingSection("连接与自启")
                    MiuixTextField(value = state.port, onValueChange = onPortChange, label = "MCP 端口", singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    MiuixTextField(value = state.bindHost, onValueChange = onBindChange, label = "监听地址（关闭局域网时固定为 127.0.0.1）", singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    MiuixTextField(value = state.bearerInput, onValueChange = onBearerChange, label = "Bearer 密钥", singleLine = true, enabled = !state.noAuth, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    SettingToggle("免鉴权模式（仅本机，开启后关闭局域网）", state.noAuth, onNoAuthChange)
                    SettingToggle("允许局域网访问（必须使用 Bearer）", state.allowLan, onAllowLanChange)
                    SettingToggle("开机自动启动服务", state.autoStart, onAutoStartChange)
                    SettingToggle("启动时自动检查更新", state.autoCheckUpdates, onAutoCheckUpdatesChange)
                    Spacer(Modifier.height(10.dp))
                    ButtonPair("保存并重启", onSaveSettings, "随机密钥", onRandomBearer)

                    Spacer(Modifier.height(16.dp))
                    SettingSection("MCP 工具服务")
                    MiuixText("关闭工具后，它不再出现在 tools/list 和 tools_search 结果中。改动重启服务后生效。", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(8.dp))
                    MiuixText("已启用 ${state.tools.values.count { it }} / ${MIJIA_TOOLS.size} 个工具", style = MiuixTheme.textStyles.body2)
                    MIJIA_TOOLS.forEach { tool ->
                        val enabled = state.tools[tool.id] ?: true
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            MiuixCheckbox(state = if (enabled) ToggleableState.On else ToggleableState.Off, onClick = { onToolChange(tool.id, !enabled) })
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                MiuixText(tool.title, style = MiuixTheme.textStyles.body2)
                                MiuixText(tool.description, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ButtonPair("全部启用", onEnableAllTools, "仅只读", onReadOnlyTools)
                    Spacer(Modifier.height(8.dp))
                    MiuixButton(onClick = onApplyTools, modifier = Modifier.fillMaxWidth()) { MiuixText("应用并重启服务") }

                    Spacer(Modifier.height(16.dp))
                    SettingSection("保活与诊断")
                    MiuixText(
                        if (state.accessibilityEnabled) "● 无障碍保活已开启" else "○ 无障碍保活未开启",
                        style = MiuixTheme.textStyles.body2,
                        color = if (state.accessibilityEnabled) Color(0xFF12B76A) else MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(Modifier.height(10.dp))
                    MiuixText("保活设置", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(6.dp))
                    ButtonPair("忽略电池优化", onAskBattery, "自启动设置", onAutostart)
                    Spacer(Modifier.height(8.dp))
                    ButtonPair("root 免冻结", onRootKeepAlive, "无障碍保活", onAccessibility)
                    Spacer(Modifier.height(8.dp))
                    MiuixButton(
                        onClick = onToggleHideRecents,
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        cornerRadius = 12.dp
                    ) { MiuixText(if (state.hideRecents) "显示后台卡片" else "隐藏后台卡片") }
                    Spacer(Modifier.height(4.dp))
                    MiuixText(
                        if (state.hideRecents) "● 后台卡片已隐藏 · 从桌面图标打开本应用可恢复显示"
                        else "○ 后台卡片显示中 · 隐藏后可避免误划掉后台中断服务",
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (state.hideRecents) Color(0xFF12B76A) else MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(Modifier.height(12.dp))
                    MiuixText("诊断", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(6.dp))
                    MiuixButton(
                        onClick = onShowLog,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        cornerRadius = 12.dp
                    ) { MiuixText("查看运行日志") }
                }
            }
            MiuixCard("关于与更新") {
                InfoValue("当前版本", state.appVersion)
                Spacer(Modifier.height(6.dp))
                InfoValue("仓库地址", UpdateChecker.REPO_URL)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MiuixButton(onClick = onOpenRepo, modifier = Modifier.weight(1f)) { MiuixText("打开仓库") }
                    MiuixButton(onClick = onCopyRepo, modifier = Modifier.weight(1f)) { MiuixText("复制地址") }
                }
                Spacer(Modifier.height(8.dp))
                MiuixButton(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                    MiuixText(if (state.checkingUpdate) "正在检查 GitHub 最新 release…" else "检查更新")
                }
                if (state.updateInfo.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    MiuixText(state.updateInfo, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (state.updateAvailable) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (state.updateApkUrl.isNotBlank()) {
                            MiuixButton(onClick = onDownloadUpdate, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColorsPrimary()) {
                                MiuixText("下载更新 ${state.latestVersion}")
                            }
                        }
                        MiuixButton(onClick = onOpenRelease, modifier = Modifier.weight(1f)) { MiuixText("查看 release") }
                    }
                }
            }
            MiuixText("米家 MCP · Android 客户端", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp, bottom = 8.dp))
        }
        if (state.dialogTitle.isNotEmpty()) {
            OverlayDialog(
                show = true,
                title = state.dialogTitle,
                summary = state.dialogMessage,
                onDismissRequest = onDismissDialog,
                content = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (state.dialogAction != null) MiuixButton(onClick = onDismissDialog) { MiuixText("取消") }
                        MiuixButton(onClick = onConfirmDialog, modifier = Modifier.weight(1f)) { MiuixText(state.dialogPositive.ifBlank { "关闭" }) }
                    }
                }
            )
        }
    }
}

@Composable
private fun MiuixCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        MiuixText(title, style = MiuixTheme.textStyles.subtitle, color = MiuixTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun InfoValue(label: String, value: String) {
    Column {
        MiuixText(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Spacer(Modifier.height(2.dp))
        MiuixText(value, style = MiuixTheme.textStyles.body2)
    }
}

@Composable
private fun SettingSection(title: String) {
    MiuixText(title, style = MiuixTheme.textStyles.subtitle)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ButtonPair(
    left: String,
    onLeft: () -> Unit,
    right: String,
    onRight: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MiuixButton(onClick = onLeft, modifier = Modifier.weight(1f)) { MiuixText(left) }
        MiuixButton(onClick = onRight, modifier = Modifier.weight(1f)) { MiuixText(right) }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        MiuixText(label, style = MiuixTheme.textStyles.body2, modifier = Modifier.weight(1f))
        MiuixSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
