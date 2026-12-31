package com.mijia.mcp;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 承载原生 MCP 进程的前台服务。
 *
 * <p>用户启动、配置重启和自动恢复走不同入口。自动恢复只检查
 * {@link Prefs#serviceWanted(Context)}，手动停止后不会自行恢复。</p>
 */
public class MijiaService extends Service {
    private static final String TAG = "MijiaService";
    private static final String ACTION_LAUNCH = "com.mijia.mcp.LAUNCH";
    private static final String ACTION_RESTART = "com.mijia.mcp.RESTART";
    private static final int NID = 1001;
    private static final int RESTART_REQUEST = 1002;
    private static final String CHANNEL = "mijia_mcp";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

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
        String action = intent == null ? ACTION_LAUNCH : intent.getAction();
        if (!Prefs.serviceWanted(this)) {
            releaseWake();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        showForeground();
        acquireWake();
        final boolean restart = ACTION_RESTART.equals(action);
        WORKER.execute(() -> {
            if (restart) {
                Deployer.restart(MijiaService.this);
            } else {
                Deployer.start(MijiaService.this);
            }
        });
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        releaseWake();
        super.onDestroy();
    }

    /** 划掉任务卡片后，部分 OEM 系统只会重新创建进程。安排一次延迟补拉。 */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (Prefs.autoStart(this) && Prefs.serviceWanted(this)) {
            scheduleRestart(this);
        }
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "foreground service timeout, type=" + fgsType);
        Deployer.logLine(this, "[service] foreground timeout type=" + fgsType);
        stopForeground(true);
        stopSelf();
        WORKER.execute(() -> Deployer.stop(this));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void showForeground() {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                    NID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    NID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NID, buildNotification());
        }
    }

    /** 前台服务运行期间持有，停止、销毁或系统超时时释放。 */
    @SuppressLint("WakelockTimeout")
    private void acquireWake() {
        if (wakeLock != null && wakeLock.isHeld()) {
            return;
        }
        try {
            PowerManager manager = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wakeLock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mijia:mcp");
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
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(
                CHANNEL,
                "米家 MCP 服务",
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MiuixActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent intent = PendingIntent.getActivity(this, 0, open, flags);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentTitle("米家 MCP 服务运行中")
                .setContentText("MCP · " + Prefs.mcpBindHost(this) + ":" + Prefs.port(this) + "/mcp")
                .setContentIntent(intent)
                .setOngoing(true)
                .build();
    }

    private static PendingIntent restartIntent(Context c) {
        Intent intent = new Intent(c, RestartReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | PendingIntent.FLAG_ONE_SHOT
                | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, RESTART_REQUEST, intent, flags);
    }

    private static void scheduleRestart(Context c) {
        try {
            AlarmManager manager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            long when = System.currentTimeMillis() + 1500L;
            PendingIntent intent = restartIntent(c);
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, intent);
        } catch (Throwable t) {
            Log.w(TAG, "scheduleRestart", t);
        }
    }

    private static void cancelRestart(Context c) {
        try {
            AlarmManager manager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            manager.cancel(restartIntent(c));
        } catch (Throwable ignored) {
        }
    }

    /** 用户显式启动。 */
    public static void start(Context context) {
        launch(context, ACTION_LAUNCH, true);
    }

    /** 配置保存后显式重启，确保新进程读取新环境变量。 */
    public static void restart(Context context) {
        launch(context, ACTION_RESTART, true);
    }

    /**
     * 系统自动恢复入口。不改变用户运行意愿，手动停止后直接返回。
     */
    public static void ensureStarted(Context context) {
        Context c = context.getApplicationContext();
        if (!Prefs.serviceWanted(c)) {
            return;
        }
        launch(c, ACTION_LAUNCH, false);
    }

    private static void launch(Context context, String action, boolean claimWanted) {
        Context c = context.getApplicationContext();
        if (claimWanted) {
            Prefs.setServiceWanted(c, true);
        } else if (!Prefs.serviceWanted(c)) {
            return;
        }
        cancelRestart(c);
        Intent intent = new Intent(c, MijiaService.class).setAction(action);
        try {
            c.startForegroundService(intent);
            return;
        } catch (Throwable t) {
            Deployer.logLine(c, "[service] startForegroundService rejected: " + t);
            Log.w(TAG, "startForegroundService failed", t);
        }

        WORKER.execute(() -> {
            if (Prefs.rootEnabled(c) && Prefs.serviceWanted(c)) {
                try {
                    Process process = new ProcessBuilder(
                            "su",
                            "-c",
                            "am start-foreground-service -n " + c.getPackageName() + "/.MijiaService")
                            .redirectErrorStream(true)
                            .start();
                    process.waitFor();
                } catch (Throwable t) {
                    Deployer.logLine(c, "[service] root start fallback failed: " + t);
                }
            }
            if (Prefs.serviceWanted(c)) {
                if (ACTION_RESTART.equals(action)) {
                    Deployer.restart(c);
                } else {
                    Deployer.start(c);
                }
            }
        });
    }

    public static void stop(Context context) {
        Context c = context.getApplicationContext();
        Prefs.setServiceWanted(c, false);
        cancelRestart(c);
        c.stopService(new Intent(c, MijiaService.class));
        WORKER.execute(() -> Deployer.stop(c));
    }
}
