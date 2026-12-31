package com.schvinkk.kkgo.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Shizuku 高级权限桥（以 ADB shell / uid 2000 身份在手机宿主上执行命令）。
 *
 * 只使用 Shizuku 官方 API + 其 AIDL 服务接口（libs 下的 4 个 MIT 许可 jar），
 * 不依赖第三方依赖框架；命令通过 Shizuku 服务端 newProcess（Shizuku 13 服务端仍保留）执行，
 * 输出走 ParcelFileDescriptor 管道并发读取，避免 Binder 1MB 事务上限与死锁。
 * 能力边界：shell 权限不是 root，不能绕过 Android 权限模型；所有命令由用户在控制台显式触发。
 */
final class ShizukuManager {

    static final int REQUEST_CODE = 4201;
    static final String PACKAGE = "moe.shizuku.privileged.api";
    static final String PERMISSION = "moe.shizuku.manager.permission.API_V23";
    static final String DOWNLOAD_URL = "https://shizuku.rikka.app/download/";

    static final int EXIT_TIMEOUT = -1000;
    static final int EXIT_FAILURE = -1;
    private static final int MAX_OUTPUT_BYTES = 256 * 1024;
    private static final int READER_JOIN_TIMEOUT_MS = 2500;

    enum State {
        NOT_INSTALLED,
        NOT_RUNNING,
        PERMISSION_DENIED,
        READY
    }

    interface Listener {
        void onShizukuStateChanged();
    }

    static final class Result {
        final String output;
        final int exitCode;
        final boolean timedOut;
        final long elapsedMs;
        final boolean exitCodeKnown;

        Result(String output, int exitCode, boolean timedOut, long elapsedMs) {
            this(output, exitCode, timedOut, elapsedMs, true);
        }

        Result(String output, int exitCode, boolean timedOut, long elapsedMs, boolean exitCodeKnown) {
            this.output = output == null ? "" : output;
            this.exitCode = exitCode;
            this.timedOut = timedOut;
            this.elapsedMs = elapsedMs;
            this.exitCodeKnown = exitCodeKnown;
        }

        boolean isSuccess() {
            return !timedOut && exitCodeKnown && exitCode == 0;
        }
    }

    private static ShizukuManager instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();

    private final Shizuku.OnBinderReceivedListener binderReceivedListener =
            new Shizuku.OnBinderReceivedListener() {
                @Override
                public void onBinderReceived() {
                    notifyChangedAsync();
                }
            };
    private final Shizuku.OnBinderDeadListener binderDeadListener =
            new Shizuku.OnBinderDeadListener() {
                @Override
                public void onBinderDead() {
                    notifyChangedAsync();
                }
            };
    private final Shizuku.OnRequestPermissionResultListener permissionListener =
            new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    notifyChangedAsync();
                }
            };

    static synchronized ShizukuManager get(Context context) {
        if (instance == null) instance = new ShizukuManager(context.getApplicationContext());
        return instance;
    }

    private ShizukuManager(Context app) {
        this.app = app;
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable ignored) {
        }
    }

    void addListener(Listener l) {
        if (l == null) return;
        synchronized (listeners) {
            if (!listeners.contains(l)) listeners.add(l);
        }
    }

    void removeListener(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    private void notifyChangedAsync() {
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Listener> copy;
                synchronized (listeners) {
                    copy = new ArrayList<>(listeners);
                }
                for (Listener l : copy) {
                    try {
                        l.onShizukuStateChanged();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    State getState() {
        return computeState(app);
    }

    static State computeState(Context ctx) {
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.isPreV11()) return State.NOT_RUNNING;
                return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                        ? State.READY : State.PERMISSION_DENIED;
            }
        } catch (Throwable ignored) {
        }
        return isInstalled(ctx) ? State.NOT_RUNNING : State.NOT_INSTALLED;
    }

    static boolean isInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String stateLabel(State state) {
        if (state == State.READY) return "已就绪";
        if (state == State.PERMISSION_DENIED) return "等待授权";
        if (state == State.NOT_RUNNING) return "服务未运行";
        return "未安装";
    }

    static String stateDescription(State state) {
        if (state == State.READY) {
            return "Shizuku 服务运行中且已授权，可在手机宿主以 ADB shell 身份执行命令";
        }
        if (state == State.PERMISSION_DENIED) {
            return "Shizuku 服务正在运行，还需在弹窗中允许 KK Go 使用 Shizuku";
        }
        if (state == State.NOT_RUNNING) {
            return "已安装 Shizuku，但服务未启动；请打开 Shizuku 按引导启动服务（Android 11+ 可用无线调试）";
        }
        return "未检测到 Shizuku；安装并启动 Shizuku 后才能使用宿主高级权限";
    }

    /** 必须主线程调用；Shizuku 内部要求在主线程发起权限请求。 */
    void requestPermission() {
        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (getState() == State.PERMISSION_DENIED) {
                        Shizuku.requestPermission(REQUEST_CODE);
                    }
                } catch (Throwable t) {
                    toast("申请 Shizuku 授权失败：" + shortMsg(t));
                }
            }
        });
    }

    void openShizukuOrDownload(final Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        State st = getState();
        if (st == State.NOT_INSTALLED) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(i);
            } catch (Exception e) {
                toast("无法打开浏览器，请手动搜索 Shizuku 下载安装");
            }
            return;
        }
        try {
            Intent launch = activity.getPackageManager().getLaunchIntentForPackage(PACKAGE);
            if (launch == null) {
                toast("未找到 Shizuku 启动入口，请手动打开 Shizuku");
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(launch);
        } catch (Exception e) {
            toast("打开 Shizuku 失败：" + shortMsg(e));
        }
    }

    /**
     * 在宿主 Android 上执行命令（阻塞调用，必须在后台线程调用）。
     * 输出包含 stdout + stderr，上限 256KB；超时会销毁远端进程并返回 timedOut=true。
     */
    Result runCommand(String command, int timeoutMs) throws IOException {
        String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) throw new IOException("命令不能为空");
        State st = getState();
        if (st != State.READY) {
            throw new IOException("Shizuku 尚未就绪（" + stateLabel(st) + "）");
        }
        int timeout = Math.max(1000, Math.min(timeoutMs <= 0 ? 30000 : timeoutMs, 120000));
        long startedAt = System.currentTimeMillis();
        String taskId = Long.toHexString(System.nanoTime());
        String pidFile = "/data/local/tmp/kkgo-shizuku-" + taskId + ".pid";
        IRemoteProcess proc = null;
        ParcelFileDescriptor outFd = null;
        ParcelFileDescriptor errFd = null;
        ParcelFileDescriptor inFd = null;
        try {
            IBinder binder = Shizuku.getBinder();
            if (binder == null) throw new IOException("Shizuku binder 不可用");
            IShizukuService service = IShizukuService.Stub.asInterface(binder);
            if (service == null) throw new IOException("Shizuku 服务不可用");
            // 记录远端 sh 的 PID（退出时自动清理），超时后据此递归结束整棵子进程树，避免残留进程。
            String wrapped = "trap 'rm -f " + pidFile + "' 0; echo $$ > " + pidFile + "; " + cmd;
            proc = service.newProcess(new String[]{"sh", "-c", wrapped}, null, null);
            if (proc == null) throw new IOException("Shizuku 服务未能创建进程（服务端可能不支持 newProcess）");
            try {
                outFd = proc.getInputStream();
            } catch (Throwable ignored) {
            }
            try {
                errFd = proc.getErrorStream();
            } catch (Throwable ignored) {
            }
            try {
                inFd = proc.getOutputStream();
            } catch (Throwable ignored) {
            }
            // 立即关闭 stdin，避免需要交互输入的命令挂起；输出文件描述符由读取线程负责关闭。
            if (inFd != null) {
                try {
                    new ParcelFileDescriptor.AutoCloseOutputStream(inFd).close();
                } catch (Throwable ignored) {
                }
                inFd = null;
            }
            Drain outDrain = outFd == null ? null : new Drain(outFd, "kkgo-shizuku-out");
            Drain errDrain = errFd == null ? null : new Drain(errFd, "kkgo-shizuku-err");
            if (outDrain != null) outDrain.start();
            if (errDrain != null) errDrain.start();
            // 所有权交给 Drain 后置空，避免 finally 重复关闭。
            outFd = null;
            errFd = null;

            boolean finished;
            try {
                finished = proc.waitForTimeout(timeout, TimeUnit.MILLISECONDS.name());
            } catch (Throwable e) {
                // 某些服务端不实现 waitForTimeout 时退回轮询 alive()。
                finished = waitAlive(proc, timeout);
            }
            int exitCode;
            boolean exitCodeKnown = true;
            if (finished) {
                try {
                    exitCode = proc.exitValue();
                } catch (Throwable e) {
                    exitCode = EXIT_FAILURE;
                    exitCodeKnown = false;
                }
            } else {
                try {
                    proc.destroy();
                } catch (Throwable ignored) {
                }
                cleanupTimedOutTree(service, pidFile);
                exitCode = EXIT_TIMEOUT;
                exitCodeKnown = false;
            }
            if (outDrain != null) outDrain.join(READER_JOIN_TIMEOUT_MS);
            if (errDrain != null) errDrain.join(READER_JOIN_TIMEOUT_MS);

            StringBuilder sb = new StringBuilder();
            if (outDrain != null) sb.append(outDrain.text());
            if (errDrain != null) {
                String err = errDrain.text();
                if (err.length() > 0) {
                    if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                    sb.append(err);
                }
            }
            boolean truncated = (outDrain != null && outDrain.truncated()) || (errDrain != null && errDrain.truncated());
            if (truncated) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                sb.append("[输出超过 256KB，已截断]");
            }
            return new Result(sb.toString(), exitCode, !finished, System.currentTimeMillis() - startedAt, exitCodeKnown);
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(shortMsg(e), e);
        } finally {
            closeQuietly(outFd);
            closeQuietly(errFd);
            closeQuietly(inFd);
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * 命令超时后，通过同一 Shizuku 服务起一个短命清理脚本：读取包装 shell 写入的 PID，
     * 递归遍历 /proc/<pid>/task/<pid>/children 先 TERM 再 KILL，最后删除 PID 文件。
     * 清理进程自身有 1.5 秒上限，不阻塞界面返回。
     */
    private static void cleanupTimedOutTree(IShizukuService service, String pidFile) {
        try {
            String script = "p=$(cat '" + pidFile + "' 2>/dev/null); "
                    + "if [ -n \"$p\" ]; then "
                    + "kt() { for c in $(cat /proc/$1/task/$1/children 2>/dev/null); do kt $c; done; kill -TERM $1 2>/dev/null; }; "
                    + "kt $p; sleep 1; "
                    + "kk() { for c in $(cat /proc/$1/task/$1/children 2>/dev/null); do kk $c; done; kill -KILL $1 2>/dev/null; }; "
                    + "kk $p; fi; rm -f '" + pidFile + "' >/dev/null 2>&1";
            IRemoteProcess cleaner = service.newProcess(new String[]{"sh", "-c", script}, null, null);
            if (cleaner == null) return;
            try {
                try {
                    cleaner.waitForTimeout(1500, TimeUnit.MILLISECONDS.name());
                } catch (Throwable ignored) {
                    waitAlive(cleaner, 1000);
                }
            } finally {
                try {
                    cleaner.destroy();
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static final int EXIT_SUCCESS_FALLBACK = EXIT_FAILURE;

    private static boolean waitAlive(IRemoteProcess proc, int timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            try {
                if (!proc.alive()) return true;
            } catch (Throwable ignored) {
                return false;
            }
            try {
                Thread.sleep(120);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static void closeQuietly(ParcelFileDescriptor fd) {
        if (fd != null) {
            try {
                fd.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void toast(final String msg) {
        try {
            main.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show();
                    } catch (Exception ignored) {
                    }
                }
            });
        } catch (Exception ignored) {
        }
    }

    static String shortMsg(Throwable t) {
        if (t == null) return "未知错误";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return m.trim();
    }

    private static final class Drain extends Thread {
        private final ParcelFileDescriptor fd;
        private final java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        private boolean truncated;

        Drain(ParcelFileDescriptor fd, String name) {
            super(name);
            this.fd = fd;
            setDaemon(true);
        }

        @Override
        public void run() {
            InputStream in = null;
            try {
                in = new ParcelFileDescriptor.AutoCloseInputStream(fd);
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) >= 0) {
                    if (n == 0) continue;
                    synchronized (this) {
                        int room = MAX_OUTPUT_BYTES - buf.size();
                        if (room > 0) {
                            int take = Math.min(room, n);
                            buf.write(b, 0, take);
                            if (take < n) truncated = true;
                        } else {
                            truncated = true;
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (in != null) {
                    try {
                        in.close();
                    } catch (Throwable ignored) {
                    }
                } else {
                    closeQuietly(fd);
                }
            }
        }

        synchronized String text() {
            try {
                return buf.toString("UTF-8");
            } catch (Exception e) {
                return new String(buf.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            }
        }

        synchronized boolean truncated() {
            return truncated;
        }
    }
}
