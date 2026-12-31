package com.mijia.mcp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机自启：拉起前台服务（需系统未限制自启动）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_USER_UNLOCKED.equals(action)) {
            return;
        }
        if (!Prefs.autoStart(context) || !Prefs.serviceWanted(context)) {
            return;
        }
        try {
            MijiaService.ensureStarted(context);
        } catch (Throwable ignored) {
        }
    }
}
