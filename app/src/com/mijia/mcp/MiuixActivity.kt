package com.mijia.mcp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import java.util.HashMap

internal data class ToolInfo(val id: String, val title: String, val description: String)

internal val MIJIA_TOOLS = listOf(
    ToolInfo("miot_ask_assistant", "miot_ask_assistant · 云端助手", "普通控制、读数、场景与自动化的主入口，设备匹配与执行交给米家云端。"),
    ToolInfo("get_assistant_task", "get_assistant_task · 任务查询", "按 requestId 轮询未完成任务，或读取被截断的原任务分页。"),
    ToolInfo("cancel_assistant_task", "cancel_assistant_task · 取消任务", "停止本地等待并尽力取消复杂会话，不回滚已下发的设备动作。"),
    ToolInfo("miot_list_devices", "miot_list_devices · 设备清单", "只读：家庭与设备名称、型号、房间、在线概览，可翻页。"),
    ToolInfo("list_rooms", "list_rooms · 房间目录", "只读：已选家庭的房间清单，可用 home_id 限定。"),
    ToolInfo("get_room_devices", "get_room_devices · 房间设备", "只读：指定房间内的设备目录字段，id 取自房间目录。"),
    ToolInfo("get_status", "get_status · 连接状态", "登录、助手授权、家庭选择与路由状态。"),
    ToolInfo("tools_search", "tools_search · 工具检索", "按关键词返回本机工具的真实参数 Schema。"),
    ToolInfo("skills_manage", "skills_manage · 技能说明", "只读设备协作技能与已选家庭上下文。")
)

internal data class MiuixUiState(
    val serviceRunning: Boolean = false,
    val serviceDetail: String = "正在检查服务…",
    val accountSummary: String = "账号 · 未登录",
    val assistantSummary: String = "助手 · —",
    val loggedIn: Boolean = false,
    val userId: String = "",
    val region: String = "cn",
    val assistantDetail: String = "助手 · —",
    val qr: Bitmap? = null,
    val qrInfo: String = "尚未获取二维码",
    val qrLoading: Boolean = false,
    val loginAttempt: String = "",
    val expiresAt: Long = 0,
    val mcpUrl: String = "",
    val bearer: String = "",
    val port: String = "8765",
    val bindHost: String = "0.0.0.0",
    val bearerInput: String = "",
    val noAuth: Boolean = false,
    val allowLan: Boolean = true,
    val autoStart: Boolean = true,
    val tools: Map<String, Boolean> = emptyMap(),
    val advancedExpanded: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val dialogTitle: String = "",
    val dialogMessage: String = "",
    val dialogPositive: String = "",
    val dialogAction: (() -> Unit)? = null,
    val busy: String = ""
)

/** Miuix/Compose launcher. Existing Java services, deployment and preference storage stay intact. */
class MiuixActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val screen = mutableStateOf(MiuixUiState())
    private var resumed = false
    private var pollInFlight = false

    private fun configureSystemBars() {
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        if (Build.VERSION.SDK_INT >= 30) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.insetsController?.setSystemBarsAppearance(
                if (dark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (dark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureSystemBars()
        loadPreferences()
        if (savedInstanceState != null) {
            val attempt = savedInstanceState.getString("attempt", "")
            if (attempt.isNotEmpty()) patch { copy(loginAttempt = attempt, expiresAt = savedInstanceState.getLong("expires", 0L), qrInfo = "继续等待登录确认…") }
        }
        val host = this@MiuixActivity
        setContentView(ComposeView(host).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val themeController = remember { ThemeController(ColorSchemeMode.System) }
                MiuixTheme(controller = themeController) {
                    MiuixMainScreen(
                        state = screen.value,
                        onStart = { MijiaService.start(host); toast("正在启动服务"); scheduleRefresh(900) },
                        onStop = { MijiaService.stop(host); toast("正在停止服务"); scheduleRefresh(900) },
                        onRequestQr = { requestQr() },
                        onSaveQr = { saveQrToGallery() },
                        onPollLogin = { pollLogin() },
                        onLogout = { confirmLogout(false) },
                        onSwitchAccount = { confirmLogout(true) },
                        onCopyUrl = { copy("MCP 地址", mcpUrl()) },
                        onCopyBearer = { if (Prefs.noAuth(host)) toast("当前为免鉴权模式，客户端无需 Bearer") else copy("Bearer", Prefs.bearer(host)) },
                        onCopyConfig = { copy("mcpServers 配置", clientConfigJson()) },
                        onSelfTest = { selfTest() },
                        onListDevices = { listDevices() },
                        onAdvancedToggle = { patch { copy(advancedExpanded = !advancedExpanded) } },
                        onPortChange = { value -> patch { copy(port = value) } },
                        onBindChange = { value -> patch { copy(bindHost = value) } },
                        onBearerChange = { value -> patch { copy(bearerInput = value) } },
                        onNoAuthChange = { value -> patch { copy(noAuth = value) } },
                        onAllowLanChange = { value -> patch { copy(allowLan = value) } },
                        onAutoStartChange = { value -> patch { copy(autoStart = value) } },
                        onSaveSettings = { saveSettings() },
                        onRandomBearer = { patch { copy(bearerInput = java.util.UUID.randomUUID().toString().replace("-", "").take(24)) } },
                        onToolChange = { id, enabled -> Prefs.setToolEnabled(host, id, enabled); updateToolStates(); toast("已${if (enabled) "启用" else "停用"} $id，重启服务后生效") },
                        onEnableAllTools = { applyToolPreset(true) },
                        onReadOnlyTools = { applyToolPreset(false) },
                        onApplyTools = { MijiaService.start(host); toast("正在按新工具开关重启服务"); scheduleRefresh(1500) },
                        onAskBattery = { askBattery() },
                        onAutostart = { openAutostart() },
                        onRootKeepAlive = { applyRootKeepAlive() },
                        onAccessibility = { openAccessibility() },
                        onShowLog = { showLog() },
                        onShowDataDir = { toast(Deployer.dataDir(host).absolutePath) },
                        onDismissDialog = { dismissDialog() },
                        onConfirmDialog = { screen.value.dialogAction?.invoke(); dismissDialog() }
                    )
                }
            }
        })
        MijiaService.start(this)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        refreshStatus()
        main.removeCallbacks(refreshLoop)
        main.postDelayed(refreshLoop, 3000)
        if (screen.value.loginAttempt.isNotEmpty()) main.postDelayed(pollLoop, 1000)
    }

    override fun onPause() {
        resumed = false
        main.removeCallbacks(refreshLoop)
        main.removeCallbacks(pollLoop)
        main.removeCallbacks(qrTick)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("attempt", screen.value.loginAttempt)
        outState.putLong("expires", screen.value.expiresAt)
        super.onSaveInstanceState(outState)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        configureSystemBars()
    }

    private val refreshLoop = object : Runnable {
        override fun run() { if (resumed) { refreshStatus(); main.postDelayed(this, 3000) } }
    }
    private val pollLoop = object : Runnable { override fun run() { pollLogin() } }
    private val qrTick = object : Runnable {
        override fun run() {
            val s = screen.value
            if (!resumed || s.loginAttempt.isEmpty() || s.expiresAt <= 0) return
            val left = s.expiresAt - System.currentTimeMillis() / 1000L
            if (left <= 0) patch { copy(qrInfo = "二维码已过期，请重新获取") }
            else { patch { copy(qrInfo = "等待扫码…剩余 $left 秒") }; main.postDelayed(this, 1000) }
        }
    }

    private fun patch(transform: MiuixUiState.() -> MiuixUiState) { screen.value = screen.value.transform() }

    private fun loadPreferences() {
        screen.value = screen.value.copy(
            port = Prefs.port(this).toString(), bindHost = Prefs.bindHost(this), bearerInput = Prefs.bearer(this),
            noAuth = Prefs.noAuth(this), allowLan = Prefs.allowLan(this), autoStart = Prefs.autoStart(this),
            mcpUrl = mcpUrl(), bearer = if (Prefs.noAuth(this)) "免鉴权（无需 Bearer）" else Prefs.bearer(this),
            tools = MIJIA_TOOLS.associate { it.id to Prefs.toolEnabled(this, it.id) },
            accessibilityEnabled = MijiaKeepAliveService.isEnabled(this)
        )
    }

    private fun controlUrl(path: String) = "http://127.0.0.1:${Prefs.controlPort(this)}$path"

    private fun refreshStatus() {
        Thread {
            val body = try { Net.request("GET", controlUrl("/status"), null, null, 6000, null) } catch (_: Exception) { null }
            main.post {
                val old = screen.value
                val accessibility = MijiaKeepAliveService.isEnabled(this)
                if (body == null) {
                    patch { copy(serviceRunning = false, serviceDetail = "点「启动」拉起服务", accountSummary = "账号 · —", assistantSummary = "助手 · —", mcpUrl = mcpUrl(), bearer = if (Prefs.noAuth(this@MiuixActivity)) "免鉴权（无需 Bearer）" else Prefs.bearer(this@MiuixActivity), accessibilityEnabled = accessibility) }
                } else {
                    try {
                        val root = JSONObject(body)
                        val manager = root.optJSONObject("manager")
                        val session = root.optJSONObject("session")
                        val assistant = root.optJSONObject("assistant")
                        val loggedIn = session?.optBoolean("loggedIn", false) == true
                        val userId = session?.optString("userId", "") ?: ""
                        val region = session?.optString("region", "cn") ?: "cn"
                        val assistantState = assistantLabel(assistant?.optString("state", "?") ?: "—")
                        val mode = Deployer.mode()
                        val bind = manager?.optString("bind", "?") ?: "?"
                        patch {
                            copy(
                                serviceRunning = true,
                                serviceDetail = bind + if (mode.isEmpty()) "" else " · ${if (mode == "root") "root" else "App"} 身份",
                                loggedIn = loggedIn,
                                userId = userId,
                                region = region,
                                accountSummary = if (loggedIn) "账号 · 已登录${if (userId.isBlank()) "" else " · $userId"}" else "账号 · 未登录",
                                assistantSummary = "助手 · $assistantState",
                                assistantDetail = "助手 · $assistantState" + if (assistant?.optBoolean("simpleAvailable", false) == true) " · 可控制" else "",
                                mcpUrl = mcpUrl(),
                                bearer = if (Prefs.noAuth(this@MiuixActivity)) "免鉴权（无需 Bearer）" else Prefs.bearer(this@MiuixActivity),
                                accessibilityEnabled = accessibility,
                                qr = if (loggedIn) null else qr,
                                qrInfo = if (loggedIn) "尚未获取二维码" else qrInfo,
                                loginAttempt = if (loggedIn) "" else loginAttempt
                            )
                        }
                        if (loggedIn && old.loginAttempt.isNotEmpty()) { main.removeCallbacks(qrTick); main.removeCallbacks(pollLoop); toast("登录成功") }
                    } catch (_: Exception) { patch { copy(serviceRunning = true) } }
                }
            }
        }.start()
    }

    private fun assistantLabel(value: String): String = when (value) {
        "authorized" -> "已授权"
        "loginRequired" -> "未登录"
        "connecting", "authorizing" -> "连接中"
        "reverifyRequired" -> "需重新授权"
        "unavailable" -> "不可用"
        else -> value
    }

    private fun requestQr() {
        patch { copy(qrLoading = true, qrInfo = "正在获取二维码…") }
        Thread {
            try {
                val obj = JSONObject(Net.payload(Net.request("POST", controlUrl("/login"), "{}", null, 25000, null)))
                val err = obj.optString("error", "")
                if (err.isNotEmpty()) throw IOException("$err ${obj.optString("message")}")
                val attempt = obj.optString("attemptId")
                val expires = obj.optLong("expiresAt", 0)
                val rawData = obj.optString("qrDataUrl")
                val bytes = Base64.decode(rawData.substringAfter(',', rawData), Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                main.post {
                    patch { copy(qr = bitmap, loginAttempt = attempt, expiresAt = expires, qrInfo = "等待扫码…", qrLoading = false) }
                    main.removeCallbacks(qrTick); main.post(qrTick)
                    main.removeCallbacks(pollLoop); main.postDelayed(pollLoop, 1200)
                }
            } catch (e: Exception) { main.post { patch { copy(qrLoading = false, qrInfo = "获取失败：${e.message}") } } }
        }.start()
    }

    private fun pollLogin() {
        val attempt = screen.value.loginAttempt
        if (attempt.isEmpty() || pollInFlight) return
        pollInFlight = true
        Thread {
            val body = try { Net.request("POST", controlUrl("/login/poll"), JSONObject().put("attemptId", attempt).toString(), null, 25000, null) } catch (_: Exception) { null }
            main.post {
                pollInFlight = false
                if (body == null) { if (resumed && screen.value.loginAttempt.isNotEmpty()) main.postDelayed(pollLoop, 3000); return@post }
                try {
                    val obj = JSONObject(Net.payload(body))
                    when (obj.optString("status")) {
                        "success" -> { stopLoginUi(); toast("登录成功"); refreshStatus() }
                        "expired" -> { patch { copy(loginAttempt = "", qr = null, qrInfo = "二维码已过期，请重新获取") }; main.removeCallbacks(qrTick) }
                        else -> {
                            val err = obj.optString("error", "")
                            patch { copy(qrInfo = if (err.isNotEmpty()) "确认失败：$err ${obj.optString("message")}" else "已提交，等待米家确认…") }
                            if (err.isEmpty() && resumed) main.postDelayed(pollLoop, 2500)
                        }
                    }
                } catch (e: Exception) { patch { copy(qrInfo = "确认失败：${e.message}") } }
            }
        }.start()
    }

    private fun stopLoginUi() {
        main.removeCallbacks(qrTick); main.removeCallbacks(pollLoop)
        patch { copy(loginAttempt = "", qr = null, qrInfo = "尚未获取二维码") }
    }

    private fun confirmLogout(thenLogin: Boolean) {
        showDialog(if (thenLogin) "切换账号" else "退出登录", if (thenLogin) "先退出当前账号，再扫码登录新的小米账号。" else "将清除本机保存的米家账号凭据与助手授权，服务会停止对外提供控制能力。", if (thenLogin) "继续" else "退出") { doLogout(thenLogin) }
    }

    private fun doLogout(thenLogin: Boolean) {
        toast("正在退出…")
        Thread {
            val msg = try {
                val obj = JSONObject(Net.payload(Net.request("POST", controlUrl("/logout"), "{}", null, 20000, null)))
                if (obj.optString("error").isNotEmpty()) "退出失败：${obj.optString("error")} ${obj.optString("message")}" else "已退出登录"
            } catch (e: Exception) { "退出失败：${e.message}" }
            main.post { toast(msg); refreshStatus(); if (thenLogin && msg.startsWith("已退出")) main.postDelayed({ requestQr() }, 600) }
        }.start()
    }

    private fun saveQrToGallery() {
        val bitmap = screen.value.qr
        if (bitmap == null) { toast("请先获取二维码"); return }
        val name = "mijia-qr-${System.currentTimeMillis()}.png"
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MijiaMCP")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("无法写入相册")
                contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } else {
                if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 43)
                    toast("请授予存储权限后再保存二维码")
                    return
                }
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MijiaMCP")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, name)
                FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)))
            }
            toast("已保存到相册 Pictures/MijiaMCP")
        } catch (e: Exception) { toast("保存失败：${e.message}") }
    }

    private fun localIp(): String? = try {
        val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
        val addresses = interfaces.filter { it.isUp && !it.isLoopback }.flatMap { Collections.list(it.inetAddresses) }
        addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && (it.hostAddress?.startsWith("192.168.") == true || it.hostAddress?.startsWith("10.") == true) }?.hostAddress
            ?: addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
    } catch (_: Exception) { null }

    private fun mcpUrl(): String {
        var host = Prefs.mcpBindHost(this)
        if (host == "0.0.0.0" || host == "::") host = localIp() ?: "127.0.0.1"
        return "http://$host:${Prefs.port(this)}/mcp"
    }

    private fun clientConfigJson(): String {
        val url = mcpUrl()
        return if (Prefs.noAuth(this)) {
            "{\n  \"mcpServers\": {\n    \"mijia\": {\n      \"type\": \"streamable-http\",\n      \"url\": \"$url\"\n    }\n  }\n}"
        } else {
            "{\n  \"mcpServers\": {\n    \"mijia\": {\n      \"type\": \"streamable-http\",\n      \"url\": \"$url\",\n      \"headers\": { \"Authorization\": \"Bearer ${Prefs.bearer(this)}\" }\n    }\n  }\n}"
        }
    }

    private fun mcpHeaders(sessionId: String? = null): HashMap<String, String> = HashMap<String, String>().apply {
        if (!Prefs.noAuth(this@MiuixActivity)) put("Authorization", "Bearer ${Prefs.bearer(this@MiuixActivity)}")
        put("Accept", "application/json, text/event-stream")
        put("Content-Type", "application/json")
        if (sessionId != null) put("mcp-session-id", sessionId)
    }

    private fun mcpSession(): String? {
        val init = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"android-app\",\"version\":\"1.1\"}}}"
        val sid = arrayOfNulls<String>(1)
        val raw = Net.request("POST", mcpUrl(), init, mcpHeaders(), 15000, sid)
        if (Net.payload(raw).isEmpty()) throw IOException("握手无响应")
        return sid[0]
    }

    private fun mcpToolsCall(sessionId: String?, tool: String, args: String): JSONObject {
        val body = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"$tool\",\"arguments\":$args}}"
        val raw = Net.request("POST", mcpUrl(), body, mcpHeaders(sessionId), 60000, null)
        return Net.payload(raw).takeIf { it.isNotEmpty() }?.let { JSONObject(it) } ?: JSONObject()
    }

    private fun selfTest() {
        setBusy("自检中…")
        Thread {
            val result = StringBuilder()
            try {
                val sid = arrayOfNulls<String>(1)
                val init = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"android-app\",\"version\":\"1.1\"}}}"
                val response = JSONObject(Net.payload(Net.request("POST", mcpUrl(), init, mcpHeaders(), 15000, sid))).optJSONObject("result")
                result.append("握手：成功")
                response?.optJSONObject("serverInfo")?.let { result.append("（${it.optString("name")} ${it.optString("version")}）") }
                val toolsRaw = Net.request("POST", mcpUrl(), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}", mcpHeaders(sid[0]), 15000, null)
                val tools = JSONObject(Net.payload(toolsRaw)).optJSONObject("result")?.optJSONArray("tools")
                result.append("\n工具：${tools?.length() ?: 0} 个")
                tools?.let { arr -> for (i in 0 until arr.length()) result.append("\n· ${arr.getJSONObject(i).optString("name")}") }
            } catch (e: Exception) { result.append("自检失败：${e.message}") }
            main.post { setBusy(""); showDialog("MCP 自检", result.toString()) }
        }.start()
    }

    private fun listDevices() {
        setBusy("正在拉取设备清单…")
        Thread {
            val result = try {
                val response = mcpToolsCall(mcpSession(), "miot_list_devices", "{}")
                val error = response.optJSONObject("error")
                if (error != null) "调用失败：${error.optString("message")}" else {
                    val content = response.optJSONObject("result")?.optJSONArray("content")
                    val text = if (content == null || content.length() == 0) "无内容返回：$response" else content.getJSONObject(0).optString("text")
                    if (text.length > 5000) text.take(5000) + "\n…" else text
                }
            } catch (e: Exception) { "失败：${e.message}\n（若提示未登录，请先完成扫码登录）" }
            main.post { setBusy(""); showDialog("设备清单", result) }
        }.start()
    }

    private fun saveSettings() {
        val current = screen.value
        val port = current.port.trim().toIntOrNull()?.takeIf { it in 1024..65535 }
        if (port == null) { toast("端口需在 1024-65535 之间"); return }
        val host = current.bindHost.trim().ifEmpty { "0.0.0.0" }
        val bearer = current.bearerInput.trim().ifEmpty { if (current.noAuth) Prefs.bearer(this) else "" }
        if (bearer.isEmpty()) { toast("Bearer 不能为空"); return }
        Prefs.save(this, port, host, bearer, current.allowLan, current.noAuth)
        Prefs.setAutoStart(this, current.autoStart)
        toast("已保存，正在重启服务")
        MijiaService.start(this)
        loadPreferences()
        scheduleRefresh(1600)
    }

    private fun applyToolPreset(allEnabled: Boolean) {
        for (tool in MIJIA_TOOLS) {
            val readOnly = tool.id in setOf("miot_list_devices", "list_rooms", "get_room_devices", "get_status", "tools_search", "skills_manage")
            Prefs.setToolEnabled(this, tool.id, allEnabled || readOnly)
        }
        updateToolStates()
        toast((if (allEnabled) "已全部启用" else "已仅保留只读工具") + "，点「应用并重启」后生效")
    }

    private fun updateToolStates() { patch { copy(tools = MIJIA_TOOLS.associate { it.id to Prefs.toolEnabled(this@MiuixActivity, it.id) }) } }

    private fun askBattery() {
        try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
        catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) { toast("请在系统设置中把本应用加入省电白名单") } }
    }

    private fun openAutostart() {
        val candidates = arrayOf(
            arrayOf("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            arrayOf("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
        )
        for (candidate in candidates) try { startActivity(Intent().setComponent(ComponentName(candidate[0], candidate[1]))); return } catch (_: Exception) { }
        toast("当前系统无自启动管理页，请在系统设置中允许自启动")
    }

    private fun openAccessibility() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); toast("请在列表中找到「米家 MCP 保活」并开启") }
        catch (_: Exception) { toast("无法打开无障碍设置，请手动进入 系统设置 → 无障碍") }
    }

    private fun applyRootKeepAlive() {
        setBusy("正在请求 root…")
        Thread {
            val output = try {
                val script = "cmd deviceidle whitelist +$packageName; cmd appops set $packageName RUN_IN_BACKGROUND allow; cmd appops set $packageName RUN_ANY_IN_BACKGROUND allow; echo DONE"
                val process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
                val text = process.inputStream.bufferedReader().use { it.readText() }
                val code = process.waitFor()
                text + "\nexit=$code" + if (text.contains("DONE")) "" else "\n没有拿到 root：请在超级用户管理器中授权后重试。"
            } catch (e: Exception) { "失败：${e.message}" }
            main.post { setBusy(""); showDialog("保活设置结果", output); refreshStatus() }
        }.start()
    }

    private fun showLog() {
        val file = Deployer.logFile(this)
        val text = if (file.exists()) try { file.readLines().takeLast(300).joinToString("\n") } catch (e: Exception) { "读取日志失败：$e" } else "暂无日志（服务尚未启动过）"
        showDialog("运行日志", text)
    }

    private fun showDialog(title: String, message: String, positive: String = "关闭", action: (() -> Unit)? = null) { patch { copy(dialogTitle = title, dialogMessage = message, dialogPositive = positive, dialogAction = action) } }
    private fun dismissDialog() { patch { copy(dialogTitle = "", dialogMessage = "", dialogPositive = "", dialogAction = null) } }
    private fun setBusy(value: String) { patch { copy(busy = value) } }
    private fun scheduleRefresh(delay: Long) { main.postDelayed({ refreshStatus() }, delay) }
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    private fun copy(label: String, value: String) { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, value)); toast("已复制：$label") }
}
