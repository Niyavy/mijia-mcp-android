package com.mijia.mcp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 划掉后台后由 AlarmManager 唤醒，补拉核心前台服务。 */
public class RestartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Prefs.autoStart(context) || !Prefs.serviceWanted(context)) {
            return;
        }
        MijiaService.ensureStarted(context);
    }
}
