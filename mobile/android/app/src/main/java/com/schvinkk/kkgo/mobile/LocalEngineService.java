package com.schvinkk.kkgo.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * 本机引擎前台保活服务（参考 dsh-Go 的 DshService 设计）：
 *   - 首次解压 / 启动期间持有 PARTIAL_WAKE_LOCK，防止熄屏后 CPU 休眠导致解压或 DSH 初始化卡住
 *   - 常驻低优先级通知展示引擎状态，并提供「停止本机引擎」动作
 *   - Activity 退到后台或划掉任务后，本机 DSH 仍继续运行（Web 服务不断开）
 */
public final class LocalEngineService extends Service {

    private static final String CHANNEL_ID = "kkgo_local_engine";
    private static final int NOTIF_ID = 4311;
    private static final String ACTION_START = "com.schvinkk.kkgo.mobile.action.ENGINE_START";
    private static final String ACTION_STOP = "com.schvinkk.kkgo.mobile.action.ENGINE_STOP";
    private static final long WAKE_LOCK_TIMEOUT_MS = 15L * 60L * 1000L;

    private static volatile LocalEngineService current;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private boolean foregroundStarted = false;

    static void start(Context context) {
        if (current != null) return;
        try {
            Intent i = new Intent(context.getApplicationContext(), LocalEngineService.class).setAction(ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) {
                context.getApplicationContext().startForegroundService(i);
            } else {
                context.getApplicationContext().startService(i);
            }
        } catch (Exception ignored) {
            // Android 12+ 在后台不允许启动前台服务时忽略；前台 Activity 中启动正常
        }
    }

    /** LocalEngine 就绪时回调（可在任意线程调用）。 */
    static void onEngineReadyFromEngine() {
        final LocalEngineService s = current;
        if (s == null) return;
        s.mainHandler.post(s::updateNotificationReady);
    }

    /** 引擎启动失败或退出时回调（可在任意线程调用）。 */
    static void onEngineStoppedFromEngine() {
        final LocalEngineService s = current;
        if (s == null) return;
        s.mainHandler.post(s::shutdownSelf);
    }

    private void updateNotificationReady() {
        if (!foregroundStarted || current != this) return;
        releaseWakeLock();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification("本机引擎运行中 · 点击返回 KK Go"));
        } catch (Exception ignored) {
        }
    }

    private void shutdownSelf() {
        releaseWakeLock();
        foregroundStarted = false;
        if (current == this) current = null;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        stopSelf();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            try {
                LocalEngine.get(this).stop();
            } catch (Exception ignored) {
            }
            shutdownSelf();
            return START_NOT_STICKY;
        }
        // 引擎已停止/已失败时（例如 Activity 在引擎启动失败后才把服务拉起）不要常驻空通知
        if (!LocalEngine.get(this).isBusy()) {
            shutdownSelf();
            return START_NOT_STICKY;
        }
        if (!foregroundStarted) {
            Notification n = buildNotification("正在准备本机引擎…（首次启动需解压约 1.5 GB 运行时）");
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                foregroundStarted = true;
            } catch (Exception e) {
                // 无法进入前台时也继续启动引擎，至少保证前台界面里能用
                stopSelf();
                return START_NOT_STICKY;
            }
            acquireWakeLock();
        }
        return START_NOT_STICKY;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "本机引擎运行状态", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("KK Go 手机版本机引擎的前台运行通知");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, LocalEngineService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("KK Go 本机引擎")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(openPi);
        if (Build.VERSION.SDK_INT >= 31) {
            b.addAction(new Notification.Action.Builder(null, "停止本机引擎", stopPi).build());
        } else {
            b.addAction(0, "停止本机引擎", stopPi);
        }
        return b.build();
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) return;
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kkgo:local-engine");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        if (current == this) current = null;
        foregroundStarted = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
