package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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
 *
 * v2.2.0 按 dsh-Go 的安卓本机运行时实践补强：
 *   - proot 启用 --link2symlink / --sysvipc，并支持 /dev/shm、隐藏宿主 /sys/fs/selinux、/dev/fd、/storage 绑定
 *   - 启动前清理无主的 proot-<pid>-xxxxxx 临时目录，停止时先结束 guest 内的 node 再结束 proot
 *   - Android 网络切换时自动重写 guest /etc/resolv.conf（IPv4 优先、过滤 link-local、原子替换）
 *   - 写入 /root/.dsh/AGENTS.md 运行环境说明（proot 下如何选择沙箱权限、文件存储位置、国内 npm/pnpm 镜像）
 *   - 首次解压前检查剩余空间；写 /root/.npmrc 国内镜像；创建 /root/workspace 与 /root/手机存储 快捷方式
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
    private static final String POLICY_COMPAT_DIR =
            "usr/local/lib/node_modules/@deepseek-ai/dsh/node_modules/dsha-destructive-policy";
    // v5：DSH 0.2.2-rc.5 + Node v24.22.1（与桌面端内核同步）的内置旧版标记；
    // 新架构把内核拆到 runtimes/<id>/ 下，该标记仅用于识别旧版安装并兼容旧用户平滑升级。
    private static final String READY_MARKER = ".kkgo-engine-v5";
    private static final String ROOTFS_MARKER = ".kkgo-rootfs-v5";
    private static final String AGENTS_MARKER = "<!-- kkgo-mobile:managed -->";
    private static final String NPM_MIRROR = "https://registry.npmmirror.com/";
    private static final int DEFAULT_PORT = 18632;
    private static final int STARTUP_TIMEOUT_MS = 240_000;
    private static final long MIN_FREE_BYTES = 2L * 1024L * 1024L * 1024L;
    private static final long LOG_ROTATE_BYTES = 2L * 1024L * 1024L;
    private static final Pattern TOKEN_URL = Pattern.compile(
            "https?://[A-Za-z0-9.\\-]+:(\\d+)/?\\?token=[A-Za-z0-9._~%\\-]+");
    private static final Pattern PROOT_TMP_DIR = Pattern.compile("^proot-([1-9][0-9]*)-[A-Za-z0-9]{6}$");
    private static final int LOG_LIMIT = 64 * 1024;

    private static LocalEngine instance;

    private final Context ctx;
    private final File linuxDir;
    private final File rootfsDir;
    private final File libDir;
    private final File tmpDir;
    private final File marker;
    private final File rootfsMarker;
    private final File logFile;
    private final RuntimeStore runtimeStore;
    private final Object lock = new Object();
    private final StringBuilder tail = new StringBuilder();
    private volatile String lastPhaseText = "";
    private volatile boolean lastPhaseIndeterminate = true;
    private volatile int lastPhasePercent = 0;
    private volatile String installingKernelId = "";

    private Process process;
    private int port = DEFAULT_PORT;
    private String readyUrl = "";
    private String lanUrl = "";
    private boolean lanShareActive = false;
    private String lanBindHost = "";
    private boolean starting = false;
    private boolean stopping = false;
    private Listener listener;
    private Thread startThread;
    private ConnectivityManager.NetworkCallback networkCallback;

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
        this.rootfsMarker = new File(linuxDir, ROOTFS_MARKER);
        this.runtimeStore = new RuntimeStore(ctx);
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

    /** 当前安装包是否内置了完整运行时（离线版 APK，首装无需联网下载）。 */
    boolean isOfflineBundle() {
        return runtimeStore.hasOfflineBundle();
    }

    /** 基础系统是否已装好：旧版 v5 内置安装或新版独立 rootfs 安装均可。 */
    boolean isRootfsReady() {
        boolean base = new File(rootfsDir, "usr/bin/python3.12").isFile()
                && new File(rootfsDir, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs").isFile();
        if (!base) return false;
        if (rootfsMarker.isFile()) return true;
        // 2.8.0 及以前：DSH/Node 直接解压在 rootfs 里
        return marker.isFile()
                && new File(rootfsDir, "usr/local/bin/node").exists()
                && new File(rootfsDir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js").isFile();
    }

    boolean isLegacyEmbeddedRuntime() {
        return runtimeStore.hasLegacyEmbedded(rootfsDir, marker);
    }

    /** 当前生效的内核目录；返回 null 表示使用旧版内置在 rootfs 里的内核。 */
    File getActiveRuntimeDir() {
        String id = resolveActiveRuntimeId();
        if (id.isEmpty() || RuntimeStore.EMBEDDED_ID.equals(id)) return null;
        return runtimeStore.runtimeDir(id);
    }

    private String resolveActiveRuntimeId() {
        String active = runtimeStore.getActiveId();
        if (!active.isEmpty() && RuntimeStore.EMBEDDED_ID.equals(active)) {
            if (isLegacyEmbeddedRuntime()) return active;
        } else if (!active.isEmpty() && runtimeStore.isRuntimeReady(active)) {
            return active;
        }
        String prev = runtimeStore.getPreviousId();
        if (!prev.isEmpty() && !RuntimeStore.EMBEDDED_ID.equals(prev) && runtimeStore.isRuntimeReady(prev)) {
            return prev;
        }
        if (isLegacyEmbeddedRuntime()) return RuntimeStore.EMBEDDED_ID;
        File[] kids = runtimeStore.getRuntimesDir().listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.isDirectory() && !k.getName().endsWith(".staging") && runtimeStore.isRuntimeReady(k.getName())) {
                    return k.getName();
                }
            }
        }
        return "";
    }

    boolean isRuntimeUsable() {
        String id = resolveActiveRuntimeId();
        if (id.isEmpty()) return false;
        File dir = RuntimeStore.EMBEDDED_ID.equals(id) ? rootfsDir : runtimeStore.runtimeDir(id);
        return new File(dir, "usr/local/bin/node").exists()
                && new File(dir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js").isFile()
                && new File(dir, POLICY_COMPAT_DIR + "/index.js").isFile();
    }

    boolean isExtracted() {
        return isRootfsReady() && isRuntimeUsable();
    }

    RuntimeStore getRuntimeStore() {
        return runtimeStore;
    }

    List<RuntimeStore.Installed> listInstalledKernels() {
        return runtimeStore.listInstalled(rootfsDir, marker);
    }

    String getActiveRuntimeId() {
        return resolveActiveRuntimeId();
    }

    String getInstallingKernelId() {
        return installingKernelId == null ? "" : installingKernelId;
    }

    String getCurrentPhaseText() {
        return lastPhaseText == null ? "" : lastPhaseText;
    }

    boolean getCurrentPhaseIndeterminate() {
        return lastPhaseIndeterminate;
    }

    int getCurrentPhasePercent() {
        return lastPhasePercent;
    }

    synchronized boolean isRunning() {
        return process != null && isAlive(process);
    }

    synchronized boolean isBusy() {
        return starting || isRunning();
    }

    synchronized String getReadyUrl() {
        return readyUrl == null ? "" : readyUrl;
    }

    static final String PREF_LAN_SHARE = "lan_share_enabled";

    /** 是否允许同一局域网内的电脑/平板浏览器访问手机上的 DSH（默认关闭，仅绑定 127.0.0.1）。 */
    boolean isLanShareEnabled() {
        try {
            return ctx.getSharedPreferences("kkgo_mobile", Context.MODE_PRIVATE)
                    .getBoolean(PREF_LAN_SHARE, false);
        } catch (Exception e) {
            return false;
        }
    }

    /** 本次启动若开启了局域网共享，返回 http://<手机局域网IP>:<端口>/?token=…；否则返回空串。 */
    synchronized String getLanUrl() {
        return lanUrl == null ? "" : lanUrl;
    }

    /**
     * 查找当前手机可用于局域网共享的 IPv4 地址。
     * 只接受 Wi-Fi / 热点 / 以太网 / USB 共享等局域网网卡，不返回蜂窝数据或回环地址
     * （DSH 只允许绑定一个具体网卡地址，绑定蜂窝 IP 对同 Wi-Fi 设备没有意义）。
     */
    static String findLanIpv4() {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            if (nis == null) return null;
            while (nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.ROOT);
                boolean lanNic = name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")
                        || name.startsWith("eth") || name.startsWith("rndis") || name.startsWith("usb")
                        || name.startsWith("p2p") || name.startsWith("en");
                if (!lanNic) continue;
                List<InterfaceAddress> addrs = ni.getInterfaceAddresses();
                if (addrs == null) continue;
                for (InterfaceAddress ia : addrs) {
                    if (ia == null) continue;
                    InetAddress a = ia.getAddress();
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress()) continue;
                    String ip = a.getHostAddress();
                    if (ip != null && !ip.isEmpty()) return ip;
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 把 DSH 输出的任意主机地址改写为指定 host（令牌、路径与查询参数原样保留）。 */
    private static String normalizeUrlWithHost(String raw, String host, String portText) {
        int schemeEnd = raw.indexOf("://");
        int pathStart = schemeEnd >= 0 ? raw.indexOf('/', schemeEnd + 3) : -1;
        int q = raw.indexOf('?');
        String path = "/";
        if (pathStart >= 0) {
            int end = (q > pathStart) ? q : raw.length();
            path = raw.substring(pathStart, end);
            if (path.isEmpty()) path = "/";
        }
        String query = q >= 0 ? raw.substring(q) : "";
        return "http://" + host + ":" + portText + path + query;
    }

    /** 无论 DSH 打印 0.0.0.0、localhost、127.0.0.1 还是局域网 IP，都归一成手机内可用的 127.0.0.1 地址。 */
    private static String normalizeLocalUrl(String raw, String portText) {
        return normalizeUrlWithHost(raw, "127.0.0.1", portText);
    }

    /** 当前/首选端口（引擎未启动时返回默认端口，界面显示为“自动分配”更准确，由调用方按运行状态判断）。 */
    synchronized int getPort() {
        return port;
    }

    synchronized boolean isStarting() {
        return starting;
    }

    File getLinuxDir() {
        return linuxDir;
    }

    File getRootfsDir() {
        return rootfsDir;
    }

    File getWorkspaceDir() {
        return new File(rootfsDir, "root/workspace");
    }

    File getDocumentsDir() {
        return new File(rootfsDir, "root/Documents");
    }

    File getLogFile() {
        return logFile;
    }

    File getSharedStorageDir() {
        return resolveStorage().host;
    }

    boolean hasFullStorageAccess() {
        return resolveStorage().fullAccess;
    }

    /** 从包内 package.json 读取版本号（运行时文件可能尚未解压，读不到时返回 null）。 */
    private static String readPackageVersion(File pkgJson) {
        try {
            if (pkgJson == null || !pkgJson.isFile()) return null;
            String txt = readTextLimited(pkgJson, 64 * 1024);
            if (txt == null) return null;
            Matcher m = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(txt);
            if (m.find()) return m.group(1);
        } catch (Exception ignored) {
        }
        return null;
    }

    String getDshVersion() {
        File rt = getActiveRuntimeDir();
        String v = readPackageVersion(new File(rt == null ? rootfsDir : rt,
                "usr/local/lib/node_modules/@deepseek-ai/dsh/package.json"));
        return v == null ? KERNEL_FALLBACK : v;
    }

    String getNodeVersion() {
        File rt = getActiveRuntimeDir();
        if (rt != null) {
            try {
                JSONObject meta = new JSONObject(runtimeStore.readRuntimeMeta(rt));
                String v = meta.optString("nodeVersion", "");
                if (!v.isEmpty()) return v;
            } catch (Exception ignored) {
            }
        }
        return NODE_VERSION;
    }

    String getPnpmVersion() {
        String v = readPackageVersion(new File(rootfsDir, "usr/local/lib/dsha-pnpm/package.json"));
        if (v == null) {
            v = readPackageVersion(new File(rootfsDir, "usr/local/lib/dsha-pnpm/dist/package.json"));
        }
        return v == null ? "内置离线版" : v;
    }

    String getPythonVersion() {
        File markerPy = new File(rootfsDir, "root/.kkgo-python-version");
        try {
            if (markerPy.isFile()) {
                String t = readTextLimited(markerPy, 128);
                if (t != null && t.contains("3.12")) return "3.12";
            }
        } catch (Exception ignored) {
        }
        return "3.12";
    }

    static final String NODE_VERSION = "v24.22.1";
    static final String KERNEL_FALLBACK = "0.2.2-rc.5";

    /** 统计目录占用（递归；跳过符号链接避免死循环）。可能耗时，请在工作线程调用。 */
    static long treeSize(File f) {
        if (f == null) return 0;
        try {
            if (isSymlink(f)) return 0;
            if (f.isFile()) return f.length();
            if (!f.isDirectory()) return 0;
            File[] children = f.listFiles();
            if (children == null) return 0;
            long total = 0;
            for (File c : children) total += treeSize(c);
            return total;
        } catch (Exception e) {
            return 0;
        }
    }

    long getRuntimeBytes() {
        return treeSize(linuxDir);
    }

    // ------------------------------------------------------------------
    // 启动诊断（借鉴 DSHA：故障时自动留档，便于定位“哪一步失败”，并脱敏 token）
    // ------------------------------------------------------------------

    File getDiagDir() {
        return new File(ctx.getFilesDir(), "diag");
    }

    static String redactSecrets(String s) {
        if (s == null) return "";
        String out = s.replaceAll("(?i)token=[A-Za-z0-9._~%\\-]+", "token=***");
        out = out.replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***");
        out = out.replaceAll("(?i)(bearer\\s+)[A-Za-z0-9._~+\\-/=]{8,}", "$1***");
        return out;
    }

    /** 将一次失败/异常退出写入 files/diag/startup-*.txt，只保留最近 5 份。 */
    void saveDiagnostic(String reason, int exitCode) {
        try {
            File dir = getDiagDir();
            if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) return;
            String ts = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
            File out = new File(dir, "startup-" + ts + ".txt");
            String version = "?";
            try {
                version = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            } catch (Exception ignored) {
            }
            StringBuilder sb = new StringBuilder();
            sb.append("KK Go 手机版启动诊断\n");
            sb.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
            sb.append("app_version=").append(version).append('\n');
            sb.append("reason=").append(redactSecrets(reason)).append('\n');
            sb.append("exit_code=").append(exitCode).append('\n');
            sb.append("port=").append(port).append('\n');
            sb.append("lan_share=").append(isLanShareEnabled()).append('\n');
            sb.append("full_storage_access=").append(hasFullStorageAccess()).append('\n');
            sb.append("runtime_installed=").append(isExtracted()).append('\n');
            sb.append("rootfs=").append(rootfsDir.getAbsolutePath()).append('\n');
            sb.append("---- log tail ----\n");
            String tail = redactSecrets(tailText());
            if (tail.length() > 6000) tail = tail.substring(tail.length() - 6000);
            sb.append(tail).append('\n');
            writeText(out, sb.toString());
            pruneDiagnostics(dir, 5);
        } catch (Throwable ignored) {
        }
    }

    private static void pruneDiagnostics(File dir, int keep) {
        File[] files = dir.listFiles((d, name) -> name.startsWith("startup-") && name.endsWith(".txt"));
        if (files == null || files.length <= keep) return;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (int i = keep; i < files.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    // ------------------------------------------------------------------
    // 快捷终端：在同一个 proot 运行时中执行非交互命令（借鉴 DSHA 终端能力）
    // ------------------------------------------------------------------

    /**
     * 在当前手机的 KK Go Ubuntu 运行时内执行一条非交互命令（bash -lc），返回合并后的输出与退出码。
     * 注意：会阻塞当前线程，调用方必须放在后台线程；超时后强制结束进程。
     */
    String execGuestCommand(String command, int timeoutSec) throws IOException {
        if (command == null || command.trim().isEmpty()) return "";
        if (!isExtracted()) throw new IOException("本机运行时尚未安装，请先启动一次本机引擎");
        if (isStarting()) throw new IOException("本机引擎正在启动或安装，请稍后再试");
        int timeout = Math.max(3, Math.min(timeoutSec, 90));
        File nativeDir = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libproot.so");
        if (nativeDir == null) nativeDir = new File(ctx.getApplicationInfo().nativeLibraryDir);
        File proot = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libproot.so");
        File loader = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libprootloader.so");
        if (proot == null || loader == null) throw new IOException("proot 可执行文件缺失");
        nativeDir = proot.getParentFile();
        File loader32 = new File(nativeDir, "libprootloader32.so");
        StorageInfo storage = resolveStorage();
        String rootfs = canonical(rootfsDir);
        String ca = "/usr/local/share/kkgo/ca-certificates.crt";
        String full = "export HOME=/root; export PATH=/root/dsh-bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; "
                + "export TMPDIR=/tmp; export TMP=/tmp; export TEMP=/tmp; export TERM=xterm-256color; "
                + "export LANG=C.UTF-8; export LC_ALL=C.UTF-8; export DSH_HOME=/root/.dsh; export NO_COLOR=1; "
                + "export NODE_OPTIONS=--dns-result-order=ipv4first; "
                + "export npm_config_registry=" + NPM_MIRROR + "; export pnpm_config_registry=" + NPM_MIRROR + "; "
                + "export SSL_CERT_FILE=" + ca + "; export NODE_EXTRA_CA_CERTS=" + ca + "; export CURL_CA_BUNDLE=" + ca + "; "
                + "cd /root/workspace 2>/dev/null || cd /root; "
                + command;

        List<String> argv = new ArrayList<>();
        argv.add(proot.getAbsolutePath());
        argv.add("-L");
        argv.add("--kill-on-exit");
        argv.add("--link2symlink");
        argv.add("--sysvipc");
        argv.add("-0");
        argv.add("--rootfs=" + rootfs);
        argv.add("--cwd=/root");
        addBind(argv, rootfs, rootfs);
        addRuntimeBinds(argv);
        addBind(argv, "/dev", "/dev");
        if (new File("/dev/urandom").exists()) addBind(argv, "/dev/urandom", "/dev/random");
        addBind(argv, "/proc", "/proc");
        addBind(argv, "/sys", "/sys");
        if (new File("/system").exists()) addBind(argv, "/system", "/system");
        if (new File("/apex").exists()) addBind(argv, "/apex", "/apex");
        addBind(argv, "/proc/self/fd", "/dev/fd");
        File empty = new File(rootfsDir, "var/lib/kkgo/empty");
        if (!empty.isDirectory()) empty.mkdirs();
        addBind(argv, canonical(empty), "/sys/fs/selinux");
        File shm = new File(rootfsDir, "var/lib/kkgo/shm");
        if (!shm.isDirectory()) shm.mkdirs();
        addBind(argv, canonical(shm), "/dev/shm");
        if (storage.host != null) {
            addBind(argv, canonical(storage.host), "/sdcard");
            if (storage.fullAccess && new File("/storage").exists()) addBind(argv, "/storage", "/storage");
        }
        argv.add("/bin/bash");
        argv.add("-lc");
        argv.add(full);

        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.directory(linuxDir);
        pb.redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.clear();
        String androidRoot = System.getenv("ANDROID_ROOT");
        if (androidRoot == null || androidRoot.isEmpty()) androidRoot = "/system";
        String androidData = System.getenv("ANDROID_DATA");
        if (androidData == null || androidData.isEmpty()) androidData = "/data";
        File l2sDir = new File(rootfsDir, "root/.l2s");
        if (!l2sDir.isDirectory()) l2sDir.mkdirs();
        env.put("PATH", "/system/bin:/system/xbin");
        env.put("ANDROID_ROOT", androidRoot);
        env.put("ANDROID_DATA", androidData);
        env.put("HOME", ctx.getFilesDir().getAbsolutePath());
        env.put("TMPDIR", tmpDir.getAbsolutePath());
        env.put("PROOT_TMP_DIR", tmpDir.getAbsolutePath());
        env.put("PROOT_L2S_DIR", l2sDir.getAbsolutePath());
        env.put("PROOT_LOADER", loader.getAbsolutePath());
        if (loader32.isFile()) env.put("PROOT_LOADER_32", loader32.getAbsolutePath());
        env.put("LD_LIBRARY_PATH", libDir.getAbsolutePath() + ":" + nativeDir.getAbsolutePath());

        Process p = pb.start();
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        final int maxOut = 128 * 1024;
        final boolean[] truncated = {false};
        Thread reader = new Thread(() -> {
            byte[] b = new byte[4096];
            int n;
            try (InputStream in = p.getInputStream()) {
                while ((n = in.read(b)) > 0) {
                    synchronized (buf) {
                        int room = maxOut - buf.size();
                        if (room > 0) buf.write(b, 0, Math.min(n, room));
                        if (n > room) truncated[0] = true;
                    }
                }
            } catch (Exception ignored) {
            }
        }, "kkgo-term-reader");
        reader.setDaemon(true);
        reader.start();
        boolean finished;
        try {
            finished = p.waitFor(timeout, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            p.destroyForcibly();
            throw new IOException("命令被中断");
        }
        try {
            if (!finished) {
                p.destroyForcibly();
                try {
                    p.waitFor(800, TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }
            }
            reader.join(1500);
        } catch (InterruptedException ignored) {
        }
        String out;
        synchronized (buf) {
            out = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
        out = out.replace("\r\n", "\n").trim();
        if (truncated[0]) out = out + "\n…（输出过长，已截断）";
        if (!finished) return (out.isEmpty() ? "" : out + "\n") + "[超时 " + timeout + " 秒，已终止进程]";
        return (out.isEmpty() ? "(无输出)" : out) + "\n[退出码 " + p.exitValue() + "]";
    }

    /** 运行时健康自检：逐项检查关键二进制、兼容模块与目录，返回可直接展示的文本报告。 */
    String healthCheck() {
        StringBuilder sb = new StringBuilder();
        int ok = 0, warn = 0;
        File rtDir = getActiveRuntimeDir();
        File rtRoot = rtDir == null ? rootfsDir : rtDir;
        File[] checks = new File[]{
                rtDir == null ? marker : new File(rtDir, ".kkgo-runtime-ready"),
                new File(rtRoot, "usr/local/bin/node"),
                new File(rtRoot, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js"),
                new File(rtRoot, POLICY_COMPAT_DIR + "/index.js"),
                new File(rootfsDir, "usr/bin/python3.12"),
                new File(rootfsDir, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs"),
                new File(rootfsDir, "root/dsh-bin/pnpm"),
                new File(rootfsDir, "usr/local/share/kkgo/register-builtin-plugins.py"),
                new File(rootfsDir, "usr/local/share/kkgo/builtin-plugins.json"),
                new File(rootfsDir, "root/workspace"),
                new File(rootfsDir, "tmp")
        };
        String[] names = new String[]{
                rtDir == null ? "内置内核就绪标记 (.kkgo-engine-v5)" : "独立内核就绪标记 (" + rtDir.getName() + ")",
                "Node.js 运行时 (" + getNodeVersion() + ")",
                "DSH 内核入口 lib/bin.js",
                "dsha-destructive-policy 兼容模块",
                "Python 3.12 可执行文件",
                "pnpm 包管理器",
                "pnpm 启动器 (/root/dsh-bin/pnpm)",
                "内置插件注册脚本",
                "内置插件配置 builtin-plugins.json",
                "工作区目录 (/root/workspace)",
                "临时目录 (/tmp)"
        };
        for (int i = 0; i < checks.length; i++) {
            boolean exists = checks[i].exists();
            if (exists) {
                ok++;
                sb.append("通过  ").append(names[i]).append("\n");
            } else {
                warn++;
                sb.append("缺失  ").append(names[i]).append("\n");
            }
        }
        File py3 = new File(rootfsDir, "usr/bin/python3");
        if (py3.exists()) {
            ok++;
            sb.append("通过  python3 入口\n");
        } else {
            warn++;
            sb.append("缺失  python3 入口（首次启动会自动补建）\n");
        }
        sb.append("\n内核版本：DSH ").append(getDshVersion()).append(" · Node ").append(getNodeVersion())
                .append(" · Python ").append(getPythonVersion()).append("\n");
        sb.append("内核位置：").append(rtDir == null ? "随基础系统内置（旧版）" : rtDir.getName()).append("\n");
        sb.append("引擎状态：").append(isRunning() ? ("运行中，端口 " + port) : (isExtracted() ? "已安装，未运行" : "尚未安装"));
        sb.insert(0, "检查结果：通过 " + ok + " 项" + (warn > 0 ? ("，异常 " + warn + " 项") : "") + "\n\n");
        return sb.toString();
    }

    /** 清理临时目录中残留的 proot 临时文件、DSH spill 临时文件，返回释放的字节数。 */
    long cleanupTemp() {
        long freed = 0;
        File[] dirs = new File[]{tmpDir, new File(rootfsDir, "tmp"), new File(rootfsDir, "var/tmp")};
        for (File dir : dirs) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] children = dir.listFiles();
            if (children == null) continue;
            for (File c : children) {
                long sz = treeSize(c);
                if (deleteTree(c)) freed += sz;
            }
        }
        return freed;
    }

    /** 运行时自修复（仅重装轻量组件，不删除 rootfs、不丢工作区）：原生库、CA 证书、辅助脚本、目录与权限。 */
    void repairLightweight() throws IOException {
        if (isRunning()) throw new IOException("请先停止本机引擎再修复运行时");
        ensureDirs();
        prepareNativeLibs();
        installCaCertificates();
        installGuestHelpers();
        ensureGuestDirs();
        log("已执行运行时轻量自修复（原生库 / 证书 / 辅助脚本 / 目录权限）");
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

    /** 首次准备 + 启动；可重复调用。已在运行时直接回调 onReady；正在启动时只替换监听器，不会重复拉起第二个引擎。 */
    void start(Listener l) {
        boolean readyNow = false;
        String urlNow = "";
        synchronized (this) {
            synchronized (lock) {
                listener = l;
            }
            if (isRunning()) {
                if (!readyUrl.isEmpty()) {
                    readyNow = true;
                    urlNow = readyUrl;
                } else {
                    // 引擎已经拉起、正在等待 DSH 输出访问地址；输出线程会把 onReady 发给新监听器
                    return;
                }
            } else if (starting) {
                return;
            } else {
                starting = true;
            }
        }
        if (readyNow) {
            postReady(urlNow);
            return;
        }
        startThread = new Thread(this::runStartFlow, "kkgo-local-engine");
        startThread.start();
    }

    /** 停止本机引擎。proot 会忽略 SIGTERM，必须先结束 guest 内的 node，再收尾 proot，避免留下孤儿 node 占用端口。 */
    void stop() {
        Process p;
        synchronized (this) {
            stopping = true;
            p = process;
            process = null;
            readyUrl = "";
            lanUrl = "";
            lanShareActive = false;
            lanBindHost = "";
            starting = false;
        }
        killGuestPidFromFile("停止引擎");
        unregisterNetworkCallback();
        if (p != null) {
            try {
                // proot 忽略 SIGTERM；先给 proot 发 SIGQUIT 让它清理 tracee 并退出（参考 dsh-Go），
                // 900ms 后仍未退出再 SIGKILL 兜底。
                boolean sentQuit = false;
                try {
                    int prootPid = (int) p.pid();
                    android.os.Process.sendSignal(prootPid, 3); // SIGQUIT
                    sentQuit = true;
                } catch (Exception ignored) {
                }
                if (!sentQuit) {
                    try {
                        p.destroy();
                    } catch (Exception ignored) {
                    }
                }
                final Process fp = p;
                Thread killer = new Thread(() -> {
                    try {
                        Thread.sleep(900);
                        if (isAlive(fp)) fp.destroyForcibly();
                    } catch (InterruptedException ignored) {
                    }
                });
                killer.setDaemon(true);
                killer.start();
            } catch (Exception ignored) {
            }
        }
        try {
            LocalEngineService.onEngineStoppedFromEngine();
        } catch (Throwable ignored) {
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
                // 首次安装优先用内置清单立即开跑，避免离线/慢网时在远端清单探测上干等几十秒
                RuntimeStore.Manifest manifest = runtimeStore.loadBakedManifest();
                if (manifest == null || (manifest.rootfs == null && manifest.kernels.isEmpty())) {
                    manifest = runtimeStore.fetchManifest();
                }
                if (manifest == null) {
                    throw new IOException("无法获取运行时清单（runtime-bundle.json），请重新安装最新 APK 后重试");
                }
                if (!isRootfsReady()) {
                    ensureRootfsInstalled(manifest);
                }
                if (!isRuntimeUsable()) {
                    if (manifest.kernels.isEmpty()) {
                        throw new IOException("运行时清单里没有可用的 DSH 内核，请稍后重试或检查更新源");
                    }
                    installRuntimeComponent(manifest.kernels.get(0), this::emitInstallPhase);
                }
            } else {
                // 旧版 2.8.0 用户：首次以新 APK 启动时把生效指针明确落到 embedded，保证后续内核更新可回退
                String active = runtimeStore.getActiveId();
                if (active.isEmpty() && isLegacyEmbeddedRuntime()) {
                    runtimeStore.setActiveId(RuntimeStore.EMBEDDED_ID, "");
                }
            }
            emitPhase("正在准备手机存储与网络配置…", true, 0);
            prepareNativeLibs();
            installCaCertificates();
            installGuestHelpers();
            ensureGuestDirs();
            launchGuest();
        } catch (Throwable t) {
            log("启动流程异常（完整堆栈）：\n" + android.util.Log.getStackTraceString(t));
            saveDiagnostic("启动流程异常：" + describeError(t), -1);
            emitError("本机引擎启动失败：" + describeError(t));
            stop();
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

    /** 首次/更新下载与解压前检查可用空间；RuntimeStore 下载完成后也会按剩余步骤检查。 */
    private void checkFreeSpace(long minBytes, String why) throws IOException {
        try {
            StatFs stat = new StatFs(ctx.getFilesDir().getAbsolutePath());
            long free = stat.getAvailableBytes();
            if (free < minBytes) {
                long freeMb = free / (1024L * 1024L);
                long needMb = minBytes / (1024L * 1024L);
                throw new IOException("手机可用存储空间不足：" + why + "至少需要约 " + needMb + " MB 可用空间，当前可用约 "
                        + freeMb + " MB。请清理手机存储后重试（已下载/已解压进度会保留）。");
            }
            log("存储空间检查通过：可用 " + (free / (1024L * 1024L)) + " MB（" + why + "）");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log("读取存储空间失败（忽略检查）: " + e.getMessage());
        }
    }

    /** 下载回调 → 统一的阶段进度文案（百分比 + MB）。 */
    private void emitDownloadProgress(String what, long done, long total) {
        int pct = total > 0 ? (int) Math.min(100, done * 100L / total) : 0;
        String text = "正在下载" + what + "… " + pct + "%（" + mb(done) + " / " + mb(total) + " MB，支持断点续传）";
        emitPhase(text, false, pct);
    }

    private void emitInstallPhase(String text, boolean indeterminate, int percent) {
        emitPhase(text, indeterminate, percent);
    }

    /** 准备 staging 目录：同一份资产（key 相同）再次进入时保留并续解，否则清空重来。 */
    private File prepareStaging(File staging, String archiveKey) throws IOException {
        File keyFile = new File(staging, ".kkgo-staging-key");
        boolean reuse = false;
        if (staging.isDirectory() && keyFile.isFile()) {
            try {
                String existing = new String(java.nio.file.Files.readAllBytes(keyFile.toPath()), StandardCharsets.UTF_8).trim();
                reuse = existing.equals(archiveKey);
            } catch (Exception ignored) {
            }
        }
        if (!reuse && staging.exists()) {
            log("清理旧的未完成暂存目录：" + staging);
            deleteTree(staging);
        }
        if (!staging.isDirectory() && !staging.mkdirs() && !staging.isDirectory()) {
            throw new IOException("无法创建暂存目录：" + staging);
        }
        writeText(keyFile, archiveKey);
        return staging;
    }

    /** 安装基础系统（独立下载的 rootfs，不再打进 APK）；仅装一次，支持中断后续解。 */
    private void ensureRootfsInstalled(RuntimeStore.Manifest manifest) throws IOException {
        if (isRootfsReady()) return;
        RuntimeStore.Component rootfs = manifest.rootfs;
        if (rootfs == null || !rootfs.isValid()) {
            throw new IOException("当前安装包与运行时清单不匹配（缺少基础系统 rootfs 信息），请下载最新安装包");
        }
        checkFreeSpace(2L * 1024L * 1024L * 1024L + rootfs.size, "首次下载并解压基础系统");
        final boolean rootfsBundled = runtimeStore.isBundled(rootfs);
        final long[] lastBytes = {0};
        final int[] lastFiles = {0};
        File payload = runtimeStore.ensurePayload(rootfs, (done, total, text) -> {
            if (rootfsBundled) {
                int pct = total > 0 ? (int) Math.min(100, done * 100L / total) : 0;
                emitPhase("正在从安装包释放系统基础环境（无需联网）… " + pct + "%（" + mb(done) + " / " + mb(total) + " MB）", false, pct);
            } else {
                emitDownloadProgress("系统基础环境（" + mb(total) + " MB）", done, total);
            }
        });
        File staging = new File(linuxDir, "ubuntu-staging");
        prepareStaging(staging, "rootfs-" + rootfs.sha256);
        File oldRoot = rootfsDir;
        if (oldRoot.exists() || isSymlink(oldRoot)) {
            log("清理未完成/失效的旧基础系统：" + oldRoot);
            deleteTree(oldRoot);
        }
        emitPhase("正在解压系统基础环境…", false, 0);
        log("开始解压基础系统 " + payload + " → " + staging + "（可断点续解）");
        TarGzExtractor.Warn warn = msg -> log("[解包提示] " + msg);
        final String label = "系统基础环境";
        TarGzExtractor.Progress cb = new TarGzExtractor.Progress() {
            @Override
            public void onProgress(String phase, long bytes, int files) {
                lastBytes[0] = bytes;
                lastFiles[0] = files;
            }

            @Override
            public void onCompressed(long done, long total, int files, String entry) {
                int pct = total > 0 ? (int) Math.min(100, done * 100L / total) : 0;
                emitPhase("正在解压" + label + "… " + pct + "% · 已写入 " + mb(lastBytes[0]) + " MB / "
                        + (files > 0 ? files : lastFiles[0]) + " 项", false, pct);
            }
        };
        int e1;
        try {
            e1 = TarGzExtractor.extractGzFile(payload, staging, "rootfs-" + rootfs.sha256.substring(0, 12),
                    label, label, cb, warn);
        } catch (IOException e) {
            log("基础系统解压中断（保留暂存目录供续解）: " + describeError(e));
            throw new IOException("基础系统解压中断：" + describeError(e) + "。进度已保留，重新启动/点击重试会从断点继续。", e);
        }
        log("解压基础系统完成，警告条目=" + e1);
        emitPhase("正在安装内置 Python 与 pnpm 工具链…", true, 0);
        int e3 = installBundledPython(staging);
        int e4 = installBundledPnpm(staging);
        log("安装 Python 警告条目=" + e3 + "，安装 pnpm 警告条目=" + e4);
        File py = new File(staging, "usr/bin/python3.12");
        File pnpm = new File(staging, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs");
        if (!py.isFile() || !pnpm.isFile()) {
            throw new IOException("基础系统校验失败（python=" + py.isFile() + ", pnpm=" + pnpm.isFile() + "）");
        }
        if (oldRoot.exists() || isSymlink(oldRoot)) deleteTree(oldRoot);
        if (oldRoot.exists()) throw new IOException("无法移除旧基础系统目录：" + oldRoot);
        if (!staging.renameTo(oldRoot)) {
            throw new IOException("无法启用解压好的基础系统（rename " + staging + " → " + oldRoot + " 失败）");
        }
        try {
            writeText(rootfsMarker, "5\n");
        } catch (IOException e) {
            // 标记写失败则回退，避免留下“未就绪”的 rootfs 占空间
            throw new IOException("写入基础系统就绪标记失败：" + e.getMessage(), e);
        }
        // 清掉 staging 留下的日志/密钥文件
        File[] leftovers = oldRoot.listFiles();
        if (leftovers != null) {
            for (File f : leftovers) {
                if (f.getName().startsWith(".kkgo-journal-") || f.getName().startsWith(".kkgo-progress-")
                        || ".kkgo-staging-key".equals(f.getName())) {
                    f.delete();
                }
            }
        }
        runtimeStore.discardPayload(rootfs);
        log("基础系统安装完成：" + oldRoot + "（已清理安装包释放空间）");
    }

    /**
     * 安装/升级独立内核：从已校验的 tar.gz 解压到 runtimes/<id>.staging（支持断点续解），
     * 校验 node/dsh/policy 后原子切换为 runtimes/<id> 并写入 active 指针。
     * 旧版 embedded 或上一版内核保留用于一键回退。
     */
    private void installRuntimeComponent(RuntimeStore.Component k, PhaseCallback cb) throws IOException {
        if (k == null || !k.isValid()) throw new IOException("内核清单信息不完整");
        String id = RuntimeStore.safeId(k.id);
        if (runtimeStore.isRuntimeReady(id) && (new File(runtimeStore.runtimeDir(id), POLICY_COMPAT_DIR + "/index.js").isFile()
                || isLegacyEmbeddedRuntime())) {
            String old = resolveActiveRuntimeId();
            if (old.isEmpty() && isLegacyEmbeddedRuntime()) old = RuntimeStore.EMBEDDED_ID;
            runtimeStore.setActiveId(id, old.equals(id) ? runtimeStore.getPreviousId() : old);
            return;
        }
        installingKernelId = id;
        try {
            final boolean kernelBundled = runtimeStore.isBundled(k);
            checkFreeSpace((kernelBundled ? 1750L : 1300L) * 1024L * 1024L,
                    kernelBundled ? "释放并解压安装包内置 DSH 内核" : "下载并解压 DSH 内核");
            cb.onPhase(kernelBundled ? "正在从安装包释放 DSH 内核…" : "正在检查内核下载…", true, 0);
            File payload = runtimeStore.ensurePayload(k, (done, total, text) -> {
                int pct = total > 0 ? (int) Math.min(100, done * 100L / total) : 0;
                String msg = kernelBundled
                        ? "正在从安装包释放" + (k.name == null || k.name.isEmpty() ? " DSH 内核" : " " + k.name)
                        + "（无需联网）… " + pct + "%（" + mb(done) + " / " + mb(total) + " MB）"
                        : "正在下载" + (k.name == null || k.name.isEmpty() ? " DSH 内核" : " " + k.name)
                        + "… " + pct + "%（" + mb(done) + " / " + mb(total) + " MB）";
                cb.onPhase(msg, false, pct);
                emitPhase(msg, false, pct);
            });
            File staging = runtimeStore.stagingDir(k.id);
            prepareStaging(staging, "runtime-" + k.sha256);
            File finalDir = runtimeStore.runtimeDir(k.id);
            if (finalDir.exists()) deleteTree(finalDir);
            cb.onPhase("正在解压 DSH 内核（支持断点续解）…", false, 0);
            emitPhase("正在解压 DSH 内核…", false, 0);
            log("开始解压内核 " + k.id + " → " + staging);
            final long[] lb = {0};
            final int[] lf = {0};
            final String label = "内核 " + (k.dshVersion.isEmpty() ? k.id : k.dshVersion);
            TarGzExtractor.Progress progress = new TarGzExtractor.Progress() {
                @Override
                public void onProgress(String phase, long bytes, int files) {
                    lb[0] = bytes;
                    lf[0] = files;
                }

                @Override
                public void onCompressed(long done, long total, int files, String entry) {
                    int pct = total > 0 ? (int) Math.min(100, done * 100L / total) : 0;
                    String msg = "正在解压" + label + "… " + pct + "% · 已写入 " + mb(lb[0]) + " MB / "
                            + (files > 0 ? files : lf[0]) + " 项";
                    cb.onPhase(msg, false, pct);
                    emitPhase(msg, false, pct);
                }
            };
            int warnings;
            try {
                warnings = TarGzExtractor.extractGzFile(payload, staging, "runtime-" + k.sha256.substring(0, 12),
                        label, label, progress, msg -> log("[解包提示] " + msg));
            } catch (IOException e) {
                log("内核解压中断（保留暂存目录供续解）: " + describeError(e));
                throw new IOException("内核解压中断：" + describeError(e) + "。进度已保留，重新点击更新/重启 App 会继续。", e);
            }
            installPolicyCompat(staging);
            checkRuntimeStaging(staging);
            File node = new File(staging, "usr/local/bin/node");
            node.setExecutable(true, false);
            String dshVer = k.dshVersion;
            if (dshVer == null || dshVer.isEmpty()) {
                try {
                    String pkg = readTextLimited(new File(staging,
                            "usr/local/lib/node_modules/@deepseek-ai/dsh/package.json"), 65536);
                    dshVer = new org.json.JSONObject(pkg).optString("version", "");
                } catch (Exception ignored) {
                }
            }
            org.json.JSONObject meta = new org.json.JSONObject();
            meta.put("id", id);
            meta.put("name", k.name == null || k.name.isEmpty() ? ("DSH " + dshVer) : k.name);
            meta.put("dshVersion", dshVer == null ? "" : dshVer);
            meta.put("nodeVersion", k.nodeVersion == null || k.nodeVersion.isEmpty() ? NODE_VERSION : k.nodeVersion);
            meta.put("installedAt", RuntimeStore.nowIso());
            meta.put("sha256", k.sha256);
            writeText(new File(staging, ".kkgo-runtime.json"), meta.toString(2));
            writeText(new File(staging, ".kkgo-runtime-ready"), "1\n");
            File stagingKeyFile = new File(staging, ".kkgo-staging-key");
            if (stagingKeyFile.exists()) stagingKeyFile.delete();
            File[] stagedKids = staging.listFiles();
            if (stagedKids != null) {
                for (File f : stagedKids) {
                    if (f.getName().startsWith(".kkgo-journal-") || f.getName().startsWith(".kkgo-progress-")) f.delete();
                }
            }
            if (finalDir.exists()) deleteTree(finalDir);
            if (!staging.renameTo(finalDir)) {
                throw new IOException("无法启用新内核（rename " + staging + " → " + finalDir + " 失败）");
            }
            String old = resolveActiveRuntimeId();
            if (old.isEmpty() && isLegacyEmbeddedRuntime()) old = RuntimeStore.EMBEDDED_ID;
            runtimeStore.setActiveId(id, old.equals(id) ? runtimeStore.getPreviousId() : old);
            runtimeStore.prune(id, runtimeStore.getPreviousId());
            runtimeStore.discardPayload(k);
            log("内核安装完成并切换：" + id + "（dsh=" + dshVer + "，警告条目=" + warnings + "，上一版="
                    + runtimeStore.getPreviousId() + "；已清理内核安装包）");
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(describeError(e), e);
        } finally {
            installingKernelId = "";
        }
    }

    void checkRuntimeStaging(File root) throws IOException {
        File node = new File(root, "usr/local/bin/node");
        File dsh = new File(root, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js");
        File policy = new File(root, POLICY_COMPAT_DIR + "/index.js");
        if (!node.exists() || !dsh.isFile() || !policy.isFile()) {
            throw new IOException("内核校验失败（node=" + node.exists() + ", dsh=" + dsh.isFile()
                    + ", policy=" + policy.isFile() + "）");
        }
    }

    interface PhaseCallback {
        void onPhase(String text, boolean indeterminate, int percent);
    }

    /** 供“内核独立更新”界面调用：安装完成后可直接 switch 并重启引擎（由调用方处理）。 */
    synchronized void installKernelFromUi(RuntimeStore.Component k, PhaseCallback cb) throws IOException {
        if (isRunning()) throw new IOException("请先停止本机引擎再更新内核");
        if (!isRootfsReady()) throw new IOException("基础系统尚未安装完成，无法单独更新内核");
        installRuntimeComponent(k, cb);
    }

    /** 切换/回退内核；返回切换前生效的内核 id。调用方需保证引擎已停止。 */
    synchronized String switchActiveKernel(String id) throws IOException {
        if (isRunning()) throw new IOException("请先停止本机引擎再切换内核");
        if (!isRootfsReady()) throw new IOException("基础系统尚未安装完成");
        String target = RuntimeStore.safeId(id);
        if (RuntimeStore.EMBEDDED_ID.equals(id)) {
            if (!isLegacyEmbeddedRuntime()) throw new IOException("内置旧内核不可用");
            target = RuntimeStore.EMBEDDED_ID;
        } else if (!runtimeStore.isRuntimeReady(target)
                || !new File(runtimeStore.runtimeDir(target), POLICY_COMPAT_DIR + "/index.js").isFile()) {
            throw new IOException("目标内核未安装或不完整：" + id);
        }
        String old = resolveActiveRuntimeId();
        if (old.isEmpty()) old = target;
        runtimeStore.setActiveId(target, old.equals(target) ? runtimeStore.getPreviousId() : old);
        String active = runtimeStore.getActiveId();
        runtimeStore.prune(active, runtimeStore.getPreviousId());
        log("已切换内核：" + target + "（上一版：" + runtimeStore.getPreviousId() + "）");
        return old;
    }

    /** 修复历史遗留的 broken 调用（旧 extractRuntime 已由 rootfs + 独立内核安装取代）。 */

    /**
     * 补全 DSHA 定制版 DSH 运行时缺失的 dsha-destructive-policy 模块（纯 JS，无原生依赖）。
     * 该模块在 DSHA 里负责“破坏性操作二次确认”，并依赖其桌面/桥接 SDK；KK Go 手机端没有该 SDK，
     * 这里提供与官方 DSH 行为一致的轻量兼容实现：审批与沙箱仍由 DSH 自带的 approval / sandbox 流程处理，
     * 避免因为缺包导致 dsh-tools 等核心插件直接导入失败。
     */
    private void installPolicyCompat(File root) throws IOException {
        File dir = new File(root, POLICY_COMPAT_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("无法创建运行时兼容模块目录：" + dir);
        }
        writeText(new File(dir, "package.json"), "{\n"
                + "  \"name\": \"dsha-destructive-policy\",\n"
                + "  \"version\": \"1.0.0-kkgo-compat\",\n"
                + "  \"type\": \"module\",\n"
                + "  \"main\": \"index.js\",\n"
                + "  \"exports\": \"./index.js\",\n"
                + "  \"license\": \"MIT\"\n"
                + "}\n");
        writeText(new File(dir, "index.js"),
                "// KK Go compatibility shim for DSHA's dsha-destructive-policy import.\n"
                + "// The tool approval and sandbox checks remain handled by DSH itself.\n"
                + "export function attachPolicy(runtime, ctx) {}\n"
                + "export function captureExecution(runtime, exec, tool) {}\n"
                + "export async function prepareOperation(runtime, exec) {}\n"
                + "export async function verifyGlobalConsent(exec) {}\n"
                + "export function verifyDispatch(runtime, exec, tool) {}\n"
                + "export function preparedEnvironment(exec) { return {}; }\n"
                + "export function verifyBashRequest(exec, workdir) {}\n"
                + "export async function guardIntent(ctx, exec, target, intent, operation) { return intent; }\n");
        log("已写入运行时兼容模块 dsha-destructive-policy（解决 dsh-tools 等核心插件导入失败）");
    }

    private void checkStagedRuntime(File root) throws IOException {
        File node = new File(root, "usr/local/bin/node");
        File dsh = new File(root, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js");
        File policy = new File(root, POLICY_COMPAT_DIR + "/index.js");
        File py = new File(root, "usr/bin/python3.12");
        File pnpm = new File(root, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs");
        if (!node.isFile() || !dsh.isFile() || !policy.isFile() || !py.isFile() || !pnpm.isFile()) {
            throw new IOException("运行时校验失败（node=" + node.isFile() + ", dsh=" + dsh.isFile()
                    + ", policy=" + policy.isFile()
                    + ", python=" + py.isFile() + ", pnpm=" + pnpm.isFile() + "）");
        }
    }

    /** 参考 dsh-Go 原生安装：安装 Ubuntu glibc Python 3.12 与 SQLite/readline 动态库。 */
    private int installBundledPython(File root) throws IOException {
        File py = new File(root, "usr/bin/python3.12");
        File enc = new File(root, "usr/lib/python3.12/encodings/__init__.py");
        int errors = 0;
        TarGzExtractor.Warn warn = msg -> log("[解包提示] " + msg);
        if (!py.isFile() || py.length() == 0 || !enc.isFile()) {
            errors += TarGzExtractor.extract(ctx, ASSET_PYTHON, root, "Ubuntu Python", (phase, bytes, files) -> {
                emitPhase("正在解压 Ubuntu Python 环境… 已写入 " + mb(bytes) + " MB", true, 0);
            }, warn);
        }
        if (!py.isFile() || !enc.isFile()) {
            throw new IOException("Ubuntu Python 运行环境不完整（python3.12=" + py.isFile()
                    + ", encodings=" + enc.isFile() + "，请确认手机存储充足后重试");
        }
        File sqlite = new File(root, "usr/lib/aarch64-linux-gnu/libsqlite3.so.0");
        File readline = new File(root, "usr/lib/aarch64-linux-gnu/libreadline.so.8");
        if (!sqlite.isFile() || sqlite.length() == 0 || !readline.isFile() || readline.length() == 0) {
            errors += TarGzExtractor.extract(ctx, ASSET_PYTHON_SUPPORT, root, "Python 动态库", null, warn);
        }
        if (!sqlite.isFile() || sqlite.length() == 0 || !readline.isFile() || readline.length() == 0) {
            throw new IOException("Python 动态库不完整（sqlite=" + sqlite.isFile() + ", readline=" + readline.isFile() + "）");
        }
        py.setExecutable(true, false);
        File cmd = new File(root, "usr/bin/python3");
        try {
            deleteTree(cmd);
            Files.createSymbolicLink(cmd.toPath(), Paths.get("python3.12"));
        } catch (Exception e) {
            try {
                copyFile(py, cmd);
                cmd.setExecutable(true, false);
            } catch (Exception e2) {
                log("创建 python3 入口失败（忽略）: " + e2.getMessage());
            }
        }
        try {
            writeText(new File(root, "root/.kkgo-python-version"), "3.12-glibc-arm64\n");
        } catch (IOException ignored) {
        }
        return errors;
    }

    /** 离线安装 pnpm，供 DSH 插件管理与后续插件安装使用；不覆盖用户 npm 全局包。 */
    private int installBundledPnpm(File root) throws IOException {
        int errors = TarGzExtractor.extract(ctx, ASSET_PNPM, root, "pnpm", (phase, bytes, files) -> {
            emitPhase("正在解压内置 pnpm… 已写入 " + mb(bytes) + " MB", true, 0);
        }, msg -> log("[解包提示] " + msg));
        File entry = new File(root, "usr/local/lib/dsha-pnpm/bin/pnpm.cjs");
        File dist = new File(root, "usr/local/lib/dsha-pnpm/dist/pnpm.cjs");
        if (!entry.isFile() || !dist.isFile()) {
            throw new IOException("内置 pnpm 不完整（entry=" + entry.isFile() + ", dist=" + dist.isFile() + "）");
        }
        File wrapper = new File(root, "root/dsh-bin/pnpm");
        try {
            writeText(wrapper, "#!/bin/sh\n"
                    + "export npm_config_package_import_method=\"${npm_config_package_import_method-${NPM_CONFIG_PACKAGE_IMPORT_METHOD-copy}}\"\n"
                    + "export pnpm_config_registry=\"${pnpm_config_registry-" + NPM_MIRROR + "}\"\n"
                    + "export npm_config_registry=\"${npm_config_registry-" + NPM_MIRROR + "}\"\n"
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
        for (String sub : new String[]{".dsh", "Documents", "workspace", ".l2s"}) {
            File d = new File(root, sub);
            if (!d.isDirectory()) d.mkdirs();
        }
        // 离线 rootfs 精简掉了空的 /tmp，而 DSH 的 spill-local 等插件启动时会 mkdtemp('/tmp/dsh-spill-XXXXXX')，
        // 缺目录会直接 ENOENT 导致插件加载失败、内核无法启动。这里显式补齐 /tmp、/var/tmp、/run 并放开权限。
        for (String sub : new String[]{"var/lib/kkgo/empty", "var/lib/kkgo/shm", "dev/shm",
                "storage/emulated/0", "tmp", "var/tmp", "run"}) {
            File d = new File(rootfsDir, sub);
            if (!d.isDirectory()) {
                if (d.exists()) deleteTree(d);
                d.mkdirs();
            }
        }
        for (String sub : new String[]{"tmp", "var/tmp", "run", "var/lib/kkgo/shm"}) {
            File d = new File(rootfsDir, sub);
            d.setReadable(true, false);
            d.setWritable(true, false);
            d.setExecutable(true, false);
        }
    }

    /** 解析手机共享存储宿主路径，以及是否拥有「所有文件访问」权限。 */
    private static final class StorageInfo {
        final File host;
        final boolean fullAccess;

        StorageInfo(File host, boolean fullAccess) {
            this.host = host;
            this.fullAccess = fullAccess;
        }
    }

    private StorageInfo resolveStorage() {
        File publicDir = new File("/storage/emulated/0");
        boolean full = false;
        try {
            full = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
                    && publicDir.isDirectory() && publicDir.canRead();
        } catch (Exception ignored) {
        }
        if (full) return new StorageInfo(publicDir, true);
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            if (!ext.isDirectory()) ext.mkdirs();
            return new StorageInfo(ext, false);
        }
        return new StorageInfo(null, false);
    }

    /** 准备 guest 内的配置文件：npm 国内镜像、AGENTS.md 运行说明、/root/手机存储 快捷方式。 */
    private void prepareGuestConfig(StorageInfo storage) {
        try {
            File npmrc = new File(rootfsDir, "root/.npmrc");
            if (!npmrc.isFile()) {
                writeText(npmrc, "registry=" + NPM_MIRROR + "\n");
                log("已创建默认 /root/.npmrc（国内镜像）");
            }
            writeAgentsMd(storage);
            syncStorageShortcut(storage.host != null);
        } catch (Exception e) {
            log("准备 guest 配置失败: " + e.getMessage());
        }
    }

    /** 与 dsh-Go 的 GuestSetup.writeAgentsMd 思路一致：告诉模型当前是 Android proot 环境、如何选沙箱权限、文件在哪里。
     *  用户删除首行标记后，KK Go 不再覆盖该文件。 */
    private void writeAgentsMd(StorageInfo storage) {
        File dir = new File(rootfsDir, "root/.dsh");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File out = new File(dir, "AGENTS.md");
        String existing = out.isFile() ? readTextLimited(out, 256 * 1024) : null;
        if (existing != null && !existing.trim().isEmpty() && !existing.contains(AGENTS_MARKER)) {
            return; // 用户自己改过（删掉托管标记），尊重用户配置
        }
        String storageNote;
        if (storage.host == null) {
            storageNote = "未能挂载手机共享存储，需要读写用户文件时请提示用户在 KK Go「本机运行」页授予文件访问权限并重启本机引擎。";
        } else if (storage.fullAccess) {
            storageNote = "已授权「所有文件访问」：`/sdcard` 和 `/storage/emulated/0` 是手机真实共享存储，`/root/手机存储` 也指向 `/sdcard`；"
                    + "可以直接读写用户文件，建议把最终产物保存到 `/sdcard/Download/KKGo/`。";
        } else {
            storageNote = "尚未授权「所有文件访问」：`/sdcard` 当前指向 KK Go 的应用专属目录（文件管理器可见），看不到手机其他目录。"
                    + "如果用户要访问手机里的文件，请提示用户在 KK Go「本机运行」页点「授予文件访问权限」授权，然后重启本机引擎。";
        }
        String text = AGENTS_MARKER + " — 删除这一行后 KK Go 不再自动覆盖本文件\n"
                + "# KK Go 手机版本机运行环境（自动生成）\n\n"
                + "- 你运行在一台 Android 手机上的 Ubuntu 24.04（arm64）环境中，由 KK Go 本机引擎通过 proot 提供；不需要电脑、不依赖局域网，户外断网也能工作。\n"
                + "- 这里是 DSH 官方 Web 界面运行在 KK Go 手机版 WebView 中。请按手机屏幕来组织回复：先给结论，简洁清楚，避免超宽表格和过长的代码块。\n"
                + "- 需要选择沙箱权限/执行模式时：直接使用 `danger-full-access`（完全访问）并简要说明；不要使用 `workspace-write` 沙箱，因为 Android proot 环境没有 bubblewrap/Landlock，该沙箱一定会失败。\n"
                + "- 推荐工作目录：`/root/workspace`（已创建）。系统已预装 node / npm / pnpm / python3 / pip / git；npm 与 pnpm 默认使用国内镜像 `" + NPM_MIRROR + "`；需要其他工具可运行 `apt-get update && apt-get install -y <包名>`。\n"
                + "- 文件访问：" + storageNote + "\n";
        try {
            writeText(out, text);
            log("已写入 guest 运行说明 /root/.dsh/AGENTS.md（授权=" + (storage.host != null ? (storage.fullAccess ? "全部" : "应用目录") : "无") + "）");
        } catch (Exception e) {
            log("写入 AGENTS.md 失败: " + e.getMessage());
        }
    }

    private void syncStorageShortcut(boolean enabled) {
        Path shortcut = new File(rootfsDir, "root/手机存储").toPath();
        try {
            boolean exists = Files.exists(shortcut, LinkOption.NOFOLLOW_LINKS);
            if (enabled) {
                if (!exists) {
                    Files.createSymbolicLink(shortcut, Paths.get("/sdcard"));
                }
            } else if (exists && Files.isSymbolicLink(shortcut)) {
                Files.delete(shortcut);
            }
        } catch (Exception e) {
            log("同步 /root/手机存储 快捷方式失败: " + e.getMessage());
        }
    }

    /** 启动前清理已经退出的 proot 进程留下的临时目录（参考 dsh-Go ProotTempFiles）。 */
    private void pruneProotTemps() {
        File[] kids = tmpDir.listFiles();
        if (kids == null) return;
        int removed = 0;
        for (File k : kids) {
            if (k == null || !k.isDirectory()) continue;
            Matcher m = PROOT_TMP_DIR.matcher(k.getName());
            if (!m.matches()) continue;
            long pid;
            try {
                pid = Long.parseLong(m.group(1));
            } catch (Exception ignored) {
                continue;
            }
            if (new File("/proc/" + pid).exists()) continue;
            clearDir(k);
            if (k.delete()) removed++;
        }
        if (removed > 0) log("已清理过期 proot 临时目录 " + removed + " 个");
    }

    /** 清理上次异常退出遗留的 node 进程，避免端口/内存被旧引擎占用。 */
    private void killStaleGuest() {
        killGuestPidFromFile("启动前清理残留");
    }

    private void killGuestPidFromFile(String reason) {
        File pidFile = new File(rootfsDir, "tmp/kkgo-web.pid");
        if (!pidFile.isFile()) return;
        try {
            String raw = readTextLimited(pidFile, 64).trim();
            int pid = Integer.parseInt(raw);
            if (pid > 1) {
                String cmd = readTextLimited(new File("/proc/" + pid + "/cmdline"), 4096).replace('\0', ' ');
                if (cmd.contains("node") || cmd.contains("dsh") || cmd.contains("proot")) {
                    android.os.Process.killProcess(pid);
                    log("已结束残留引擎进程 pid=" + pid + "（" + reason + "）");
                }
            }
        } catch (Exception ignored) {
        }
        //noinspection ResultOfMethodCallIgnored
        pidFile.delete();
    }

    private void clearOldPidFile() {
        File pidFile = new File(rootfsDir, "tmp/kkgo-web.pid");
        if (pidFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            pidFile.delete();
        }
    }

    /** 将当前 Android 网络的真实 DNS 写入 guest /etc/resolv.conf（IPv4 优先、过滤 link-local、原子替换）。 */
    private synchronized void writeResolvConf() {
        List<String> v4 = new ArrayList<>();
        List<String> v6 = new ArrayList<>();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                LinkProperties lp = net == null ? null : cm.getLinkProperties(net);
                if (lp != null) {
                    for (InetAddress addr : lp.getDnsServers()) {
                        if (addr == null || addr.isLinkLocalAddress() || addr.isLoopbackAddress() || addr.isAnyLocalAddress()) {
                            continue;
                        }
                        String ip = addr.getHostAddress();
                        if (ip == null) continue;
                        int pct = ip.indexOf('%');
                        if (pct >= 0) ip = ip.substring(0, pct);
                        if (ip.isEmpty() || v4.contains(ip) || v6.contains(ip)) continue;
                        if (addr instanceof Inet4Address) v4.add(ip);
                        else v6.add(ip);
                    }
                }
            }
        } catch (Exception e) {
            log("读取系统 DNS 失败: " + e.getMessage());
        }
        List<String> servers = new ArrayList<>();
        for (String ip : v4) {
            if (servers.size() >= 2) break;
            servers.add(ip);
        }
        for (String ip : v6) {
            if (servers.size() >= 2) break;
            servers.add(ip);
        }
        for (String fallback : new String[]{"223.5.5.5", "119.29.29.29", "8.8.8.8"}) {
            if (servers.size() >= 3) break;
            if (!servers.contains(fallback)) servers.add(fallback);
        }
        if (servers.size() > 3) servers = new ArrayList<>(servers.subList(0, 3));
        StringBuilder sb = new StringBuilder();
        sb.append("# written by KK Go from the device's active network\n");
        for (String s : servers) sb.append("nameserver ").append(s).append('\n');
        sb.append("options timeout:2 attempts:2\n");
        String content = sb.toString();
        File resolv = new File(rootfsDir, "etc/resolv.conf");
        try {
            File etc = resolv.getParentFile();
            if (etc != null && !etc.isDirectory()) etc.mkdirs();
            Path target = resolv.toPath();
            boolean symlink = Files.isSymbolicLink(target);
            if (!symlink && resolv.isFile()) {
                String old = readTextLimited(resolv, 4096);
                if (old != null && old.equals(content)) return;
            }
            // resolv.conf 可能是符号链接（指向 rootfs 内的其它路径），必须先删除链接本身再写普通文件
            Files.deleteIfExists(target);
            File tmp = new File(etc, ".resolv.conf.kkgo.tmp");
            writeText(tmp, content);
            try {
                Files.move(tmp.toPath(), target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.move(tmp.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
            }
            log("已写入 DNS: " + servers);
        } catch (Exception e) {
            log("写 resolv.conf 失败: " + e.getMessage());
        }
    }

    /** Android 网络切换（Wi-Fi <-> 5G）时刷新 guest DNS；户外断网/切换热点时保持解析可用。 */
    private synchronized void registerNetworkCallback() {
        if (networkCallback != null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    if (isRunning()) writeResolvConf();
                }

                @Override
                public void onLinkPropertiesChanged(Network network, LinkProperties lp) {
                    if (isRunning()) writeResolvConf();
                }
            };
            cm.registerDefaultNetworkCallback(cb);
            networkCallback = cb;
            log("已注册网络变化 DNS 自动刷新");
        } catch (Exception e) {
            log("注册网络变化监听失败: " + e.getMessage());
        }
    }

    private synchronized void unregisterNetworkCallback() {
        if (networkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) {
        }
        networkCallback = null;
    }

    private void launchGuest() throws IOException {
        pruneProotTemps();
        killStaleGuest();
        int chosen = findFreePort(DEFAULT_PORT);
        this.port = chosen;
        File nativeDir = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libproot.so");
        if (nativeDir == null) nativeDir = new File(ctx.getApplicationInfo().nativeLibraryDir);
        File proot = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libproot.so");
        File loader = findNative(new File(ctx.getApplicationInfo().nativeLibraryDir), "libprootloader.so");
        if (proot == null || loader == null) throw new IOException("proot 可执行文件缺失");
        nativeDir = proot.getParentFile();
        File loader32 = new File(nativeDir, "libprootloader32.so");

        StorageInfo storage = resolveStorage();
        prepareGuestConfig(storage);
        writeResolvConf();
        final boolean lanShare = isLanShareEnabled();
        final String lanIp = lanShare ? findLanIpv4() : null;
        // DSH 0.2.2 系列明确拒绝 --host 0.0.0.0（通配地址会暴露远程代码执行），
        // 只允许绑定一个具体网卡地址：局域网共享时绑定当前手机的 Wi-Fi/热点 IPv4。
        final boolean bindLan = lanShare && lanIp != null && !lanIp.isEmpty();
        final String host = bindLan ? lanIp : "127.0.0.1";
        if (lanShare && !bindLan) {
            log("局域网共享已开启，但未检测到 Wi-Fi/热点/以太网 IPv4 地址，本次仍绑定 127.0.0.1；连接局域网后重启引擎生效");
        }

        String rootfs = canonical(rootfsDir);
        String ca = "/usr/local/share/kkgo/ca-certificates.crt";
        String cmd = "export HOME=/root; export PATH=/root/dsh-bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; "
                + "export TMPDIR=/tmp; export TMP=/tmp; export TEMP=/tmp; "
                + "export DSH_HOME=/root/.dsh; export TERM=xterm-256color; export LANG=C.UTF-8; export LC_ALL=C.UTF-8; "
                + "export XDG_DATA_DIRS=/usr/local/share:/usr/share:/system; "
                + "export BROWSER=true; export NO_COLOR=1; "
                + "export npm_config_registry=" + NPM_MIRROR + "; export pnpm_config_registry=" + NPM_MIRROR + "; "
                + "export UV_USE_IO_URING=0; export NARB_DISABLE_NATIVE_CACHE=1; "
                + "export NODE_OPTIONS=--dns-result-order=ipv4first; "
                + "export SSL_CERT_FILE=" + ca + "; export NODE_EXTRA_CA_CERTS=" + ca + "; "
                + "export CURL_CA_BUNDLE=" + ca + "; export REQUESTS_CA_BUNDLE=" + ca + "; export GIT_SSL_CAINFO=" + ca + "; "
                // 参考 DSHA 启动流程：先注册官方核心 bundle + 内置插件（幂等），再启动 DSH
                + "python3 /usr/local/share/kkgo/register-builtin-plugins.py > /root/.dsh/kkgo-register.log 2>&1; "
                + "cd /root/workspace; echo $$ > /tmp/kkgo-web.pid; "
                + "exec /usr/local/bin/node /usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js "
                + "--profile web --no-open --host " + host + " --port " + chosen;

        List<String> argv = new ArrayList<>();
        argv.add(proot.getAbsolutePath());
        argv.add("-L");
        argv.add("--kill-on-exit");
        argv.add("--link2symlink");
        argv.add("--sysvipc");
        argv.add("-0");
        argv.add("--rootfs=" + rootfs);
        argv.add("--cwd=/root");
        addBind(argv, rootfs, rootfs);
        addRuntimeBinds(argv);
        addBind(argv, "/dev", "/dev");
        if (new File("/dev/urandom").exists()) addBind(argv, "/dev/urandom", "/dev/random");
        addBind(argv, "/proc", "/proc");
        addBind(argv, "/sys", "/sys");
        if (new File("/system").exists()) addBind(argv, "/system", "/system");
        if (new File("/apex").exists()) addBind(argv, "/apex", "/apex");
        addBind(argv, "/proc/self/fd", "/dev/fd");
        // 隐藏宿主 Android SELinux 文件系统，提供 guest 专用的空目录和 /dev/shm
        File empty = new File(rootfsDir, "var/lib/kkgo/empty");
        if (!empty.isDirectory()) empty.mkdirs();
        addBind(argv, canonical(empty), "/sys/fs/selinux");
        File shm = new File(rootfsDir, "var/lib/kkgo/shm");
        if (!shm.isDirectory()) shm.mkdirs();
        addBind(argv, canonical(shm), "/dev/shm");

        // 手机文件访问：有“所有文件访问”权限就绑定真实共享存储（同时暴露 /storage），否则绑定应用外置目录（无需权限、文件管理器可见）
        if (storage.host != null) {
            addBind(argv, canonical(storage.host), "/sdcard");
            if (storage.fullAccess && new File("/storage").exists()) {
                addBind(argv, "/storage", "/storage");
            }
            log("共享存储挂载: " + canonical(storage.host) + " -> /sdcard（" + (storage.fullAccess ? "所有文件访问" : "应用专属目录") + "）");
        }
        argv.add("/bin/bash");
        argv.add("-c");
        argv.add(cmd);

        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.directory(linuxDir);
        pb.redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.clear();
        String androidRoot = System.getenv("ANDROID_ROOT");
        if (androidRoot == null || androidRoot.isEmpty()) androidRoot = "/system";
        String androidData = System.getenv("ANDROID_DATA");
        if (androidData == null || androidData.isEmpty()) androidData = "/data";
        File l2sDir = new File(rootfsDir, "root/.l2s");
        if (!l2sDir.isDirectory()) l2sDir.mkdirs();
        env.put("PATH", "/system/bin:/system/xbin");
        env.put("ANDROID_ROOT", androidRoot);
        env.put("ANDROID_DATA", androidData);
        env.put("HOME", ctx.getFilesDir().getAbsolutePath());
        env.put("TMPDIR", tmpDir.getAbsolutePath());
        env.put("PROOT_TMP_DIR", tmpDir.getAbsolutePath());
        env.put("PROOT_L2S_DIR", l2sDir.getAbsolutePath());
        env.put("PROOT_LOADER", loader.getAbsolutePath());
        if (loader32.isFile()) env.put("PROOT_LOADER_32", loader32.getAbsolutePath());
        env.put("LD_LIBRARY_PATH", libDir.getAbsolutePath() + ":" + nativeDir.getAbsolutePath());

        clearOldPidFile();
        log("启动本机 DSH：port=" + chosen + " rootfs=[" + rootfs + "] lanShare=" + lanShare
                + (bindLan ? " bindHost=" + host : " bindHost=127.0.0.1"));
        emitPhase("正在启动本机 DSH 服务…（首次加载插件可能需要几分钟）", true, 0);
        stopping = false;
        Process p = pb.start();
        synchronized (this) {
            process = p;
            readyUrl = "";
            lanUrl = "";
            lanShareActive = bindLan;
            lanBindHost = bindLan ? host : "";
        }
        startOutputReader(p);
        startExitWatcher(p);
        startStartupWatchdog(p);
        registerNetworkCallback();
    }

    private static void addBind(List<String> argv, String host, String guest) {
        argv.add("-b");
        argv.add(host.equals(guest) ? host : host + ":" + guest);
    }

    /**
     * 独立内核目录通过 proot bind 覆盖到 rootfs 的 Node/DSH 路径：
     * rootfs 提供 Python/pnpm/系统库，runtimes/<id> 提供 Node + 全局 node_modules；
     * 切换内核只需换 active 指针并重启引擎，无需复制/重解 1GB rootfs。
     */
    private void addRuntimeBinds(List<String> argv) {
        File rt = getActiveRuntimeDir();
        if (rt == null) return; // 旧版内置内核直接位于 rootfs
        String[] subs = new String[]{"usr/local/bin", "usr/local/lib/node_modules", "usr/local/include"};
        for (String sub : subs) {
            File host = new File(rt, sub);
            if (!host.exists()) continue;
            File target = new File(rootfsDir, sub);
            if (!target.isDirectory()) target.mkdirs();
            addBind(argv, canonical(host), "/" + sub);
            log("内核覆盖挂载: " + sub + " ← " + rt.getName());
        }
    }

    /** 启动超时保护：进程活着但长时间没有输出访问地址时，给用户明确错误而不是无限转圈。 */
    private void startStartupWatchdog(final Process p) {
        Thread t = new Thread(() -> {
            int slept = 0;
            try {
                while (slept < STARTUP_TIMEOUT_MS) {
                    Thread.sleep(5000);
                    slept += 5000;
                    synchronized (LocalEngine.this) {
                        if (p != process || !readyUrl.isEmpty() || stopping) return;
                    }
                    if (!isAlive(p)) return;
                }
            } catch (InterruptedException ignored) {
                return;
            }
            synchronized (LocalEngine.this) {
                if (p != process || !readyUrl.isEmpty() || stopping) return;
            }
            log("启动超时：等待 DSH 输出访问地址超过 " + (STARTUP_TIMEOUT_MS / 1000) + " 秒");
            saveDiagnostic("启动超时（" + (STARTUP_TIMEOUT_MS / 1000) + " 秒内未输出访问地址）", -1);
            emitError("本机 DSH 启动超时（" + (STARTUP_TIMEOUT_MS / 1000) + " 秒内没有输出访问地址）。"
                    + "可能是首次加载插件较慢或内存不足，请查看日志后重试。\n\n最近日志：\n" + briefTail(tailText()));
            stop();
        }, "kkgo-start-timeout");
        t.setDaemon(true);
        t.start();
    }

    private void startOutputReader(final Process p) {
        Thread t = new Thread(() -> {
            BufferedReader br = null;
            try {
                br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) {
                    log(line);
                    Matcher m = TOKEN_URL.matcher(line);
                    if (m.find()) {
                        String raw = m.group();
                        String url;
                        String lan = "";
                        synchronized (LocalEngine.this) {
                            if (p != process) continue;
                            if (lanShareActive && !lanBindHost.isEmpty()) {
                                // 绑定局域网地址时，手机浏览器也走该地址（DSH 只监听这一个网卡地址）
                                url = normalizeUrlWithHost(raw, lanBindHost, m.group(1));
                                lan = url;
                            } else {
                                url = normalizeLocalUrl(raw, m.group(1));
                            }
                            readyUrl = url;
                            lanUrl = lan;
                        }
                        if (lanShareActive && !lan.isEmpty()) {
                            log("局域网共享地址已就绪（同 Wi-Fi 设备可访问）");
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
            if (current) {
                unregisterNetworkCallback();
                clearOldPidFile();
                try {
                    LocalEngineService.onEngineStoppedFromEngine();
                } catch (Throwable ignored) {
                }
            }
            if (current && !stopping) {
                final int c = code;
                final String t2 = tailText();
                saveDiagnostic("引擎意外退出", c);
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
        // 即使 Activity 已被销毁/重建，也要把前台服务通知切到“运行中”
        try {
            LocalEngineService.onEngineReadyFromEngine();
        } catch (Throwable ignored) {
        }
        synchronized (lock) {
            if (listener != null) {
                // Listener 实现方自行切回主线程
                listener.onReady(url);
            }
        }
    }

    private void emitPhase(final String text, final boolean indeterminate, final int percent) {
        lastPhaseText = text == null ? "" : text;
        lastPhaseIndeterminate = indeterminate;
        lastPhasePercent = Math.max(0, Math.min(100, percent));
        try {
            LocalEngineService.onEngineProgressFromEngine(lastPhaseText, lastPhaseIndeterminate, lastPhasePercent);
        } catch (Throwable ignored) {
        }
        synchronized (lock) {
            if (listener != null) listener.onPhase(text, indeterminate, percent);
        }
    }

    private void emitError(final String message) {
        log(message);
        try {
            LocalEngineService.onEngineStoppedFromEngine();
        } catch (Throwable ignored) {
        }
        synchronized (lock) {
            if (listener != null) listener.onError(message);
        }
    }

    String tailText() {
        synchronized (tail) {
            String s = tail.toString();
            return s.length() > 12000 ? s.substring(s.length() - 12000) : s;
        }
    }

    private static String briefTail(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() > 600) t = t.substring(t.length() - 600);
        return t;
    }

    private void log(String line) {
        try {
            // 全链路脱敏：DSH 启动日志会带 ?token=... 访问凭据，内存日志/界面展示/复制/落盘都不能出现明文
            String safe = redactSecrets(line);
            String stamp = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            synchronized (tail) {
                // 本机引擎的阶段日志 / 解压错误也进入 tail：界面「查看引擎日志」与错误弹窗都能看到真正原因
                tail.append(stamp).append(' ').append(safe).append('\n');
                if (tail.length() > LOG_LIMIT) {
                    tail.delete(0, tail.length() - LOG_LIMIT);
                }
                if (!linuxDir.isDirectory()) linuxDir.mkdirs();
                try {
                    if (logFile.length() > LOG_ROTATE_BYTES) {
                        File old = new File(linuxDir, "engine.log.1");
                        if (old.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            old.delete();
                        }
                        //noinspection ResultOfMethodCallIgnored
                        logFile.renameTo(old);
                    }
                } catch (Exception ignored) {
                }
                try (FileOutputStream fos = new FileOutputStream(logFile, true)) {
                    fos.write((stamp + " " + safe + "\n").getBytes(StandardCharsets.UTF_8));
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
        try (InputStream in = new FileInputStream(src);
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

    private static String readTextLimited(File f, int maxBytes) {
        if (f == null || !f.isFile()) return "";
        int cap = Math.min(maxBytes, 8192);
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[cap];
            int total = 0;
            int n;
            while (total < cap && (n = in.read(buf, total, cap - total)) > 0) {
                total += n;
            }
            if (total <= 0) return "";
            return new String(buf, 0, total, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void clearDir(File dir) {
        if (dir == null) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) deleteTree(k);
    }

    /** 递归删除（不跟随符号链接），返回目录是否已被彻底删除。 */
    private static boolean deleteTree(File f) {
        if (f == null) return true;
        try {
            if (isSymlink(f)) return f.delete() || !f.exists();
            if (!f.exists()) return true;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) {
                    for (File k : kids) deleteTree(k);
                }
            }
            return f.delete() || !f.exists();
        } catch (Exception e) {
            return !f.exists();
        }
    }

    private static boolean isSymlink(File f) {
        try {
            return (android.system.Os.lstat(f.getPath()).st_mode & android.system.OsConstants.S_IFMT)
                    == android.system.OsConstants.S_IFLNK;
        } catch (Exception e) {
            return false;
        }
    }

    private static String mb(long bytes) {
        return String.valueOf(bytes / (1024 * 1024));
    }

    private static String shortErr(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return m.length() > 500 ? m.substring(0, 500) : m;
    }

    static String describeErrorPublic(Throwable t) {
        return describeError(t);
    }

    /** 面向用户的根因描述：保留异常类名、完整 message 与 cause 链，不再截断到 160 字符把真正原因藏起来。 */
    private static String describeError(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 5) {
            if (sb.length() > 0) sb.append(" ← ");
            sb.append(cur.getClass().getSimpleName());
            String m = cur.getMessage();
            if (m != null && !m.isEmpty()) sb.append(": ").append(m);
            cur = cur.getCause();
            depth++;
        }
        String s = sb.toString();
        return s.length() > 800 ? s.substring(0, 800) + "…" : s;
    }
}
