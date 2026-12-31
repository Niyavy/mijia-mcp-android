package com.mijia.mcp;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;

/**
 * 无障碍保活服务。
 *
 * 作用有两个：
 * 1. 作为系统无障碍服务常驻，让本 App 进程获得更高的优先级，降低被
 *    HyperOS / MIUI 等 OEM 后台清理策略冻结或杀掉的概率；
 * 2. 周期性看护 {@link MijiaService} 与原生 mijia-headless 子进程，
 *    发现掉线立即拉起。
 *
 * 该服务只做保活与自愈，不读取屏幕内容、不执行任何手势、不采集用户数据。
 */
public class MijiaKeepAliveService extends AccessibilityService {
    private static final String TAG = "MijiaKeepAlive";
    /** 看护周期：一分钟一次，足够覆盖常见的后台冻结窗口。 */
    private static final long WATCHDOG_MS = 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable watchdog = new Runnable() {
        public void run() {
            if (Prefs.serviceWanted(MijiaKeepAliveService.this)) {
                worker.execute(() -> {
                    try {
                        MijiaService.ensureStarted(MijiaKeepAliveService.this);
                    } catch (Throwable t) {
                        Log.w(TAG, "watchdog tick failed", t);
                    }
                });
            }
            handler.postDelayed(this, WATCHDOG_MS);
        }
    };

    @Override
    public void onDestroy() {
        handler.removeCallbacks(watchdog);
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            info = new AccessibilityServiceInfo();
        }
        // 只保留窗口状态事件，且不读取窗口内容，尽量降低权限观感。
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 1000;
        setServiceInfo(info);

        Log.i(TAG, "accessibility keep-alive connected");
        handler.removeCallbacks(watchdog);
        handler.post(watchdog);
        // 无障碍服务被系统拉起时，顺带确保前台服务与原生进程在跑。
        worker.execute(() -> MijiaService.ensureStarted(this));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 保活占位：刻意不解析事件内容。
    }

    @Override
    public void onInterrupt() {
        // 无需中断处理。
    }

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacks(watchdog);
        return super.onUnbind(intent);
    }

    /** 判断本 App 的无障碍服务是否已在系统设置中被启用。 */
    static boolean isEnabled(Context c) {
        try {
            String expected = c.getPackageName() + "/" + MijiaKeepAliveService.class.getName();
            String enabled = Settings.Secure.getString(
                    c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return enabled != null
                    && enabled.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT));
        } catch (Throwable t) {
            return false;
        }
    }
}
