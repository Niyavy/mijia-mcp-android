package com.mijia.mcp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

/** 前台服务：承载原生 MCP 进程，常驻通知，被杀后由系统按 START_STICKY 重新拉起。 */
public class MijiaService extends Service {
    private static final String TAG = "MijiaService";
    public static final String ACTION_START = "com.mijia.mcp.START";
    public static final String ACTION_STOP = "com.mijia.mcp.STOP";
    private static final int NID = 1001;
    private static final String CHANNEL = "mijia_mcp";

    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            releaseWake();
            stopForeground(true);
            stopSelf();
            new Thread(new Runnable() {
                public void run() {
                    Deployer.stop(MijiaService.this);
                }
            }).start();
            return START_NOT_STICKY;
        }
        startForeground(NID, buildNotification());
        acquireWake();
        // 网络探测与进程拉起不能占用主线程（StrictMode 会直接抛异常）。
        new Thread(new Runnable() {
            public void run() {
                Deployer.start(MijiaService.this);
            }
        }, "mijia-deploy").start();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        releaseWake();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void acquireWake() {
        if (wakeLock != null && wakeLock.isHeld()) {
            return;
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mijia:mcp");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        } catch (Throwable t) {
            Log.w(TAG, "wakelock", t);
        }
    }

    private void releaseWake() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
        wakeLock = null;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "米家 MCP 服务",
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MiuixActivity.class);
        int flag = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flag |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flag);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentTitle("米家 MCP 服务运行中")
                .setContentText("MCP · " + Prefs.mcpBindHost(this) + ":" + Prefs.port(this) + "/mcp")
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    public static void start(Context c) {
        Intent i = new Intent(c, MijiaService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }

    public static void stop(Context c) {
        Intent i = new Intent(c, MijiaService.class).setAction(ACTION_STOP);
        c.startService(i);
    }
}
