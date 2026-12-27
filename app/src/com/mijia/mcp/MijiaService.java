package com.mijia.mcp;

import android.app.AlarmManager;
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

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 前台服务：承载原生 MCP 进程，常驻通知，被杀后由系统按 START_STICKY 重新拉起。
 */
public class MijiaService extends Service {
    private static final String TAG = "MijiaService";
    public static final String ACTION_START = "com.mijia.mcp.START";
    public static final String ACTION_STOP = "com.mijia.mcp.STOP";
    private static final String ACTION_RESTART = "com.mijia.mcp.RESTART";
    private static final int NID = 1001;
    private static final int RESTART_REQUEST = 1002;
    private static final String CHANNEL = "mijia_mcp";

    private static volatile boolean running;

    private PowerManager.WakeLock wakeLock;

    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            Prefs.setServiceWanted(this, false);
            cancelRestart(this);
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
        running = false;
        releaseWake();
        super.onDestroy();
    }

    /** 划掉后台任务时系统回调此方法，但不会重启 START_STICKY 服务，需主动安排重拉。 */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (Prefs.autoStart(this) && Prefs.serviceWanted(this)) {
            scheduleRestart(this);
        }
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

    private static PendingIntent restartIntent(Context c) {
        Intent i = new Intent(c, RestartReceiver.class).setAction(ACTION_RESTART);
        int flag = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= 23) {
            flag |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(c, RESTART_REQUEST, i, flag);
    }

    private static void scheduleRestart(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            long when = System.currentTimeMillis() + 1500L;
            if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, restartIntent(c));
            } else if (Build.VERSION.SDK_INT >= 19) {
                am.setExact(AlarmManager.RTC_WAKEUP, when, restartIntent(c));
            } else {
                am.set(AlarmManager.RTC_WAKEUP, when, restartIntent(c));
            }
        } catch (Throwable t) {
            Log.w(TAG, "scheduleRestart", t);
        }
    }

    private static void cancelRestart(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            am.cancel(restartIntent(c));
        } catch (Throwable ignored) {
        }
    }

    public static void start(Context context) {
        final Context c = context.getApplicationContext();
        Prefs.setServiceWanted(c, true);
        cancelRestart(c);
        Intent i = new Intent(c, MijiaService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
            return;
        } catch (Throwable t) {
            // Android 12+ 后台启动前台服务会被系统拒绝（ForegroundServiceStartNotAllowedException）。
            Deployer.logLine(c, "[service] startForegroundService rejected: " + t);
            Log.w(TAG, "startForegroundService failed", t);
        }
        // 兜底 1：已授权 root 时借 shell/root 身份绕过后台 FGS 限制。
        // 兜底 2：无论前台服务能否拉起，先确保原生 MCP 进程在跑。
        new Thread(new Runnable() {
            public void run() {
                try {
                    Process p = new ProcessBuilder("su", "-c",
                            "am start-foreground-service -n " + c.getPackageName() + "/.MijiaService")
                            .redirectErrorStream(true).start();
                    BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    String out = br.readLine();
                    br.close();
                    p.waitFor();
                    Deployer.logLine(c, "[service] root start-foreground-service: " + out);
                } catch (Throwable t) {
                    Deployer.logLine(c, "[service] root fallback failed: " + t);
                }
                Deployer.start(c);
            }
        }, "mijia-start-fallback").start();
    }

    public static void stop(Context c) {
        Prefs.setServiceWanted(c, false);
        cancelRestart(c);
        Intent i = new Intent(c, MijiaService.class).setAction(ACTION_STOP);
        c.startService(i);
    }
}
