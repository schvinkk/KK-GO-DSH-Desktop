package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 移动端运行时仓库：轻量 APK 不再内嵌约 490MB 的 rootfs / DSH 内核。
 * 基础系统与内核均为独立资产（tar.gz），首次启动按需下载（支持断点续传、镜像源、SHA-256 校验），
 * 内核解压到独立目录（files/linux/runtimes/<id>）并通过 proot bind 覆盖到 rootfs，
 * 因此升级 / 回退内核无需重装 APK，也无需重新解压基础系统。
 */
final class RuntimeStore {

    static final String PREFS = "kkgo_runtime_store";
    static final String KEY_ACTIVE = "active_runtime";
    static final String KEY_PREVIOUS = "previous_runtime";
    static final String KEY_ROOTFS_PREFIX = "rootfs_";
    static final String EMBEDDED_ID = "embedded";
    private static final String BAKED_MANIFEST_ASSET = "runtime-bundle.json";
    private static final String REMOTE_MANIFEST_URL =
            "https://cdn.jsdelivr.net/gh/schvinkk/KK-GO-DSH-Desktop@main/runtime.json";
    private static final String[] REMOTE_MANIFEST_URLS = new String[]{
            REMOTE_MANIFEST_URL,
            "https://fastly.jsdelivr.net/gh/schvinkk/KK-GO-DSH-Desktop@main/runtime.json",
            "https://raw.githubusercontent.com/schvinkk/KK-GO-DSH-Desktop/main/runtime.json"
    };
    private static final String[] MIRROR_PREFIXES = new String[]{
            "",
            "https://ghfast.top/",
            "https://gh-proxy.com/",
            "https://ghproxy.net/"
    };
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    interface DownloadListener {
        void onProgress(long done, long total, String text);
    }

    static final class Component {
        String id = "";
        String name = "";
        String fileName = "";
        String sha256 = "";
        String url = "";
        String dshVersion = "";
        String nodeVersion = "";
        String published = "";
        String notes = "";
        long size = 0;

        boolean isValid() {
            return id != null && !id.isEmpty() && fileName != null && !fileName.isEmpty()
                    && sha256 != null && sha256.length() == 64 && size > 0;
        }

        static Component fromJson(JSONObject o) {
            Component c = new Component();
            if (o == null) return c;
            c.id = o.optString("id", "");
            c.name = o.optString("name", "");
            c.fileName = o.optString("fileName", "");
            c.sha256 = o.optString("sha256", "").toLowerCase(Locale.ROOT);
            c.url = o.optString("url", "");
            c.dshVersion = o.optString("dshVersion", "");
            c.nodeVersion = o.optString("nodeVersion", "");
            c.published = o.optString("published", "");
            c.notes = o.optString("notes", "");
            c.size = o.optLong("size", 0);
            return c;
        }
    }

    static final class Manifest {
        Component rootfs;
        final List<Component> kernels = new ArrayList<>();
        String source = "baked";
    }

    static final class Installed {
        String id = "";
        String name = "";
        String dshVersion = "";
        String nodeVersion = "";
        String installedAt = "";
        boolean embedded = false;
        boolean active = false;
        long dirBytes = 0;
    }

    private final Context ctx;
    private final File linuxDir;
    private final File payloadDir;
    private final File runtimesDir;
    private final SharedPreferences prefs;

    RuntimeStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.linuxDir = new File(this.ctx.getFilesDir(), "linux");
        this.payloadDir = new File(linuxDir, "payload");
        this.runtimesDir = new File(linuxDir, "runtimes");
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    File getLinuxDir() {
        return linuxDir;
    }

    File getPayloadDir() {
        return payloadDir;
    }

    File getRuntimesDir() {
        return runtimesDir;
    }

    String getActiveId() {
        String id = prefs.getString(KEY_ACTIVE, "");
        return id == null ? "" : id;
    }

    String getPreviousId() {
        String id = prefs.getString(KEY_PREVIOUS, "");
        return id == null ? "" : id;
    }

    void setActiveId(String id, String previous) {
        SharedPreferences.Editor ed = prefs.edit();
        if (id == null || id.isEmpty()) ed.remove(KEY_ACTIVE); else ed.putString(KEY_ACTIVE, id);
        if (previous == null || previous.isEmpty()) ed.remove(KEY_PREVIOUS); else ed.putString(KEY_PREVIOUS, previous);
        ed.apply();
    }

    File runtimeDir(String id) {
        return new File(runtimesDir, safeId(id));
    }

    File stagingDir(String id) {
        return new File(runtimesDir, safeId(id) + ".staging");
    }

    File payloadFile(Component c) {
        return new File(payloadDir, safeId(c.fileName));
    }

    static String safeId(String raw) {
        if (raw == null) return "runtime";
        String s = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (s.length() > 80) s = s.substring(0, 80);
        return s.isEmpty() ? "runtime" : s;
    }

    /** 内置旧版（2.8.0 及以前）安装：rootfs 内直接带 DSH/Node，旧 READY_MARKER 存在。 */
    boolean hasLegacyEmbedded(File rootfsDir, File legacyMarker) {
        return legacyMarker != null && legacyMarker.isFile()
                && new File(rootfsDir, "usr/local/bin/node").exists()
                && new File(rootfsDir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js").isFile();
    }

    boolean isRuntimeReady(String id) {
        if (id == null || id.isEmpty()) return false;
        File dir = runtimeDir(id);
        return new File(dir, ".kkgo-runtime-ready").isFile()
                && new File(dir, "usr/local/bin/node").exists()
                && new File(dir, "usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js").isFile();
    }

    String readRuntimeMeta(File dir) {
        try {
            File f = new File(dir, ".kkgo-runtime.json");
            if (!f.isFile()) return null;
            byte[] data = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(data, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    List<Installed> listInstalled(File rootfsDir, File legacyMarker) {
        List<Installed> out = new ArrayList<>();
        String active = getActiveId();
        boolean legacy = hasLegacyEmbedded(rootfsDir, legacyMarker);
        if (legacy || EMBEDDED_ID.equals(active)) {
            Installed ins = new Installed();
            ins.id = EMBEDDED_ID;
            ins.name = "随基础系统的内置内核";
            ins.embedded = true;
            ins.active = active.isEmpty() || EMBEDDED_ID.equals(active);
            ins.dshVersion = readVersionFromPackage(new File(rootfsDir,
                    "usr/local/lib/node_modules/@deepseek-ai/dsh/package.json"));
            ins.nodeVersion = LocalEngine.NODE_VERSION;
            ins.installedAt = "首次安装自带";
            out.add(ins);
        }
        File[] kids = runtimesDir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k == null || !k.isDirectory() || k.getName().endsWith(".staging")) continue;
                if (!new File(k, ".kkgo-runtime-ready").isFile()) continue;
                Installed ins = new Installed();
                ins.id = k.getName();
                ins.name = "DSH 内核";
                ins.active = k.getName().equals(active);
                ins.dshVersion = readVersionFromPackage(new File(k,
                        "usr/local/lib/node_modules/@deepseek-ai/dsh/package.json"));
                ins.nodeVersion = "v24.22.1";
                ins.dirBytes = dirSize(k);
                String meta = readRuntimeMeta(k);
                if (meta != null) {
                    try {
                        JSONObject o = new JSONObject(meta);
                        if (!o.optString("name", "").isEmpty()) ins.name = o.optString("name");
                        if (!o.optString("dshVersion", "").isEmpty()) ins.dshVersion = o.optString("dshVersion");
                        if (!o.optString("nodeVersion", "").isEmpty()) ins.nodeVersion = o.optString("nodeVersion");
                        ins.installedAt = o.optString("installedAt", "");
                    } catch (Exception ignored) {
                    }
                }
                out.add(ins);
            }
        }
        Collections.sort(out, new Comparator<Installed>() {
            @Override
            public int compare(Installed a, Installed b) {
                if (a.active != b.active) return a.active ? -1 : 1;
                if (a.embedded != b.embedded) return a.embedded ? 1 : -1;
                return b.installedAt.compareTo(a.installedAt);
            }
        });
        return out;
    }

    private static String readVersionFromPackage(File pkg) {
        try {
            if (!pkg.isFile()) return "";
            String text = new String(java.nio.file.Files.readAllBytes(pkg.toPath()), StandardCharsets.UTF_8);
            JSONObject o = new JSONObject(text);
            return o.optString("version", "");
        } catch (Exception e) {
            return "";
        }
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) total += dirSize(k);
        }
        return total;
    }

    Manifest loadBakedManifest() {
        try (InputStream in = ctx.getAssets().open(BAKED_MANIFEST_ASSET)) {
            String text = readAll(in, 256 * 1024);
            Manifest m = parseManifest(new JSONObject(text));
            m.source = "baked";
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private static Manifest parseManifest(JSONObject root) {
        Manifest m = new Manifest();
        JSONObject r = root.optJSONObject("rootfs");
        if (r != null) m.rootfs = Component.fromJson(r);
        JSONArray arr = root.optJSONArray("kernels");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Component c = Component.fromJson(o);
                if (c.isValid()) m.kernels.add(c);
            }
        }
        return m;
    }

    /** 拉取远端 runtime.json（可发现后续独立发布的新内核），失败时回退内置清单。 */
    Manifest fetchManifest() {
        Manifest baked = loadBakedManifest();
        Manifest remote = null;
        for (String url : REMOTE_MANIFEST_URLS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(8_000);
                conn.setReadTimeout(12_000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "KKGo-Mobile/" + MainActivity.APP_VERSION);
                conn.setRequestProperty("Accept", "application/json");
                int code = conn.getResponseCode();
                if (code != 200) continue;
                String text = readAll(conn.getInputStream(), 512 * 1024);
                JSONObject root = new JSONObject(text);
                remote = parseManifest(root);
                remote.source = url;
                if ((remote.rootfs != null && remote.rootfs.isValid()) || !remote.kernels.isEmpty()) break;
            } catch (Exception ignored) {
                remote = null;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        if (remote == null) {
            if (baked != null) baked.source = "baked";
            return baked;
        }
        // 合并：内置清单保住当前发布必须可用的 rootfs；远端补充/覆盖内核列表
        Manifest merged = new Manifest();
        merged.source = remote.source;
        if (baked != null && baked.rootfs != null && baked.rootfs.isValid()) merged.rootfs = baked.rootfs;
        if (remote.rootfs != null && remote.rootfs.isValid()
                && (merged.rootfs == null || !merged.rootfs.id.equals(remote.rootfs.id))) {
            // 远端 rootfs 变更时仍优先使用内置版本，避免 APK 与基础系统版本错配
            if (merged.rootfs == null) merged.rootfs = remote.rootfs;
        }
        Map<String, Component> byId = new LinkedHashMap<>();
        for (Component c : remote.kernels) byId.put(c.id, c);
        if (baked != null) {
            for (Component c : baked.kernels) if (!byId.containsKey(c.id)) byId.put(c.id, c);
        }
        merged.kernels.addAll(byId.values());
        Collections.sort(merged.kernels, new Comparator<Component>() {
            @Override
            public int compare(Component a, Component b) {
                int v = compareVersion(b.dshVersion, a.dshVersion);
                if (v != 0) return v;
                return compareVersion(b.nodeVersion, a.nodeVersion);
            }
        });
        return merged;
    }

    static int compareVersion(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        String[] pa = a.replaceAll("^[vV]", "").split("[^0-9A-Za-z]+");
        String[] pb = b.replaceAll("^[vV]", "").split("[^0-9A-Za-z]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            String x = i < pa.length ? pa[i] : "0";
            String y = i < pb.length ? pb[i] : "0";
            boolean xn = x.matches("\\d+");
            boolean yn = y.matches("\\d+");
            if (xn && yn) {
                int c = Long.compare(Long.parseLong(x), Long.parseLong(y));
                if (c != 0) return c;
            } else {
                int c = x.compareTo(y);
                if (c != 0) return c;
            }
        }
        return 0;
    }

    static boolean isNewerKernel(Component candidate, String currentDsh, String currentNode) {
        if (candidate == null) return false;
        int c = compareVersion(candidate.dshVersion, currentDsh);
        if (c > 0) return true;
        if (c < 0) return false;
        return compareVersion(candidate.nodeVersion, currentNode) > 0;
    }

    static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            throw new IOException("计算 SHA-256 失败: " + e.getMessage(), e);
        }
    }

    private boolean isVerified(File f, Component c) {
        if (!f.isFile() || f.length() != c.size) return false;
        File marker = new File(f.getParentFile(), f.getName() + ".verified");
        try {
            if (marker.isFile()) {
                String s = new String(java.nio.file.Files.readAllBytes(marker.toPath()), StandardCharsets.US_ASCII).trim();
                if (s.equals(c.sha256)) return true;
            }
        } catch (Exception ignored) {
        }
        try {
            String actual = sha256(f);
            if (!actual.equalsIgnoreCase(c.sha256)) return false;
            writeText(marker, c.sha256);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 当前安装包是否为内置完整运行时的离线版 APK（assets 带 rootfs tar.gz）。 */
    boolean hasOfflineBundle() {
        try (InputStream in = ctx.getAssets().open("kkgo-rootfs-arm64.tar.gz")) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 完整离线版 APK 是否内置了该组件资产（按文件名匹配安装包 assets 根目录）。 */
    boolean isBundled(Component c) {
        if (c == null || c.fileName == null || c.fileName.isEmpty()) return false;
        try (InputStream in = ctx.getAssets().open(c.fileName)) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 完整离线版：直接从安装包 assets 把同名 tar.gz 释放到 payload 目录并做 SHA-256 校验，全程零联网。
     * 轻量包、或远端新增的更新内核若不在 assets 里，返回 false，由 ensurePayload 继续走下载流程。
     */
    private boolean copyBundledAsset(Component c, File target, DownloadListener listener) {
        if (!isBundled(c)) return false;
        File part = new File(payloadDir, c.fileName + ".part");
        InputStream in = null;
        OutputStream out = null;
        try {
            if (part.exists()) part.delete();
            in = ctx.getAssets().open(c.fileName);
            out = new FileOutputStream(part);
            byte[] buf = new byte[256 * 1024];
            long done = 0;
            long lastReport = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (listener != null && (done - lastReport >= 2L * 1024L * 1024L || done >= c.size)) {
                    lastReport = done;
                    listener.onProgress(done, c.size, "正在从安装包释放（无需联网）");
                }
            }
            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;
            if (part.length() != c.size) {
                part.delete();
                return false;
            }
            String actual = sha256(part);
            if (!actual.equalsIgnoreCase(c.sha256)) {
                part.delete();
                return false;
            }
            if (!part.renameTo(target)) {
                copyFile(part, target);
                part.delete();
            }
            writeText(new File(payloadDir, c.fileName + ".verified"), c.sha256);
            if (listener != null) listener.onProgress(c.size, c.size, "已从安装包释放并校验完成");
            return true;
        } catch (Exception e) {
            try { if (out != null) out.close(); } catch (Exception ignored) { }
            try { if (in != null) in.close(); } catch (Exception ignored) { }
            try { part.delete(); } catch (Exception ignored) { }
            return false;
        }
    }

    /** 返回已校验的本地资产文件；不存在/不完整时优先释放安装包内置资产，否则断点续传下载并强制校验 SHA-256。 */
    File ensurePayload(Component c, DownloadListener listener) throws IOException {
        if (c == null || !c.isValid()) throw new IOException("运行时清单缺少必要字段");
        if (!payloadDir.isDirectory() && !payloadDir.mkdirs() && !payloadDir.isDirectory()) {
            throw new IOException("无法创建下载目录：" + payloadDir.getAbsolutePath());
        }
        File target = payloadFile(c);
        if (isVerified(target, c)) return target;
        // 完整离线版：安装包里已带同名 tar.gz，直接释放 + 校验，不需要任何网络
        if (copyBundledAsset(c, target, listener)) return target;
        File part = new File(payloadDir, c.fileName + ".part");
        if (target.isFile()) target.delete();
        if (part.isFile() && part.length() > c.size) part.delete();
        List<String> urls = candidateUrls(c.url, c.fileName);
        IOException last = null;
        for (int pass = 0; pass < 2; pass++) {
            for (String url : urls) {
                try {
                    downloadResume(url, part, c.size, c.name, listener);
                    if (part.length() != c.size) {
                        // 镜像可能返回了 200 的小型错误页：不能把它当作断点前缀继续续传
                        part.delete();
                        throw new IOException("下载大小不一致（镜像可能返回了错误页面），已重置");
                    }
                    String actual = sha256(part);
                    if (!actual.equalsIgnoreCase(c.sha256)) {
                        throw new IOException("SHA-256 校验失败（文件可能损坏或被镜像劫持）");
                    }
                    if (!part.renameTo(target)) {
                        copyFile(part, target);
                        part.delete();
                    }
                    writeText(new File(payloadDir, c.fileName + ".verified"), c.sha256);
                    if (listener != null) listener.onProgress(c.size, c.size, "下载并校验完成");
                    return target;
                } catch (IOException e) {
                    last = e;
                    // 校验失败不能继续复用错误分片
                    if (e.getMessage() != null && e.getMessage().contains("SHA-256")) {
                        part.delete();
                    }
                }
            }
        }
        throw new IOException("下载失败：" + (last == null ? "未知错误" : last.getMessage())
                + "（已保留断点，可在网络恢复后重试）", last);
    }

    private static List<String> candidateUrls(String primary, String fileName) {
        List<String> out = new ArrayList<>();
        if (primary != null && !primary.isEmpty()) out.add(primary);
        String gh = "https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/latest/download/" + fileName;
        if (!out.contains(gh)) out.add(gh);
        List<String> expanded = new ArrayList<>();
        for (String base : out) {
            if (!base.startsWith("http")) continue;
            if (base.startsWith("https://github.com/") || base.startsWith("https://raw.githubusercontent.com/")) {
                for (String prefix : MIRROR_PREFIXES) {
                    String u = prefix.isEmpty() ? base : prefix + base;
                    if (!expanded.contains(u)) expanded.add(u);
                }
            } else if (!expanded.contains(base)) {
                expanded.add(base);
            }
        }
        return expanded;
    }

    private void downloadResume(String urlText, File part, long totalSize, String label,
                                DownloadListener listener) throws IOException {
        long existing = part.isFile() ? part.length() : 0;
        if (existing >= totalSize) return;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlText).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "KKGo-Mobile/" + MainActivity.APP_VERSION);
            conn.setRequestProperty("Accept", "*/*");
            if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
            int code = conn.getResponseCode();
            if (code == 416) {
                // 分片已完整，交给外层 SHA 校验
                if (part.length() == totalSize) return;
                part.delete();
                throw new IOException("断点失效，已重置");
            }
            if (code != 200 && code != 206) {
                throw new IOException("HTTP " + code);
            }
            String ctype = conn.getContentType();
            if (ctype != null && ctype.toLowerCase(Locale.ROOT).contains("text/html")) {
                throw new IOException("镜像返回了网页而不是安装包，已切换下一个源");
            }
            long contentLen = conn.getContentLengthLong();
            if (contentLen > 0 && existing == 0 && contentLen != totalSize) {
                throw new IOException("返回大小不符（" + contentLen + " / " + totalSize + "），已切换下一个源");
            }
            boolean append = code == 206 && existing > 0;
            if (!append) existing = 0;
            InputStream in = conn.getInputStream();
            try (FileOutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[128 * 1024];
                long done = existing;
                long lastNotify = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("下载已取消");
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (listener != null && now - lastNotify > 400) {
                        lastNotify = now;
                        listener.onProgress(done, totalSize, label);
                    }
                }
                out.getFD().sync();
            } finally {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream in, int maxBytes) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = br.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > maxBytes) throw new IOException("响应内容过大");
            }
        }
        return sb.toString();
    }

    private static void writeText(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    static String nowIso() {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date());
    }

    /** 安装成功后清掉已校验的安装包与断点文件，释放 200~300MB 空间；失败/中断时保留用于续传。 */
    void discardPayload(Component c) {
        if (c == null) return;
        try {
            payloadFile(c).delete();
            new File(payloadDir, c.fileName + ".verified").delete();
            new File(payloadDir, c.fileName + ".part").delete();
        } catch (Exception ignored) {
        }
    }

    /** 仅保留当前与上一版内核目录，删除其余已安装内核与遗留 staging，节省手机空间。 */
    void prune(String activeId, String previousId) {
        File[] kids = runtimesDir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k == null) continue;
            String name = k.getName();
            if (name.endsWith(".staging")) {
                // 保留当前正在续解的 staging 由 LocalEngine 决定，这里只清理已不存在的目标
                String base = name.substring(0, name.length() - ".staging".length());
                if (!base.equals(safeId(activeId)) && !base.equals(safeId(previousId))) {
                    deleteTree(k);
                }
                continue;
            }
            if (!name.equals(safeId(activeId)) && !name.equals(safeId(previousId))) {
                deleteTree(k);
            }
        }
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteTree(k);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
