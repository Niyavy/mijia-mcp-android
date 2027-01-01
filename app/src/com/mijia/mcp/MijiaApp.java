package com.mijia.mcp;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

/**
 * 进程级启动入口。
 *
 * 划掉后台后，系统 / OEM 自启动可能只重新拉起进程，而不会创建 Activity，
 * 也不会派发 BOOT_COMPLETED；此前这种场景下没有任何代码会启动核心服务。
 * 这里在每次进程创建时统一补拉，并留一次延迟重试以避开后台启动限制窗口。
 */
public class MijiaApp extends Application {
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        Net.setControlToken(Prefs.controlToken(this));
        scheduleBootstrap(600);
        scheduleBootstrap(4000);
    }

    private void scheduleBootstrap(long delayMs) {
        main.postDelayed(new Runnable() {
            public void run() {
                if (!Prefs.autoStart(MijiaApp.this) || !Prefs.serviceWanted(MijiaApp.this)) {
                    return;
                }
                if (!MijiaService.isRunning()) {
                    MijiaService.ensureStarted(MijiaApp.this);
                }
            }
        }, delayMs);
    }
}
