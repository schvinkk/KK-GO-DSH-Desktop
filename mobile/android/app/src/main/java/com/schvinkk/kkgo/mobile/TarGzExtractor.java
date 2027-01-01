package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * 流式 tar.gz 解包器（参考 dsh-Go 的 TarExtractor.kt 重写）：
 *   · 直接使用 android.system.Os 的 lstat / mkdir / symlink / chmod，错误信息带真实 errno
 *     （ENOSPC / EACCES / EEXIST …），不再依赖 java.nio.file 在部分 ROM 上语义不一致的接口；
 *   · 目录权限延迟到全部条目解完后再逆序设置，避免先 chmod 0500/0700 的目录挡住后续写入；
 *   · 支持 ustar / GNU 长文件名 L / GNU 长链接 K / PAX path+linkpath+size / 硬链接 / 符号链接，
 *     跳过设备节点与 FIFO（proot 直接绑定宿主 /dev）；
 *   · 4 KiB 对齐的全零页写成文件空洞（dsh-Go 同款优化），对 node/ORT 里被抹掉的 DWARF 段可省下数百 MB；
 *   · 任意条目失败都抛出带路径 + 异常类型 + errno 描述的 IOException，界面和引擎日志可直接看出根因。
 */
final class TarGzExtractor {

    interface Progress {
        void onProgress(String phase, long bytes, int files);

        /** 压缩包读取进度（可按百分比展示）；旧调用方无需实现。 */
        default void onCompressed(long done, long total, int files, String entry) {
        }
    }

    interface Warn {
        void onWarn(String message);
    }

    private static final class CountingInputStream extends FilterInputStream {
        long count = 0;

        CountingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }
    }

    private static String safeKey(String key) {
        if (key == null || key.isEmpty()) return "archive";
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static long readLongFile(File f) {
        try {
            if (f == null || !f.isFile()) return 0;
            String s = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII).trim();
            return Long.parseLong(s);
        } catch (Exception e) {
            return 0;
        }
    }

    private static void writeLongFile(File f, long v) {
        try {
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(Long.toString(v).getBytes(StandardCharsets.US_ASCII));
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 可断点续解：从已下载到本地的 gzip tar 文件解压到 destRoot。
     * destRoot 内维护条目日志（.kkgo-journal-<key>.txt）与压缩进度；进程被杀/切后台中断后再次调用会
     * 跳过已完整写出的条目（仍按顺序读完压缩流），不再从头重写上万个文件。
     */
    static int extractGzFile(File gzFile, File destRoot, String archiveKey, String label, String phase,
                             Progress cb, Warn warn) throws IOException {
        if (!gzFile.isFile()) throw new IOException("压缩包不存在：" + gzFile);
        if (!destRoot.isDirectory() && !destRoot.mkdirs() && !destRoot.isDirectory()) {
            throw new IOException("无法创建解压目录：" + destRoot.getAbsolutePath());
        }
        String key = safeKey(archiveKey);
        File journal = new File(destRoot, ".kkgo-journal-" + key + ".txt");
        File progressFile = new File(destRoot, ".kkgo-progress-" + key + ".txt");
        Set<String> done = new HashSet<>();
        if (journal.isFile()) {
            try {
                for (String line : java.nio.file.Files.readAllLines(journal.toPath(), StandardCharsets.UTF_8)) {
                    if (!line.isEmpty()) done.add(line);
                }
            } catch (Exception ignored) {
            }
        }
        long baseOffset = readLongFile(progressFile);
        BufferedWriter jw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(journal, true), StandardCharsets.UTF_8), 64 * 1024);
        try (FileInputStream raw = new FileInputStream(gzFile)) {
            CountingInputStream counting = new CountingInputStream(raw);
            long total = gzFile.length();
            try (InputStream in = new BufferedInputStream(new GZIPInputStream(counting, 1 << 16), 1 << 20)) {
                return extractInternal(in, destRoot, label, phase, cb, warn, counting, total, baseOffset,
                        journal, jw, done);
            }
        } finally {
            try {
                jw.flush();
                jw.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static final int BLOCK = 512;
    private static final int PAGE = 4096;
    private static final int IO_BUF = 64 * 1024;
    private static final int MAX_FILES = 300_000;
    private static final long MAX_SINGLE_FILE_BYTES = 1L * 1024 * 1024 * 1024; // 单文件 1GB
    private static final long MAX_ARCHIVE_BYTES = 8L * 1024 * 1024 * 1024; // 总解压体积 8GB，防压缩炸弹
    private static final long MAX_META_BYTES = 4L * 1024 * 1024;

    private static final class DirMode {
        final File dir;
        final int mode;

        DirMode(File dir, int mode) {
            this.dir = dir;
            this.mode = mode;
        }
    }

    private TarGzExtractor() {
    }

    static int extract(Context ctx, String assetName, File destRoot, String phase, Progress cb) throws IOException {
        return extract(ctx, assetName, destRoot, phase, cb, null);
    }

    static int extract(Context ctx, String assetName, File destRoot, String phase, Progress cb, Warn warn) throws IOException {
        try (InputStream raw = ctx.getAssets().open(assetName);
             InputStream in = new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 20)) {
            return extractStream(in, destRoot, assetName, phase, cb, warn);
        }
    }

    static int extractStream(InputStream in, File destRoot, String phase, Progress cb) throws IOException {
        return extractStream(in, destRoot, "archive", phase, cb, null);
    }

    static int extractStream(InputStream in, File destRoot, String label, String phase, Progress cb, Warn warn) throws IOException {
        CountingInputStream counting = new CountingInputStream(in);
        return extractInternal(counting, destRoot, label, phase, cb, warn, counting, 0, 0,
                null, null, null);
    }

    private static void markDone(BufferedWriter jw, Set<String> done, String rel) throws IOException {
        if (done != null) done.add(rel);
        if (jw != null) {
            jw.write(rel);
            jw.newLine();
        }
    }

    private static void report(Progress cb, String phase, long totalBytes, int files,
                               CountingInputStream counting, long totalCompressed, long baseOffset,
                               BufferedWriter jw, File progressFile, String entry, boolean force) {
        if (cb == null) return;
        cb.onProgress(phase, totalBytes, files);
        if (counting != null && totalCompressed > 0) {
            long done = Math.max(baseOffset, counting.count);
            if (done > totalCompressed) done = totalCompressed;
            int pct = (int) Math.min(100, (done * 100L) / totalCompressed);
            cb.onCompressed(done, totalCompressed, files, entry == null ? "" : entry);
            try {
                if (jw != null) jw.flush();
            } catch (Exception ignored) {
            }
            if (progressFile != null) writeLongFile(progressFile, done);
        }
    }

    private static int extractInternal(InputStream in, File destRoot, String label, String phase, Progress cb, Warn warn,
                                       CountingInputStream counting, long totalCompressed, long baseOffset,
                                       File journalFile, BufferedWriter jw, Set<String> done) throws IOException {
        if (!destRoot.isDirectory() && !destRoot.mkdirs() && !destRoot.isDirectory()) {
            throw new IOException("无法创建解压目录：" + destRoot.getAbsolutePath());
        }
        final File root = destRoot;
        final String rootCanonical = root.getCanonicalPath();
        final Map<String, String> verifiedDirs = new HashMap<>();
        final List<DirMode> deferredDirModes = new ArrayList<>();
        final byte[] header = new byte[BLOCK];
        final byte[] ioBuf = new byte[IO_BUF];

        int files = done == null ? 0 : done.size();
        int warnings = 0;
        long totalBytes = 0;
        long lastReport = 0;
        Set<String> initialDone = done == null ? null : new HashSet<>(done);
        Set<String> processed = new HashSet<>();
        int zeroBlocks = 0;
        String pendingLongName = null;
        String pendingLongLink = null;
        String pendingPaxName = null;
        String pendingPaxLink = null;
        Long pendingPaxSize = null;
        File progressFile = totalCompressed > 0 && journalFile != null
                ? new File(root, journalFile.getName().replace(".kkgo-journal-", ".kkgo-progress-"))
                : null;
        if (cb != null && totalCompressed > 0) {
            long initDone = Math.min(totalCompressed, baseOffset);
            cb.onCompressed(initDone, totalCompressed, files, "");
        }

        while (true) {
            if (!readFullyOrEof(in, header, 0, BLOCK)) break;
            if (isZeroBlock(header)) {
                if (++zeroBlocks >= 2) break;
                continue;
            }
            zeroBlocks = 0;

            char type = (char) (header[156] & 0xFF);
            long size = pendingPaxSize != null ? pendingPaxSize : parseNumber(header, 124, 12);
            if (size < 0) throw new IOException("tar 条目大小异常：" + size);
            boolean metaEntry = type == 'L' || type == 'K' || type == 'x' || type == 'X' || type == 'g';
            if (metaEntry) {
                if (size > MAX_META_BYTES) throw new IOException("tar 元数据过大：" + size);
            } else if (type == '0' || type == 0 || type == '7') {
                if (size > MAX_SINGLE_FILE_BYTES) throw new IOException("tar 单文件过大（" + size + " 字节），已中止解压");
                if (totalBytes + size > MAX_ARCHIVE_BYTES) throw new IOException("归档解压总大小超过安全上限（8GB），已中止");
                if (files > MAX_FILES) throw new IOException("归档文件数量超过安全上限（" + MAX_FILES + "），已中止");
            } else if (size > 16L * 1024 * 1024) {
                throw new IOException("tar 条目大小异常：" + size);
            }

            if (type == 'L') {
                pendingLongName = new String(trimTrailingNul(readMeta(in, size)), StandardCharsets.UTF_8);
                continue;
            }
            if (type == 'K') {
                pendingLongLink = new String(trimTrailingNul(readMeta(in, size)), StandardCharsets.UTF_8);
                continue;
            }
            if (type == 'x' || type == 'X') {
                Map<String, String> pax = parsePax(readMeta(in, size));
                if (pax.containsKey("path")) pendingPaxName = pax.get("path");
                if (pax.containsKey("linkpath")) pendingPaxLink = pax.get("linkpath");
                String ps = pax.get("size");
                if (ps != null) {
                    try {
                        pendingPaxSize = Long.parseLong(ps);
                    } catch (Exception ignored) {
                    }
                }
                continue;
            }
            if (type == 'g') {
                skipExactly(in, padded(size));
                continue;
            }

            String name = pendingPaxName != null ? pendingPaxName : (pendingLongName != null ? pendingLongName : headerName(header));
            String linkName = pendingPaxLink != null ? pendingPaxLink : (pendingLongLink != null ? pendingLongLink : cstr(header, 157, 100));
            pendingLongName = null;
            pendingLongLink = null;
            pendingPaxName = null;
            pendingPaxLink = null;
            pendingPaxSize = null;

            int mode = (int) (parseNumber(header, 100, 8) & 07777);
            String rel = cleanPath(name);
            if (rel.isEmpty()) {
                skipExactly(in, padded(size));
                continue;
            }
            if (initialDone != null && initialDone.contains(rel) && !processed.contains(rel)) {
                // 断点续解：上次已完整写出的条目只需顺序消费压缩流，不再写盘
                skipExactly(in, padded(size));
                processed.add(rel);
                long nowSkip = System.currentTimeMillis();
                if (nowSkip - lastReport > 300) {
                    lastReport = nowSkip;
                    report(cb, phase, totalBytes, files, counting, totalCompressed, baseOffset, jw, progressFile, rel, false);
                }
                continue;
            }
            File target = new File(root, rel);
            File parent = target.getParentFile();
            try {
                String parentCanon = verifyParent(parent, rootCanonical, verifiedDirs);
                if (parentCanon == null) {
                    throw new IOException("路径越界，拒绝写入：" + name);
                }
                if (type == '5') {
                    ensureDir(target, rel);
                    // 目录权限最后统一设置，解压过程中保证可写
                    deferredDirModes.add(new DirMode(target, mode == 0 ? 0755 : mode));
                    skipExactly(in, padded(size));
                } else if (type == '0' || type == 0 || type == '7') {
                    ensureDir(parent, relPathOf(root, parent));
                    deleteIfExists(target);
                    long left = size;
                    long lastCopyReport = 0;
                    try (FileOutputStream out = new FileOutputStream(target)) {
                        FileChannel channel = null;
                        boolean trailingHole = false;
                        while (left > 0) {
                            int len = (int) Math.min(ioBuf.length, left);
                            readFullyStrict(in, ioBuf, 0, len);
                            int written = 0;
                            for (int off = 0; off + PAGE <= len; off += PAGE) {
                                if (isZeroPage(ioBuf, off)) {
                                    if (off > written) out.write(ioBuf, written, off - written);
                                    if (channel == null) channel = out.getChannel();
                                    channel.position(channel.position() + PAGE);
                                    written = off + PAGE;
                                    trailingHole = true;
                                }
                            }
                            if (len > written) {
                                out.write(ioBuf, written, len - written);
                                trailingHole = false;
                            }
                            left -= len;
                            totalBytes += len;
                            long now = System.currentTimeMillis();
                            if (cb != null && now - lastCopyReport > 300) {
                                lastCopyReport = now;
                                report(cb, phase, totalBytes, files, counting, totalCompressed, baseOffset, jw, progressFile, rel, false);
                            }
                        }
                        if (trailingHole && channel != null && channel.size() < size) {
                            // 文件最后一个页是全零时也要把长度补齐
                            channel.write(ByteBuffer.wrap(new byte[]{0}), size - 1);
                        }
                    }
                    files++;
                    chmod(target, mode == 0 ? 0644 : mode);
                    skipExactly(in, padded(size) - size);
                } else if (type == '2') {
                    ensureDir(parent, relPathOf(root, parent));
                    deleteIfExists(target);
                    // 新建符号链接后，后续父路径 canonical 校验重新做
                    verifiedDirs.clear();
                    if (!isSafeLinkTarget(rootCanonical, parent, linkName)) {
                        warnings++;
                        warn(warn, label + "：拒绝越界符号链接 " + rel + " -> " + linkName);
                        skipExactly(in, padded(size));
                        markDone(jw, done, rel);
                        processed.add(rel);
                        files++;
                        continue;
                    }
                    try {
                        Os.symlink(linkName, target.getPath());
                    } catch (ErrnoException e) {
                        warnings++;
                        warn(warn, label + "：创建符号链接 " + rel + " -> " + linkName + " 失败：" + errnoText(e));
                    }
                    skipExactly(in, padded(size));
                } else if (type == '1') {
                    ensureDir(parent, relPathOf(root, parent));
                    deleteIfExists(target);
                    String linkRel = cleanPath(linkName);
                    File source = linkRel.isEmpty() ? null : new File(root, linkRel);
                    boolean copied = false;
                    if (source != null && source.isFile()) {
                        try {
                            String srcCanon = source.getCanonicalPath();
                            if (!srcCanon.equals(rootCanonical) && !srcCanon.startsWith(rootCanonical + File.separator)) {
                                throw new IOException("硬链接源越界");
                            }
                            try (InputStream src = new FileInputStream(source);
                                 FileOutputStream out = new FileOutputStream(target)) {
                                copyStream(src, out, ioBuf);
                            }
                            chmod(target, mode == 0 ? 0644 : mode);
                            copied = true;
                        } catch (IOException e) {
                            warn(warn, label + "：拒绝越界或无法读取的硬链接 " + rel + " -> " + linkName + "：" + e.getMessage());
                        }
                    }
                    if (!copied) {
                        warnings++;
                        warn(warn, label + "：硬链接源文件不存在，已跳过 " + rel + " -> " + linkName);
                    }
                    skipExactly(in, padded(size));
                } else {
                    // 设备节点 / FIFO 等：proot 直接绑定宿主 /dev，不需要在 rootfs 中创建设备节点
                    skipExactly(in, padded(size));
                }
            } catch (IOException e) {
                throw new IOException("解压条目失败 [" + rel + "]：" + describe(e), e);
            } catch (Exception e) {
                throw new IOException("解压条目失败 [" + rel + "]：" + describe(e), e);
            }
            // 目录在最后统一设权限；这里只记录条目已完成，防止重复执行 chmod 逻辑
            if (type == '5') files++;
            markDone(jw, done, rel);
            processed.add(rel);

            long now = System.currentTimeMillis();
            if (cb != null && now - lastReport > 300) {
                lastReport = now;
                report(cb, phase, totalBytes, files, counting, totalCompressed, baseOffset, jw, progressFile, rel, false);
            }
        }

        // 目录权限最后逆序设置：解压期间目录始终可写
        for (int i = deferredDirModes.size() - 1; i >= 0; i--) {
            DirMode dm = deferredDirModes.get(i);
            chmod(dm.dir, dm.mode);
        }
        // 读尽末尾 padding，确保压缩流完整
        try {
            while (in.read(ioBuf) >= 0) {
                // drain
            }
        } catch (Exception ignored) {
        }
        if (cb != null) {
            cb.onProgress(phase, totalBytes, files);
            if (counting != null && totalCompressed > 0) cb.onCompressed(totalCompressed, totalCompressed, files, "");
        }
        return warnings;
    }

    // ---------------------------------------------------------------------
    // 文件系统基础操作：全部走 android.system.Os，失败时给出真实 errno
    // ---------------------------------------------------------------------

    private static String verifyParent(File parent, String rootCanonical, Map<String, String> cache) throws IOException {
        if (parent == null) return rootCanonical;
        String key = parent.getPath();
        String hit = cache.get(key);
        if (hit != null) return hit;
        String canon = parent.getCanonicalPath();
        if (!canon.equals(rootCanonical) && !canon.startsWith(rootCanonical + File.separator)) {
            return null;
        }
        cache.put(key, canon);
        return canon;
    }

    /** 逐级用 Os.mkdir 建目录：同名文件/符号链接挡路时先删掉再建；失败带真实 errno。 */
    private static void ensureDir(File dir, String displayRel) throws IOException {
        if (dir == null) return;
        if (dir.isDirectory()) return;
        File parent = dir.getParentFile();
        if (parent != null && !parent.isDirectory()) ensureDir(parent, displayRel);
        if (dir.isDirectory()) return;
        if (lstatExists(dir)) {
            deleteNode(dir);
        }
        try {
            Os.mkdir(dir.getPath(), 0755);
        } catch (ErrnoException e) {
            if (e.errno == OsConstants.EEXIST && dir.isDirectory()) return;
            throw new IOException("无法创建目录 [" + displayRel + "]：" + errnoText(e), e);
        }
        if (!dir.isDirectory()) {
            throw new IOException("无法创建目录 [" + displayRel + "]：mkdir 后目录仍不存在");
        }
    }

    private static boolean lstatExists(File f) {
        try {
            Os.lstat(f.getPath());
            return true;
        } catch (ErrnoException e) {
            return e.errno != OsConstants.ENOENT && e.errno != OsConstants.ENOTDIR;
        }
    }

    private static void deleteIfExists(File target) throws IOException {
        if (target == null) return;
        if (!lstatExists(target)) return;
        deleteNode(target);
    }

    private static void deleteNode(File target) throws IOException {
        StructStat st;
        try {
            st = Os.lstat(target.getPath());
        } catch (ErrnoException e) {
            if (e.errno == OsConstants.ENOENT) return;
            throw new IOException("读取 " + target.getName() + " 失败：" + errnoText(e), e);
        }
        boolean isDir = (st.st_mode & OsConstants.S_IFMT) == OsConstants.S_IFDIR;
        if (!isDir) {
            try {
                Os.remove(target.getPath());
            } catch (ErrnoException e) {
                if (e.errno != OsConstants.ENOENT) {
                    throw new IOException("删除失败 [" + target.getName() + "]：" + errnoText(e), e);
                }
            }
            return;
        }
        File[] kids = target.listFiles();
        if (kids != null) {
            for (File k : kids) deleteNode(k);
        }
        if (!target.delete() && target.exists()) {
            throw new IOException("删除目录失败 [" + target.getName() + "]：目录非空或没有权限");
        }
    }

    private static void copyStream(InputStream src, FileOutputStream out, byte[] buf) throws IOException {
        int n;
        while ((n = src.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static void chmod(File f, int mode) {
        try {
            Os.chmod(f.getPath(), mode & 07777);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------------
    // tar 格式解析
    // ---------------------------------------------------------------------

    private static String headerName(byte[] h) {
        String name = cstr(h, 0, 100);
        String magic = (h.length >= 262) ? new String(h, 257, 5, StandardCharsets.US_ASCII) : "";
        if (magic.startsWith("ustar")) {
            String prefix = cstr(h, 345, 155);
            if (!prefix.isEmpty()) return prefix + "/" + name;
        }
        return name;
    }

    private static String cstr(byte[] b, int off, int len) {
        if (off < 0 || off >= b.length) return "";
        int end = Math.min(b.length, off + len);
        int e = off;
        while (e < end && b[e] != 0) e++;
        return new String(b, off, e - off, StandardCharsets.UTF_8);
    }

    private static byte[] trimTrailingNul(byte[] data) {
        int end = data.length;
        while (end > 0 && data[end - 1] == 0) end--;
        if (end == data.length) return data;
        byte[] out = new byte[end];
        System.arraycopy(data, 0, out, 0, end);
        return out;
    }

    private static long parseNumber(byte[] h, int off, int len) {
        if ((h[off] & 0x80) != 0) {
            // GNU base-256（大文件 / 负数）
            long v = h[off] & 0x7F;
            for (int i = off + 1; i < off + len; i++) v = (v << 8) | (h[i] & 0xFF);
            return v;
        }
        long v = 0;
        for (int i = off; i < off + len; i++) {
            int c = h[i] & 0xFF;
            if (c == 0 || c == ' ') {
                if (v != 0) break;
                continue;
            }
            if (c < '0' || c > '7') break;
            v = (v << 3) | (c - '0');
        }
        return v;
    }

    private static byte[] readMeta(InputStream in, long size) throws IOException {
        if (size < 0 || size > 4L * 1024 * 1024) throw new IOException("tar 元数据长度异常：" + size);
        byte[] data = new byte[(int) size];
        readFullyStrict(in, data, 0, data.length);
        skipExactly(in, padded(size) - size);
        return data;
    }

    private static Map<String, String> parsePax(byte[] data) {
        Map<String, String> out = new HashMap<>();
        int i = 0;
        while (i < data.length) {
            int sp = i;
            while (sp < data.length && data[sp] != ' ') sp++;
            if (sp >= data.length) break;
            int recLen;
            try {
                recLen = Integer.parseInt(new String(data, i, sp - i, StandardCharsets.US_ASCII).trim());
            } catch (Exception e) {
                break;
            }
            if (recLen <= 0 || i + recLen > data.length) break;
            int recEnd = i + recLen;
            int p = sp + 1;
            int eq = p;
            while (eq < recEnd && data[eq] != '=') eq++;
            if (eq < recEnd) {
                String key = new String(data, p, eq - p, StandardCharsets.UTF_8);
                int valEnd = recEnd;
                while (valEnd > eq + 1 && (data[valEnd - 1] == '\n' || data[valEnd - 1] == 0)) valEnd--;
                out.put(key, new String(data, eq + 1, Math.max(0, valEnd - eq - 1), StandardCharsets.UTF_8));
            }
            i = recEnd;
        }
        return out;
    }

    private static boolean readFullyOrEof(InputStream in, byte[] buf, int off, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(buf, off + got, len - got);
            if (n < 0) {
                if (got == 0) return false;
                throw new IOException("tar 数据提前结束（期望 " + len + " 字节，实际 " + got + " 字节）");
            }
            got += n;
        }
        return true;
    }

    private static void readFullyStrict(InputStream in, byte[] buf, int off, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(buf, off + got, len - got);
            if (n < 0) throw new IOException("tar 数据提前结束（期望 " + len + " 字节，实际 " + got + " 字节）");
            got += n;
        }
    }

    private static void skipExactly(InputStream in, long n) throws IOException {
        long left = Math.max(0, n);
        byte[] sink = new byte[8192];
        while (left > 0) {
            int want = (int) Math.min(sink.length, left);
            int r = in.read(sink, 0, want);
            if (r < 0) throw new IOException("tar 数据提前结束（跳过 " + n + " 字节时中断）");
            left -= r;
        }
    }

    private static long padded(long size) {
        return ((size + BLOCK - 1) / BLOCK) * BLOCK;
    }

    /** 符号链接目标必须是相对路径，且解析后仍位于本次解压根目录内（防 ../ 或绝对路径逃逸）。 */
    private static boolean isSafeLinkTarget(String rootCanonical, File linkParent, String linkName) {
        if (linkName == null || linkName.trim().isEmpty()) return false;
        if (linkName.startsWith("/")) return false;
        try {
            File resolved = new File(linkParent, linkName).getCanonicalFile();
            String p = resolved.getPath();
            return p.equals(rootCanonical) || p.startsWith(rootCanonical + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isZeroBlock(byte[] b) {
        for (byte x : b) if (x != 0) return false;
        return true;
    }

    private static boolean isZeroPage(byte[] buf, int off) {
        for (int i = off; i < off + PAGE; i++) if (buf[i] != 0) return false;
        return true;
    }

    static String cleanPath(String raw) {
        if (raw == null) return "";
        String p = raw.replace('\\', '/');
        StringBuilder sb = new StringBuilder();
        for (String part : p.split("/")) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) return "";
            if (sb.length() > 0) sb.append('/');
            sb.append(part);
        }
        return sb.toString();
    }

    private static String relPathOf(File root, File f) {
        if (f == null) return "";
        String r = root.getAbsolutePath();
        String a = f.getAbsolutePath();
        if (a.equals(r)) return ".";
        if (a.startsWith(r + File.separator)) return a.substring(r.length() + 1);
        return f.getName();
    }

    private static String describe(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 4) {
            if (sb.length() > 0) sb.append(" <- ");
            sb.append(cur.getClass().getSimpleName());
            String m = cur.getMessage();
            if (m != null && !m.isEmpty()) sb.append(": ").append(m);
            cur = cur.getCause();
            depth++;
        }
        return sb.toString();
    }

    private static String errnoText(ErrnoException e) {
        String reason;
        int errno = e.errno;
        if (errno == OsConstants.ENOSPC) {
            reason = "存储空间不足 ENOSPC";
        } else if (errno == OsConstants.EACCES || errno == OsConstants.EPERM) {
            reason = "没有写入权限 EACCES";
        } else if (errno == OsConstants.EROFS) {
            reason = "只读文件系统 EROFS";
        } else if (errno == OsConstants.ENAMETOOLONG) {
            reason = "路径过长 ENAMETOOLONG";
        } else if (errno == OsConstants.EMFILE || errno == OsConstants.ENFILE) {
            reason = "打开文件过多 EMFILE";
        } else if (errno == OsConstants.EEXIST) {
            reason = "文件已存在 EEXIST";
        } else if (errno == OsConstants.ENOMEM) {
            reason = "内存不足 ENOMEM";
        } else if (errno == OsConstants.EIO) {
            reason = "存储读写错误 EIO";
        } else {
            reason = "errno=" + errno;
        }
        String raw = e.getMessage();
        return raw == null || raw.isEmpty() ? reason : reason + "（" + raw + "）";
    }

    private static void warn(Warn warn, String message) {
        if (warn != null) warn.onWarn(message);
    }
}
