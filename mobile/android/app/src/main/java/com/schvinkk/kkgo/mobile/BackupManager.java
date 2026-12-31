package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.regex.Pattern;

/**
 * 数据与备份中心（借鉴 DSHA「数据与备份」思路，按 KK Go 的实际目录结构实现）：
 *   · 三种范围：full（会话/配置 + 工作区与文档）、dsh（DSH 会话与配置）、workspace（工作区与文档）；
 *   · 备份为无密码 .tar.gz，排除 API Key/凭据、日志、缓存、node_modules、符号链接，避免把密钥写进备份；
 *   · 恢复前可自动留一份安全备份，恢复使用项目内已验证的 TarGzExtractor（带路径穿越校验）；
 *   · 每日自动备份（默认开启，仅会话与配置，应用内保留 3 份），不打断运行中的引擎。
 */
final class BackupManager {

    static final String PREFS = "kkgo_mobile";
    static final String KEY_AUTO = "auto_backup_enabled";
    static final String KEY_LAST_AUTO = "last_auto_backup_ms";
    static final String KEY_LAST_BACKUP = "last_backup_ms";

    static final String SCOPE_FULL = "full";
    static final String SCOPE_DSH = "dsh";
    static final String SCOPE_WORKSPACE = "workspace";

    static final String META_NAME = "backup-meta.txt";

    interface Progress {
        void onProgress(String phase, long bytes, int files);
    }

    static final class BackupInfo {
        File file;
        String name;
        String scope;
        boolean auto;
        long size;
        long mtime;

        String scopeLabel() {
            return labelOf(scope);
        }
    }

    private static final Set<String> EXCLUDE_DIRS = new HashSet<>();
    private static final Set<String> EXCLUDE_DIRS_USER = new HashSet<>();
    private static final Set<String> EXCLUDE_FILES = new HashSet<>();

    static {
        Collections.addAll(EXCLUDE_DIRS, "node_modules", ".cache", "cache", "tmp", "logs", "log",
                "corrupt-backup", ".pnpm-store", ".npm", "__pycache__", ".l2s", ".git-tmp");
        Collections.addAll(EXCLUDE_DIRS_USER, "node_modules", ".cache", "__pycache__", ".pnpm-store",
                ".l2s", ".git-tmp", "corrupt-backup");
        Collections.addAll(EXCLUDE_FILES, ".credentials.yaml", "credentials.yaml", ".credentials",
                "kkgo-register.log", "auth.json", ".DS_Store");
    }

    private static final Pattern[] SECRET_PATTERNS = new Pattern[]{
            Pattern.compile("(?i)(\"?(?:api[_-]?key|apikey|token|access[_-]?token|refresh[_-]?token|secret|password|authorization)\"?\\s*[:=]\\s*\")([^\"]{4,})(\")"),
            Pattern.compile("(?i)(\"?(?:api[_-]?key|apikey|token|access[_-]?token|refresh[_-]?token|secret|password)\"?\\s*[:=]\\s*)([A-Za-z0-9._~+/=-]{8,})(?=\\s|$|[,}\\]])"),
            Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{8,}"),
            Pattern.compile("sk-[A-Za-z0-9_\\-]{8,}"),
            Pattern.compile("(?i)token=[A-Za-z0-9._~%\\-]+")
    };

    /** 对即将写入备份的文本配置做内容级脱敏，避免模型 API Key 随配置落进 .tar.gz。 */
    private static String redactBackupText(String s) {
        String out = s;
        out = SECRET_PATTERNS[0].matcher(out).replaceAll("$1<redacted>$3");
        out = SECRET_PATTERNS[1].matcher(out).replaceAll("$1<redacted>");
        out = SECRET_PATTERNS[2].matcher(out).replaceAll("$1<redacted>");
        out = SECRET_PATTERNS[3].matcher(out).replaceAll("sk-<redacted>");
        out = SECRET_PATTERNS[4].matcher(out).replaceAll("token=<redacted>");
        return out;
    }

    private static boolean isTextConfigName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".json") || n.endsWith(".yaml") || n.endsWith(".yml") || n.endsWith(".toml")
                || n.endsWith(".ini") || n.endsWith(".conf") || n.endsWith(".properties")
                || n.endsWith(".txt") || n.endsWith(".md") || n.startsWith(".env");
    }

    private static void addFileFiltered(TarGzWriter w, String rel, File f) throws IOException {
        if (f.length() <= 2L * 1024 * 1024 && isTextConfigName(f.getName())) {
            byte[] data;
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 2 * 1024 * 1024) break;
                }
                data = bo.toByteArray();
            }
            if (data.length <= 2 * 1024 * 1024) {
                String text = new String(data, StandardCharsets.UTF_8);
                String safe = redactBackupText(text);
                if (!safe.equals(text)) {
                    w.addMeta(rel, safe.getBytes(StandardCharsets.UTF_8));
                    return;
                }
            }
        }
        w.addFile(rel, f);
    }

    private BackupManager() {
    }

    static String labelOf(String scope) {
        if (SCOPE_WORKSPACE.equals(scope)) return "工作区与文档";
        if (SCOPE_DSH.equals(scope)) return "会话与配置";
        return "完整备份";
    }

    static File backupDir(Context ctx) {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        return new File(base, "backups");
    }

    static boolean isAutoEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO, true);
    }

    static void setAutoEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_AUTO, on).apply();
    }

    static long lastAutoAt(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_AUTO, 0L);
    }

    static long lastBackupAt(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_BACKUP, 0L);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String appVersion(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    static List<BackupInfo> listBackups(Context ctx) {
        List<BackupInfo> out = new ArrayList<>();
        File dir = backupDir(ctx);
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName();
            if (!f.isFile() || !n.startsWith("kkgo-") && !n.startsWith("auto-kkgo-") || !n.endsWith(".tar.gz")) continue;
            BackupInfo b = new BackupInfo();
            b.file = f;
            b.name = n;
            b.auto = n.startsWith("auto-");
            String rest = n.startsWith("auto-") ? n.substring("auto-".length()) : n;
            if (rest.startsWith("kkgo-")) rest = rest.substring("kkgo-".length());
            int first = rest.indexOf('-');
            b.scope = first > 0 ? rest.substring(0, first) : SCOPE_FULL;
            b.size = f.length();
            b.mtime = f.lastModified();
            out.add(b);
        }
        Collections.sort(out, new Comparator<BackupInfo>() {
            @Override
            public int compare(BackupInfo a, BackupInfo b) {
                return Long.compare(b.mtime, a.mtime);
            }
        });
        return out;
    }

    /** 清理残缺的 .part 文件（超过 1 小时仍未完成），避免占用空间。 */
    static void cleanupStaleParts(Context ctx) {
        File[] files = backupDir(ctx).listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 3600_000L;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".part") && f.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    static BackupInfo createBackup(Context ctx, LocalEngine eng, String scope, boolean auto, Progress cb) throws IOException {
        if (scope == null) scope = SCOPE_FULL;
        File rootfs = eng.getRootfsDir();
        File rootHome = new File(rootfs, "root");
        if (!rootHome.isDirectory()) {
            throw new IOException("本机运行时尚未安装，请先启动一次本机引擎");
        }
        File dir = backupDir(ctx);
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("无法创建备份目录：" + dir.getAbsolutePath());
        }
        cleanupStaleParts(ctx);
        long usable = dir.getUsableSpace();
        if (usable > 0 && usable < 120L * 1024 * 1024) {
            throw new IOException("可用存储空间不足 120 MB，无法创建备份。请先清理空间或导出后删除旧备份");
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        String base = (auto ? "auto-" : "") + "kkgo-" + scope + "-" + fmt.format(new Date());
        File dest = new File(dir, base + ".tar.gz");
        int n = 1;
        while (dest.exists()) dest = new File(dir, base + "-" + (n++) + ".tar.gz");
        File tmp = new File(dir, dest.getName() + ".part");

        int skipped = 0;
        try {
            final int[] skippedBox = {0};
            try (TarGzWriter w = new TarGzWriter(tmp, new TarGzWriter.Progress() {
                @Override
                public void onBytes(long bytes, int files) {
                    if (cb != null) cb.onProgress("正在写入备份", bytes, files);
                }
            })) {
                boolean withDsh = SCOPE_FULL.equals(scope) || SCOPE_DSH.equals(scope);
                boolean withWork = SCOPE_FULL.equals(scope) || SCOPE_WORKSPACE.equals(scope);
                StringBuilder meta = new StringBuilder();
                meta.append("kkgo-backup=1\n");
                meta.append("scope=").append(scope).append('\n');
                meta.append("auto=").append(auto ? 1 : 0).append('\n');
                meta.append("app_version=").append(appVersion(ctx)).append('\n');
                meta.append("created_at=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
                meta.append("note=不含 API Key、登录凭据、日志、缓存、node_modules 与符号链接\n");
                w.addMeta(META_NAME, meta.toString().getBytes(StandardCharsets.UTF_8));

                if (withDsh) {
                    addTree(w, new File(rootfs, "root/.dsh"), "root/.dsh", true, skippedBox, cb);
                    addSingle(w, rootfs, "root/.npmrc", true, skippedBox);
                    addSingle(w, rootfs, "root/.gitconfig", true, skippedBox);
                    addSingle(w, rootfs, "root/.bashrc", true, skippedBox);
                }
                if (withWork) {
                    addTree(w, new File(rootfs, "root/workspace"), "root/workspace", false, skippedBox, cb);
                    addTree(w, new File(rootfs, "root/Documents"), "root/Documents", false, skippedBox, cb);
                    addSingle(w, rootfs, "root/AGENTS.md", false, skippedBox);
                }
            }
            if (!tmp.renameTo(dest)) {
                throw new IOException("无法保存备份文件：" + dest.getAbsolutePath());
            }
            if (dest.length() < 64) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                throw new IOException("备份生成异常（文件过小）");
            }
            long now = System.currentTimeMillis();
            SharedPreferences.Editor ed = prefs(ctx).edit().putLong(KEY_LAST_BACKUP, now);
            if (auto) ed.putLong(KEY_LAST_AUTO, now);
            ed.apply();
            if (auto) pruneAutoBackups(ctx, 3);
            BackupInfo info = new BackupInfo();
            info.file = dest;
            info.name = dest.getName();
            info.scope = scope;
            info.auto = auto;
            info.size = dest.length();
            info.mtime = now;
            return info;
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            if (tmp.exists()) tmp.delete();
            throw e;
        } catch (RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            if (tmp.exists()) tmp.delete();
            throw new IOException("备份失败：" + e.getMessage(), e);
        }
    }

    private static void addSingle(TarGzWriter w, File rootfs, String rel, boolean strict, int[] skipped) throws IOException {
        File f = new File(rootfs, rel);
        if (!f.isFile()) return;
        if (excludedFile(f.getName(), strict)) { skipped[0]++; return; }
        addFileFiltered(w, prefix(rel), f);
    }

    private static String prefix(String rel) {
        String r = rel.replace('\\', '/');
        while (r.startsWith("/")) r = r.substring(1);
        return r;
    }

    private static void addTree(TarGzWriter w, File dir, String archivePrefix, boolean strict, int[] skipped, Progress cb) throws IOException {
        if (dir == null || !dir.isDirectory()) return;
        Set<String> excludeDirs = strict ? EXCLUDE_DIRS : EXCLUDE_DIRS_USER;
        List<File> stack = new ArrayList<>();
        stack.add(dir);
        while (!stack.isEmpty()) {
            File cur = stack.remove(stack.size() - 1);
            File[] kids = cur.listFiles();
            if (kids == null) continue;
            for (File kid : kids) {
                String name = kid.getName();
                Path path = kid.toPath();
                boolean isLink = Files.isSymbolicLink(path);
                if (isLink) { skipped[0]++; continue; }
                boolean isDir = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
                if (isDir) {
                    if (excludeDirs.contains(name.toLowerCase(Locale.ROOT))) { skipped[0]++; continue; }
                    stack.add(kid);
                    continue;
                }
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) { skipped[0]++; continue; }
                if (excludedFile(name, strict)) { skipped[0]++; continue; }
                if (kid.length() > 1024L * 1024 * 1024) { skipped[0]++; continue; }
                String rel = archivePrefix + "/" + name;
                // 逐级拼接路径，保留目录层级
                String parentPath = cur.getAbsolutePath();
                String dirPath = dir.getAbsolutePath();
                if (parentPath.length() > dirPath.length() && parentPath.startsWith(dirPath)) {
                    String sub = parentPath.substring(dirPath.length()).replace('\\', '/');
                    while (sub.startsWith("/")) sub = sub.substring(1);
                    if (!sub.isEmpty()) rel = archivePrefix + "/" + sub + "/" + name;
                }
                addFileFiltered(w, rel, kid);
            }
        }
    }

    private static boolean excludedFile(String name, boolean strict) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (EXCLUDE_FILES.contains(lower)) return true;
        if (lower.contains("credential") || lower.contains("apikey") || lower.contains("api_key")) return true;
        if (lower.equals(".env") || lower.startsWith(".env.")) return true;
        if (lower.endsWith(".sock") || lower.endsWith(".pid") || lower.endsWith(".tmp") || lower.endsWith(".part")) return true;
        if (strict && (lower.endsWith(".log") || lower.endsWith(".swp"))) return true;
        return false;
    }

    static void pruneAutoBackups(Context ctx, int keep) {
        List<BackupInfo> all = listBackups(ctx);
        int kept = 0;
        for (BackupInfo b : all) {
            if (!b.auto) continue;
            kept++;
            if (kept > keep) {
                //noinspection ResultOfMethodCallIgnored
                b.file.delete();
            }
        }
    }

    /** 每日自动备份：仅当自动备份开启、运行时已安装、距上次超过 24 小时且剩余空间充足时执行。 */
    static BackupInfo autoBackupIfDue(Context ctx, LocalEngine eng, Progress cb) throws IOException {
        if (!isAutoEnabled(ctx)) return null;
        File rootHome = new File(eng.getRootfsDir(), "root");
        if (!rootHome.isDirectory()) return null;
        long now = System.currentTimeMillis();
        if (now - lastAutoAt(ctx) < 24L * 3600_000L) return null;
        File dir = backupDir(ctx);
        if (!dir.exists()) dir.mkdirs();
        long usable = dir.getUsableSpace();
        if (usable > 0 && usable < 350L * 1024 * 1024) return null;
        return createBackup(ctx, eng, SCOPE_DSH, true, cb);
    }

    /**
     * 恢复备份到 rootfs。调用前必须确保本机引擎已停止。
     * 使用 TarGzExtractor.extractStream 做条目级路径穿越/符号链接校验。
     */
    static void restoreBackup(Context ctx, LocalEngine eng, File backup, Progress cb) throws IOException {
        if (backup == null || !backup.isFile()) throw new IOException("备份文件不存在");
        File rootfs = eng.getRootfsDir();
        if (!new File(rootfs, "root").isDirectory()) {
            throw new IOException("本机运行时尚未安装，无法恢复备份");
        }
        try (InputStream raw = new BufferedInputStream(new FileInputStream(backup), 1 << 16);
             InputStream in = new GZIPInputStream(raw, 1 << 16)) {
            TarGzExtractor.extractStream(in, rootfs, backup.getName(), "正在恢复备份",
                    new TarGzExtractor.Progress() {
                        @Override
                        public void onProgress(String phase, long bytes, int files) {
                            if (cb != null) cb.onProgress(phase, bytes, files);
                        }
                    }, null);
        }
    }

    static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
