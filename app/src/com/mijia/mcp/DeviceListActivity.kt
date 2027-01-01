package com.mijia.mcp

import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

internal data class DeviceListUiState(
    val loading: Boolean = true,
    val progress: String = "正在加载设备清单…",
    val snapshot: DeviceListSnapshot? = null,
    val error: String? = null,
    val query: String = "",
    val filter: DeviceFilter = DeviceFilter.All,
    val statuses: Map<String, DeviceStatusSnapshot> = emptyMap(),
    val statusError: String? = null
)

class DeviceListActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val screen = mutableStateOf(DeviceListUiState())
    private var loadingInFlight = false
    private var statusGeneration = 0
    @Volatile
    private var active = false
    @Volatile
    private var destroyed = false
    private val statusRefreshRunnable = object : Runnable {
        override fun run() {
            if (!active || destroyed) return
            refreshStatuses()
            main.postDelayed(this, STATUS_REFRESH_INTERVAL_MS)
        }
    }

    companion object {
        private const val STATUS_REFRESH_INTERVAL_MS = 30_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = this@DeviceListActivity
        setContentView(ComposeView(host).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val themeController = remember { ThemeController(ColorSchemeMode.System) }
                MiuixTheme(controller = themeController) {
                    DeviceListScreen(
                        state = screen.value,
                        onBack = { finish() },
                        onRefresh = { loadDevices() },
                        onQueryChange = { value -> patch { copy(query = value) } },
                        onFilterChange = { filter -> patch { copy(filter = filter) } }
                    )
                }
            }
        })
        configureSystemBars()
        loadDevices()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configureSystemBars()
    }

    override fun onStart() {
        super.onStart()
        active = true
        if (screen.value.snapshot != null) refreshStatuses()
        main.postDelayed(statusRefreshRunnable, STATUS_REFRESH_INTERVAL_MS)
    }

    override fun onStop() {
        active = false
        statusGeneration++
        main.removeCallbacks(statusRefreshRunnable)
        super.onStop()
    }

    override fun onDestroy() {
        destroyed = true
        active = false
        statusGeneration++
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun configureSystemBars() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val decor = window.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            decor.windowInsetsController?.setSystemBarsAppearance(
                if (dark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = if (dark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    private fun patch(transform: DeviceListUiState.() -> DeviceListUiState) {
        screen.value = screen.value.transform()
    }

    private fun onMain(action: () -> Unit) {
        if (destroyed) return
        main.post {
            if (!destroyed) action()
        }
    }

    private fun loadDevices() {
        if (loadingInFlight) return
        loadingInFlight = true
        patch { copy(loading = true, error = null, progress = "正在连接 MCP 服务…") }
        val app = this
        Thread {
            try {
                val snapshot = DeviceListLoader.load(app) { message ->
                    onMain { patch { copy(progress = message) } }
                }
                onMain {
                    loadingInFlight = false
                    patch { copy(loading = false, snapshot = snapshot, error = null) }
                    refreshStatuses()
                }
            } catch (e: Exception) {
                onMain {
                    loadingInFlight = false
                    patch { copy(loading = false, error = friendlyError(e)) }
                }
            }
        }.start()
    }

    private fun refreshStatuses() {
        val snapshot = screen.value.snapshot ?: return
        val devices = snapshot.devices.filter {
            it.did.isNotBlank() && it.homeId.isNotBlank()
        }
        if (devices.isEmpty()) return
        val generation = ++statusGeneration
        val app = this
        Thread {
            try {
                val result = DeviceStatusLoader.loadWithDiagnostics(app, devices)
                onMain {
                    if (generation != statusGeneration || !active) return@onMain
                    patch {
                        copy(
                            statuses = DeviceStatusLoader.mergeStale(statuses, result.statuses),
                            statusError = result.errors.joinToString("；").takeIf { it.isNotBlank() }
                        )
                    }
                }
            } catch (e: Exception) {
                onMain {
                    if (generation != statusGeneration || !active) return@onMain
                    patch {
                        copy(
                            statuses = DeviceStatusLoader.mergeStale(statuses, emptyMap()),
                            statusError = friendlyError(e).replace('\n', ' ').take(200)
                        )
                    }
                }
            }
        }.start()
    }

    private fun friendlyError(e: Exception): String {
        val message = e.message?.takeIf { it.isNotBlank() } ?: "未知错误"
        return when {
            message.contains("未登录") || message.contains("authExpired") || message.contains("登录") ->
                "$message\n请返回首页完成扫码登录后再试。"
            message.contains("Connection refused", true) || message.contains("failed to connect", true) || message.contains("ECONNREFUSED", true) ->
                "无法连接本机 MCP 服务，请确认服务正在运行。\n$message"
            else -> message
        }
    }
}
