package com.mijia.mcp

import android.content.res.Configuration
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

internal data class LogUiState(
    val loading: Boolean = true,
    val summary: LogSummary = LogSummary(emptyList(), 0, 0, 0, 0),
    val query: String = "",
    val filter: LogFilter = LogFilter.All,
    val confirmClear: Boolean = false
)

class LogActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val screen = mutableStateOf(LogUiState())
    @Volatile
    private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = this@LogActivity
        setContentView(ComposeView(host).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val themeController = remember { ThemeController(ColorSchemeMode.System) }
                MiuixTheme(controller = themeController) {
                    LogScreen(
                        state = screen.value,
                        onBack = { finish() },
                        onRefresh = { loadLogs() },
                        onQueryChange = { value -> patch { copy(query = value) } },
                        onFilterChange = { filter -> patch { copy(filter = filter) } },
                        onAskClear = { patch { copy(confirmClear = true) } },
                        onDismissClear = { patch { copy(confirmClear = false) } },
                        onConfirmClear = { clearLogs() }
                    )
                }
            }
        })
        configureSystemBars()
        loadLogs()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configureSystemBars()
    }

    override fun onDestroy() {
        destroyed = true
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun configureSystemBars() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val decor = window.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            decor.windowInsetsController?.setSystemBarsAppearance(
                if (dark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = if (dark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    private fun patch(transform: LogUiState.() -> LogUiState) {
        screen.value = screen.value.transform()
    }

    private fun onMain(action: () -> Unit) {
        if (destroyed) return
        main.post {
            if (!destroyed) action()
        }
    }

    private fun loadLogs() {
        patch { copy(loading = true) }
        Thread {
            val text = try { Deployer.readAllLogs(this) } catch (_: Exception) { "" }
            val summary = LogParser.parse(text)
            onMain { patch { copy(loading = false, summary = summary) } }
        }.start()
    }

    private fun clearLogs() {
        Thread {
            try {
                Deployer.clearLogs(this)
                Deployer.logLine(this, "[app] 日志已清空")
            } catch (_: Exception) {
            }
            val summary = LogParser.parse(Deployer.readAllLogs(this))
            onMain { patch { copy(confirmClear = false, summary = summary) } }
        }.start()
    }
}
