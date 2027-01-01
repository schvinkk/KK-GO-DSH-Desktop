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
 *   - 下载 / 解压 / 启动期间持有可续期的 PARTIAL_WAKE_LOCK，防止熄屏/切后台后 CPU 休眠
 *   - START_STICKY：进程被系统或用户划掉后自动拉起，并利用断点日志继续下载/解压，不会从头再来
 *   - 常驻低优先级通知显示实时进度；Activity 退到后台/销毁不会中断安装
 */
public final class LocalEngineService extends Service {

    private static final String CHANNEL_ID = "kkgo_local_engine";
    private static final int NOTIF_ID = 4311;
    private static final String ACTION_START = "com.schvinkk.kkgo.mobile.action.ENGINE_START";
    private static final String ACTION_STOP = "com.schvinkk.kkgo.mobile.action.ENGINE_STOP";
    private static final String ACTION_HOLD = "com.schvinkk.kkgo.mobile.action.KERNEL_UPDATE_HOLD";
    private static final long WAKE_LOCK_TIMEOUT_MS = 45L * 60L * 1000L;
    private static final long PROGRESS_NOTIFY_INTERVAL_MS = 450L;

    private static volatile LocalEngineService current;
    private static volatile String lastProgressText = "正在准备本机引擎…（支持后台运行与断点续传）";
    private static volatile int lastProgressPercent = 0;
    private static volatile boolean lastProgressIndeterminate = true;
    private static volatile long lastNotifyAt = 0;
    /** 内核独立更新/切换期间为 true：引擎停止（为换内核而停）或失败时也不能提前关掉前台保活。 */
    private static volatile boolean holdActive = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private boolean foregroundStarted = false;
    private boolean engineReady = false;

    static void start(Context context) {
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

    /** 内核独立更新期间也保持前台服务与唤醒锁，切后台/锁屏不中断下载解压。 */
    static void startForKernelUpdate(Context context) {
        holdActive = true;
        try {
            Intent i = new Intent(context.getApplicationContext(), LocalEngineService.class).setAction(ACTION_HOLD);
            if (Build.VERSION.SDK_INT >= 26) context.getApplicationContext().startForegroundService(i);
            else context.getApplicationContext().startService(i);
        } catch (Exception ignored) {
        }
    }

    /** 内核更新结束/失败/取消：解除保活并在引擎未运行时关闭前台服务。 */
    static void finishKernelHold() {
        holdActive = false;
        final LocalEngineService s = current;
        if (s == null) return;
        s.mainHandler.post(s::shutdownIfIdle);
    }

    private void shutdownIfIdle() {
        LocalEngine e = null;
        try {
            e = LocalEngine.get(this);
        } catch (Exception ignored) {
        }
        if (e == null || !e.isBusy()) shutdownSelf();
    }

    /** 任意线程：LocalEngine 阶段进度 → 通知栏进度（限频，避免刷爆 NotificationManager）。 */
    static void onEngineProgressFromEngine(final String text, final boolean indeterminate, final int percent) {
        lastProgressText = text == null ? "" : text;
        lastProgressIndeterminate = indeterminate;
        lastProgressPercent = percent;
        final LocalEngineService s = current;
        if (s == null) return;
        long now = System.currentTimeMillis();
        if (now - lastNotifyAt < PROGRESS_NOTIFY_INTERVAL_MS && percent < 100) return;
        lastNotifyAt = now;
        s.mainHandler.post(s::updateNotificationProgress);
    }

    /** LocalEngine 就绪时回调（可在任意线程调用）。 */
    static void onEngineReadyFromEngine() {
        final LocalEngineService s = current;
        if (s == null) return;
        s.mainHandler.post(s::updateNotificationReady);
    }

    /** 引擎启动失败/停止或安装出错时回调（可在任意线程调用）。 */
    static void onEngineStoppedFromEngine() {
        if (holdActive) return; // 内核更新中为切换而停引擎，保活继续
        final LocalEngineService s = current;
        if (s == null) return;
        s.mainHandler.post(s::shutdownSelf);
    }

    private void updateNotificationProgress() {
        if (!foregroundStarted || current != this || engineReady) return;
        try {
            acquireWakeLock(); // 每次进度更新顺带续期唤醒锁，慢速解压超过 45 分钟也不会休眠
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification(lastProgressText,
                        lastProgressIndeterminate, lastProgressPercent));
            }
        } catch (Exception ignored) {
        }
    }

    private void updateNotificationReady() {
        engineReady = true;
        if (current != this) return;
        if (!foregroundStarted) {
            // 引擎在服务尚未进入前台时就已就绪（例如从旧版内置内核离线启动），拉起前台常驻通知
            try {
                startForegroundCompat(buildNotification("本机引擎运行中 · 点击返回 KK Go", true, 0));
                foregroundStarted = true;
            } catch (Exception ignored) {
            }
        }
        releaseWakeLock();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification("本机引擎运行中 · 点击返回 KK Go", true, 0));
        } catch (Exception ignored) {
        }
    }

    private void shutdownSelf() {
        releaseWakeLock();
        foregroundStarted = false;
        engineReady = false;
        holdActive = false;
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
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            holdActive = false;
            try {
                LocalEngine.get(this).stop();
            } catch (Exception ignored) {
            }
            shutdownSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_HOLD.equals(action)) {
            holdActive = true;
            lastProgressText = "正在更新 DSH 内核…（支持后台与断点续传）";
            lastProgressIndeterminate = true;
            lastProgressPercent = 0;
            engineReady = false;
            if (!foregroundStarted) {
                try {
                    startForegroundCompat(buildNotification(lastProgressText, true, 0));
                    foregroundStarted = true;
                } catch (Exception e) {
                    holdActive = false;
                    stopSelf();
                    return START_NOT_STICKY;
                }
            } else {
                updateNotificationProgress();
            }
            acquireWakeLock();
            return START_STICKY;
        }
        LocalEngine engine = LocalEngine.get(this);
        holdActive = false;
        // START_STICKY 空 Intent 重启：进程在下载/解压/运行时被系统杀掉，自动恢复并续解/继续启动
        if (intent == null) {
            try {
                if (!engine.isBusy() && LocalEngine.isSupportedAbi()) {
                    engine.start(null);
                }
            } catch (Exception ignored) {
            }
        }
        if (!engine.isBusy()) {
            // 正常由 Activity 先 engine.start() 再拉起服务；空 Intent 的 sticky 重启已在上面恢复
            shutdownSelf();
            return START_NOT_STICKY;
        }
        if (!foregroundStarted) {
            Notification n = buildNotification(lastProgressText, lastProgressIndeterminate, lastProgressPercent);
            try {
                startForegroundCompat(n);
                foregroundStarted = true;
            } catch (Exception e) {
                // 无法进入前台时也继续启动引擎，至少保证前台界面里能用
                if (engine.isRunning()) return START_STICKY;
                stopSelf();
                return START_NOT_STICKY;
            }
            acquireWakeLock();
        }
        if (engine.isRunning() && !engine.getReadyUrl().isEmpty()) {
            mainHandler.post(this::updateNotificationReady);
        }
        return START_STICKY;
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "本机引擎运行状态", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("KK Go 手机版本机引擎的前台运行与安装进度通知");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification(String text, boolean indeterminate, int percent) {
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
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(openPi);
        if (indeterminate) {
            b.setProgress(0, 0, true);
        } else {
            b.setProgress(100, Math.max(0, Math.min(100, percent)), false);
        }
        if (text != null && text.length() > 60) {
            b.setStyle(new Notification.BigTextStyle().bigText(text));
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.addAction(new Notification.Action.Builder(null, "停止本机引擎", stopPi).build());
            try {
                b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
            } catch (Throwable ignored) {
            }
        } else {
            b.addAction(0, "停止本机引擎", stopPi);
        }
        return b.build();
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kkgo:local-engine");
                wakeLock.setReferenceCounted(false);
            }
            // 非引用计数模式下再次 acquire(timeout) 会重新计时，用于长耗时下载/解压续期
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
    public void onTaskRemoved(Intent rootIntent) {
        // 划掉最近任务后仍保持本机引擎/安装继续，不在这里 stopSelf
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        if (current == this) current = null;
        foregroundStarted = false;
        engineReady = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
