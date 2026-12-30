package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KK Go 本机引擎：在手机本地通过 proot + 内置 Ubuntu rootfs 运行真正的 DeepSeek Harness（DSH）Web 服务。
 * 不依赖电脑、不依赖局域网；首次启动把随 APK 内置的离线运行时解压到应用私有目录，之后每次直接启动。
 *
 * 运行层组成（均随 APK 分发）：
 *   assets/offline-rootfs.bin  Ubuntu 24.04 arm64 + Node.js 24（含 DSH 依赖）
 *   assets/dsh-runtime.bin     DSH 0.2.2 运行时（@deepseek-ai/dsh + 官方 bundles + Web 前端）
 *   lib/arm64-v8a/libproot.so  Termux proot（MIT）+ loader + talloc/android-shmem
 */
final class LocalEngine {

    interface Listener {
        void onPhase(String text, boolean indeterminate, int percent);
        void onReady(String url);
        void onError(String message);
        void onExit(int code, String tail);
    }

    private static final String ASSET_ROOTFS = "offline-rootfs.bin";
    private static final String ASSET_RUNTIME = "dsh-runtime.bin";
    private static final String ASSET_CA = "ca-certificates.crt";
    private static final String ASSET_REGISTER = "register-builtin-plugins.py";
    private static final String ASSET_BUILTIN = "builtin-plugins.json";
    private static final String ASSET_PYTHON = "glibc-python.tar.gz";
    private static final String ASSET_PYTHON_SUPPORT = "python-support.bin";
    private static final String ASSET_PNPM = "pnpm-runtime.bin";
    private static final String READY_MARKER = ".kkgo-engine-v2";
    private static final int DEFAULT_PORT = 18632;
    private static final Pattern TOKEN_URL = Pattern.compile(
            "https?://(?:127\\.0\\.0\\.1|localhost|0\\.0\\.0\\.0):(\\d+)/?\\?token=[A-Za-z0-9._~%\\-]+");
    private static final int LOG_LIMIT = 64 * 1024;

    private static LocalEngine instance;

    private final Context ctx;
    private final File linuxDir;
    private final File rootfsDir;
    private final File libDir;
    private final File tmpDir;
    private final File marker;
    private final File logFile;
    private final Object lock = new Object();
    private final StringBuilder tail = new StringBuilder();

    private Process process;
    private int port = DEFAULT_PORT;
    private String readyUrl = "";
    private boolean starting = false;
    private boolean stopping = false;
    private Listener listener;
    private Thread startThread;

    static synchronized LocalEngine get(Context context) {
        if (instance == null) {
            instance = new LocalEngine(context.getApplicationContext());
        }
        return instance;
    }

    private LocalEngine(Context ctx) {
        this.ctx = ctx;
        this.linuxDir = new File(ctx.getFilesDir(), "linux");
        this.rootfsDir = new File(linuxDir, "ubuntu");
        this.libDir = new File(linuxDir, "lib");
        this.tmpDir = new File(linuxDir, "tmp");
        this.marker = new File(linuxDir, READY_MARKER);
        this.logFile = new File(linuxDir, "engine.log");
    }

    /** 运行引擎的架构要求：目前内置运行时是 arm64-v8a（绝大多数安卓手机）。 */
    static boolean isSupportedAbi() {
        String[] abis = Build.SUPPORTED_ABIS;
        if (abis == null) return false;
        for (String abi : abis) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }

    boolean isExtracted() {
        return marker.isFile()
                && new File(rootfsDir, "usr/local/bin/node").exists()
                && new File(rootfsDir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js").isFile()
                && new File(rootfsDir, "usr/bin/python3.12").isFile()
                && new File(rootfsDir, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs").isFile();
    }

    synchronized boolean isRunning() {
        return process != null && isAlive(process);
    }

    synchronized String getReadyUrl() {
        return readyUrl == null ? "" : readyUrl;
    }

    void attachListener(Listener l) {
        synchronized (lock) {
            listener = l;
        }
    }

    private static boolean isAlive(Process p) {
        try {
            p.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    /** 首次准备 + 启动；可重复调用，已在运行时直接回调 onReady。 */
    void start(Listener l) {
        synchronized (lock) {
            listener = l;
        }
        synchronized (this) {
            if (isRunning() && !readyUrl.isEmpty()) {
                postReady(readyUrl);
                return;
            }
            if (starting) return;
            starting = true;
        }
        startThread = new Thread(this::runStartFlow, "kkgo-local-engine");
        startThread.start();
    }

    void stop() {
        Process p;
        synchronized (this) {
            stopping = true;
            p = process;
            process = null;
            readyUrl = "";
        }
        if (p != null) {
            try {
                p.destroy();
                final Process fp = p;
                Thread killer = new Thread(() -> {
                    try {
                        Thread.sleep(1800);
                        if (isAlive(fp)) fp.destroyForcibly();
                    } catch (InterruptedException ignored) {
                    }
                });
                killer.setDaemon(true);
                killer.start();
            } catch (Exception ignored) {
            }
        }
        synchronized (this) {
            starting = false;
        }
    }

    private void runStartFlow() {
        try {
            emitPhase("正在检查本机运行环境…", true, 0);
            if (!isSupportedAbi()) {
                emitError("本机引擎目前只内置 arm64-v8a（64 位 ARM）运行时，这台设备的 CPU 架构不受支持。");
                return;
            }
            ensureDirs();
            if (!isExtracted()) {
                extractRuntime();
            }
            emitPhase("正在准备手机存储与网络配置…", true, 0);
            prepareNativeLibs();
            writeResolvConf();
            installCaCertificates();
            installGuestHelpers();
            ensureGuestDirs();
            launchGuest();
        } catch (Throwable t) {
            emitError("本机引擎启动失败：" + shortErr(t));
        } finally {
            synchronized (this) {
                starting = false;
            }
        }
    }

    private void ensureDirs() throws IOException {
        for (File d : new File[]{linuxDir, libDir, tmpDir}) {
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("无法创建 " + d);
        }
        if (!rootfsDir.isDirectory() && !rootfsDir.mkdirs()) throw new IOException("无法创建 rootfs 目录");
    }

    private void extractRuntime() throws IOException {
        emitPhase("首次启动：正在解压本机 Linux 运行时（约 1.5 GB，请保持前台并留足存储空间）…", true, 0);
        log("开始解压 " + ASSET_ROOTFS);
        clearDir(rootfsDir);
        // clearDir 只清空子项，rootfsDir 本身可能已存在（ensureDirs 刚创建过）；
        // File.mkdirs() 对已存在的目录会返回 false，必须先判断 isDirectory 再决定是否创建。
        if (!rootfsDir.isDirectory() && !rootfsDir.mkdirs()) {
            throw new IOException("无法创建 rootfs 目录：" + rootfsDir);
        }
        int e1 = TarGzExtractor.extract(ctx, ASSET_ROOTFS, rootfsDir, "系统基础环境", (phase, bytes, files) -> {
            emitPhase("正在解压" + phase + "… 已写入 " + mb(bytes) + " MB / " + files + " 个文件", true, 0);
        });
        log("解压 " + ASSET_ROOTFS + " 完成，异常条目=" + e1);
        emitPhase("正在解压 DSH 内核与 Web 界面…", true, 0);
        int e2 = TarGzExtractor.extract(ctx, ASSET_RUNTIME, rootfsDir, "DSH 内核", (phase, bytes, files) -> {
            emitPhase("正在解压" + phase + "… 已写入 " + mb(bytes) + " MB / " + files + " 个文件", true, 0);
        });
        log("解压 " + ASSET_RUNTIME + " 完成，异常条目=" + e2);
        File node = new File(rootfsDir, "usr/local/bin/node");
        File dsh = new File(rootfsDir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js");
        if (!node.exists() || !dsh.isFile()) {
            throw new IOException("运行时解压不完整（node=" + node.exists() + ", dsh=" + dsh.isFile()
                    + ", 异常条目=" + (e1 + e2) + "），请确认手机剩余存储充足后重试");
        }
        node.setExecutable(true, false);
        emitPhase("正在安装内置 Python 与 pnpm 工具链…", true, 0);
        int e3 = installBundledPython();
        int e4 = installBundledPnpm();
        log("安装 Python 异常条目=" + e3 + "，安装 pnpm 异常条目=" + e4);
        try {
            // 标记写到最后：中途失败下次会重新解压，不会留下“假就绪”状态
            writeText(marker, "1\n");
        } catch (IOException e) {
            log("写就绪标记失败: " + e.getMessage());
        }
    }

    /** 参考 DSHA 的原生启动准备：安装 Ubuntu glibc Python 3.12 与 SQLite/readline 动态库。
     *  rootfs 自带的 Termux Python 依赖 Android 专属路径，无法可靠执行 register-builtin-plugins.py。 */
    private int installBundledPython() throws IOException {
        File py = new File(rootfsDir, "usr/bin/python3.12");
        File enc = new File(rootfsDir, "usr/lib/python3.12/encodings/__init__.py");
        int errors = 0;
        if (!py.isFile() || py.length() == 0 || !enc.isFile()) {
            errors += TarGzExtractor.extract(ctx, ASSET_PYTHON, rootfsDir, "Ubuntu Python", (phase, bytes, files) -> {
                emitPhase("正在解压 Ubuntu Python 环境… 已写入 " + mb(bytes) + " MB", true, 0);
            });
        }
        if (!py.isFile() || !enc.isFile()) {
            throw new IOException("Ubuntu Python 运行环境不完整（python3.12=" + py.isFile()
                    + ", encodings=" + enc.isFile() + "，请确认手机存储充足后重试");
        }
        File sqlite = new File(rootfsDir, "usr/lib/aarch64-linux-gnu/libsqlite3.so.0");
        File readline = new File(rootfsDir, "usr/lib/aarch64-linux-gnu/libreadline.so.8");
        if (!sqlite.isFile() || sqlite.length() == 0 || !readline.isFile() || readline.length() == 0) {
            errors += TarGzExtractor.extract(ctx, ASSET_PYTHON_SUPPORT, rootfsDir, "Python 动态库", null);
        }
        if (!sqlite.isFile() || sqlite.length() == 0 || !readline.isFile() || readline.length() == 0) {
            throw new IOException("Python 动态库不完整（sqlite=" + sqlite.isFile() + ", readline=" + readline.isFile() + "）");
        }
        py.setExecutable(true, false);
        File cmd = new File(rootfsDir, "usr/bin/python3");
        try {
            if (cmd.exists() || java.nio.file.Files.isSymbolicLink(cmd.toPath())) {
                //noinspection ResultOfMethodCallIgnored
                cmd.delete();
            }
            java.nio.file.Files.createSymbolicLink(cmd.toPath(), java.nio.file.Paths.get("python3.12"));
        } catch (Exception e) {
            copyFile(py, cmd);
            cmd.setExecutable(true, false);
        }
        try {
            writeText(new File(rootfsDir, "root/.kkgo-python-version"), "3.12-glibc-arm64\n");
        } catch (IOException ignored) {
        }
        return errors;
    }

    /** 离线安装 pnpm，供 DSH 插件管理与后续插件安装使用；不覆盖用户 npm 全局包。 */
    private int installBundledPnpm() throws IOException {
        int errors = TarGzExtractor.extract(ctx, ASSET_PNPM, rootfsDir, "pnpm", (phase, bytes, files) -> {
            emitPhase("正在解压内置 pnpm… 已写入 " + mb(bytes) + " MB", true, 0);
        });
        File entry = new File(rootfsDir, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs");
        File dist = new File(rootfsDir, "usr/local/lib/dsha-pnpm/dist/pnpm.cjs");
        if (!entry.isFile() || !dist.isFile()) {
            throw new IOException("内置 pnpm 不完整（entry=" + entry.isFile() + ", dist=" + dist.isFile() + "）");
        }
        File wrapper = new File(rootfsDir, "root/dsh-bin/pnpm");
        try {
            writeText(wrapper, "#!/bin/sh\n"
                    + "export npm_config_package_import_method=\"${npm_config_package_import_method-${NPM_CONFIG_PACKAGE_IMPORT_METHOD-copy}}\"\n"
                    + "exec /usr/local/bin/node /usr/local/lib/dsha-pnpm/bin/pnpm.cjs \"$@\"\n");
            wrapper.setExecutable(true, false);
        } catch (IOException e) {
            throw new IOException("写入 pnpm 启动器失败：" + e.getMessage());
        }
        return errors;
    }

    private void prepareNativeLibs() throws IOException {
        File nativeDir = new File(ctx.getApplicationInfo().nativeLibraryDir);
        File proot = findNative(nativeDir, "libproot.so");
        File loader = findNative(nativeDir, "libprootloader.so");
        if (proot == null || !proot.isFile()) throw new IOException("安装包缺少 libproot.so，请重新安装");
        if (loader == null || !loader.isFile()) throw new IOException("安装包缺少 libprootloader.so，请重新安装");
        File talloc = findNative(nativeDir, "libtalloc.so");
        File shmem = findNative(nativeDir, "libandroidshmem.so");
        if (talloc == null || shmem == null) throw new IOException("安装包缺少 proot 依赖库，请重新安装");
        copyFile(talloc, new File(libDir, "libtalloc.so.2"));
        copyFile(shmem, new File(libDir, "libandroid-shmem.so"));
    }

    private static File findNative(File nativeDir, String name) {
        File direct = new File(nativeDir, name);
        if (direct.isFile()) return direct;
        File parent = nativeDir.getParentFile();
        File[] dirs = parent == null ? null : parent.listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                File f = new File(d, name);
                if (d.isDirectory() && f.isFile()) return f;
            }
        }
        return null;
    }

    private void installCaCertificates() {
        File out = new File(rootfsDir, "usr/local/share/kkgo/ca-certificates.crt");
        if (out.isFile() && out.length() > 1024) return;
        try (InputStream in = ctx.getAssets().open(ASSET_CA)) {
            File parent = out.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            try (OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
        } catch (Exception e) {
            log("写入 CA 根证书失败: " + e.getMessage());
        }
    }

    /** 与 DSHA 相同的启动契约：首次启动前把官方核心 bundle 与内置插件注册进 web profile，
     *  否则 DSH 启动时找不到 @deepseek-ai/dsh-base / dsh-web-app 等必需插件而失败或白屏。 */
    private void installGuestHelpers() {
        File dir = new File(rootfsDir, "usr/local/share/kkgo");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            log("创建 guest 辅助目录失败: " + dir);
            return;
        }
        for (String name : new String[]{ASSET_REGISTER, ASSET_BUILTIN}) {
            File out = new File(dir, name);
            try (InputStream in = ctx.getAssets().open(name);
                 OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                log("写入 guest 辅助文件 " + name + " (" + out.length() + " B)");
            } catch (Exception e) {
                log("写入 guest 辅助文件失败 " + name + ": " + e.getMessage());
            }
        }
    }

    private void ensureGuestDirs() {
        File root = new File(rootfsDir, "root");
        if (!root.isDirectory()) root.mkdirs();
        File dsh = new File(root, ".dsh");
        if (!dsh.isDirectory()) dsh.mkdirs();
        File docs = new File(root, "Documents");
        if (!docs.isDirectory()) docs.mkdirs();
    }

    /** 将当前 Android 网络的真实 DNS 写入 guest /etc/resolv.conf。 */
    private void writeResolvConf() {
        List<String> servers = new ArrayList<>();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                LinkProperties lp = net == null ? null : cm.getLinkProperties(net);
                if (lp != null) {
                    for (InetAddress addr : lp.getDnsServers()) {
                        if (addr != null) {
                            String ip = addr.getHostAddress();
                            if (ip != null && !servers.contains(ip)) servers.add(ip);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log("读取系统 DNS 失败: " + e.getMessage());
        }
        if (servers.isEmpty()) {
            servers.add("223.5.5.5");
            servers.add("119.29.29.29");
        }
        servers.add("8.8.8.8");
        StringBuilder sb = new StringBuilder();
        for (String s : servers) sb.append("nameserver ").append(s).append('\n');
        sb.append("options timeout:2 attempts:2\n");
        File resolv = new File(rootfsDir, "etc/resolv.conf");
        try {
            File etc = resolv.getParentFile();
            if (etc != null && !etc.isDirectory()) etc.mkdirs();
            if (resolv.exists() && !resolv.delete()) {
                // 可能是符号链接，尝试写入真实文件位置
            }
            writeText(resolv, sb.toString());
            log("已写入 DNS: " + servers);
        } catch (Exception e) {
            log("写 resolv.conf 失败: " + e.getMessage());
        }
    }

    private void launchGuest() throws IOException {
        int chosen = findFreePort(DEFAULT_PORT);
        this.port = chosen;
        File proot = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libproot.so");
        File loader = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libprootloader.so");
        if (proot == null || loader == null) throw new IOException("proot 可执行文件缺失");
        File nativeDir = proot.getParentFile();
        File loader32 = new File(nativeDir, "libprootloader32.so");

        String rootfs = canonical(rootfsDir);
        String ca = "/usr/local/share/kkgo/ca-certificates.crt";
        String cmd = "export HOME=/root; export PATH=/root/dsh-bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; "
                + "export TMPDIR=/tmp; export TMP=/tmp; export TEMP=/tmp; "
                + "export DSH_HOME=/root/.dsh; export TERM=xterm-256color; export LANG=C.UTF-8; "
                + "export BROWSER=true; export NO_COLOR=1; "
                + "export SSL_CERT_FILE=" + ca + "; export NODE_EXTRA_CA_CERTS=" + ca + "; "
                + "export CURL_CA_BUNDLE=" + ca + "; export REQUESTS_CA_BUNDLE=" + ca + "; "
                // 参考 DSHA 启动流程：先注册官方核心 bundle + 内置插件（幂等），再启动 DSH
                + "python3 /usr/local/share/kkgo/register-builtin-plugins.py > /root/.dsh/kkgo-register.log 2>&1; "
                + "cd /root; exec /usr/local/bin/node /usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js "
                + "--profile web --no-open --host 127.0.0.1 --port " + chosen;

        List<String> argv = new ArrayList<>();
        argv.add(proot.getAbsolutePath());
        argv.add("-L");
        argv.add("--kill-on-exit");
        argv.add("-0");
        argv.add("--rootfs=" + rootfs);
        argv.add("--cwd=/root");
        addBind(argv, rootfs, rootfs);
        addBind(argv, "/dev", "/dev");
        if (new File("/dev/urandom").exists()) addBind(argv, "/dev/urandom", "/dev/random");
        addBind(argv, "/proc", "/proc");
        addBind(argv, "/sys", "/sys");
        if (new File("/system").exists()) addBind(argv, "/system", "/system");
        if (new File("/apex").exists()) addBind(argv, "/apex", "/apex");
        addBind(argv, "/proc/self/fd", "/dev/fd");
        // 手机文件访问：有“所有文件访问”权限就绑定真实共享存储，否则绑定应用外置目录（无需权限、文件管理器可见）
        File publicDir = new File("/storage/emulated/0");
        File storage = null;
        try {
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
                    && publicDir.isDirectory() && publicDir.canRead()) {
                storage = publicDir;
            }
        } catch (Exception ignored) {
        }
        if (storage == null) {
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) {
                if (!ext.isDirectory()) ext.mkdirs();
                storage = ext;
            }
        }
        if (storage != null) {
            addBind(argv, canonical(storage), "/sdcard");
            addBind(argv, canonical(storage), "/storage/emulated/0");
            log("共享存储挂载: " + canonical(storage) + " -> /sdcard");
        }
        argv.add("/bin/bash");
        argv.add("-c");
        argv.add(cmd);

        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.directory(linuxDir);
        pb.redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.put("PROOT_TMP_DIR", tmpDir.getAbsolutePath());
        env.put("PROOT_LOADER", loader.getAbsolutePath());
        if (loader32.isFile()) env.put("PROOT_LOADER_32", loader32.getAbsolutePath());
        env.put("LD_LIBRARY_PATH", libDir.getAbsolutePath() + ":" + nativeDir.getAbsolutePath());
        env.put("HOME", "/root");
        env.put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");

        log("启动本机 DSH：port=" + chosen + " rootfs=" + rootfs);
        emitPhase("正在启动本机 DSH 服务…", true, 0);
        stopping = false;
        Process p = pb.start();
        synchronized (this) {
            process = p;
            readyUrl = "";
        }
        startOutputReader(p);
        startExitWatcher(p);
    }

    private static void addBind(List<String> argv, String host, String guest) {
        argv.add("-b");
        argv.add(host.equals(guest) ? host : host + ":" + guest);
    }

    private void startOutputReader(final Process p) {
        Thread t = new Thread(() -> {
            BufferedReader br = null;
            try {
                br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) {
                    synchronized (tail) {
                        tail.append(line).append('\n');
                        if (tail.length() > LOG_LIMIT) {
                            tail.delete(0, tail.length() - LOG_LIMIT);
                        }
                    }
                    log(line);
                    Matcher m = TOKEN_URL.matcher(line);
                    if (m.find()) {
                        String url = m.group();
                        url = url.replace("localhost", "127.0.0.1").replace("0.0.0.0", "127.0.0.1");
                        synchronized (LocalEngine.this) {
                            if (p != process) continue;
                            readyUrl = url;
                        }
                        postReady(url);
                    }
                }
            } catch (Exception e) {
                log("读取引擎输出结束: " + shortErr(e));
            } finally {
                try {
                    if (br != null) br.close();
                } catch (Exception ignored) {
                }
            }
        }, "kkgo-engine-output");
        t.setDaemon(true);
        t.start();
    }

    private void startExitWatcher(final Process p) {
        Thread t = new Thread(() -> {
            int code;
            try {
                code = p.waitFor();
            } catch (InterruptedException e) {
                return;
            }
            log("本机引擎进程退出 code=" + code);
            boolean current;
            synchronized (LocalEngine.this) {
                current = (p == process);
                if (current) {
                    process = null;
                    readyUrl = "";
                }
            }
            if (current && !stopping) {
                final int c = code;
                final String t2 = tailText();
                synchronized (lock) {
                    if (listener != null) {
                        listener.onExit(c, t2);
                    }
                }
            }
        }, "kkgo-engine-exit");
        t.setDaemon(true);
        t.start();
    }

    private void postReady(final String url) {
        synchronized (lock) {
            if (listener != null) {
                // Listener 实现方自行切回主线程
                listener.onReady(url);
            }
        }
    }

    private void emitPhase(final String text, final boolean indeterminate, final int percent) {
        synchronized (lock) {
            if (listener != null) listener.onPhase(text, indeterminate, percent);
        }
    }

    private void emitError(final String message) {
        log(message);
        synchronized (lock) {
            if (listener != null) listener.onError(message);
        }
    }

    String tailText() {
        synchronized (tail) {
            String s = tail.toString();
            return s.length() > 1200 ? s.substring(s.length() - 1200) : s;
        }
    }

    private void log(String line) {
        try {
            String stamp = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            synchronized (tail) {
                if (!linuxDir.isDirectory()) linuxDir.mkdirs();
                try (FileOutputStream fos = new FileOutputStream(logFile, true)) {
                    fos.write((stamp + " " + line + "\n").getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static int findFreePort(int start) {
        for (int p = start; p < start + 60; p++) {
            try (ServerSocket ss = new ServerSocket(p)) {
                return p;
            } catch (Exception ignored) {
            }
        }
        return start;
    }

    private static String canonical(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        try (InputStream in = new java.io.FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        dst.setReadable(true, false);
    }

    private static void writeText(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void clearDir(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory() && !isSymlink(k)) clearDir(k);
            //noinspection ResultOfMethodCallIgnored
            k.delete();
        }
    }

    private static boolean isSymlink(File f) {
        try {
            File parent = f.getParentFile();
            File canon = parent == null ? f : new File(parent.getCanonicalFile(), f.getName());
            return !canon.getCanonicalFile().equals(canon.getAbsoluteFile());
        } catch (IOException e) {
            return false;
        }
    }

    private static String mb(long bytes) {
        return String.valueOf(bytes / (1024 * 1024));
    }

    private static String shortErr(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return m.length() > 160 ? m.substring(0, 160) : m;
    }
}