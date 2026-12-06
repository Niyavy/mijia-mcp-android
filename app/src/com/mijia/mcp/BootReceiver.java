package com.mijia.mcp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机自启：拉起前台服务（需系统未限制自启动）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Prefs.autoStart(context)) {
            return;
        }
        try {
            MijiaService.start(context);
        } catch (Throwable ignored) {
        }
    }
}
