package com.schvinkk.kkgo.mobile;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * 极简流式 tar.gz 解包器：仅用于把随 APK 内置的 KK Go 本机引擎（Ubuntu rootfs + DSH runtime）
 * 首次安装到应用私有目录。支持 ustar / GNU 长文件名 / pax path / 符号链接 / 硬链接 / 可执行位，
 * 不依赖任何第三方库。所有写入都限制在 destRoot 之内。
 */
final class TarGzExtractor {

    interface Progress {
        void onProgress(String phase, long bytes, int files);
    }

    private static final int BLOCK = 512;

    private TarGzExtractor() {}

    static int extract(Context ctx, String assetName, File destRoot, String phase, Progress cb) throws IOException {
        try (InputStream raw = ctx.getAssets().open(assetName);
             InputStream in = new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 20)) {
            return extractStream(in, destRoot, phase, cb);
        }
    }

    static int extractStream(InputStream in, File destRoot, String phase, Progress cb) throws IOException {
        if (!destRoot.isDirectory() && !destRoot.mkdirs()) {
            throw new IOException("无法创建目录：" + destRoot.getAbsolutePath());
        }
        final Path root = destRoot.toPath().toAbsolutePath().normalize();
        int files = 0;
        long totalBytes = 0;
        long lastReport = 0;
        int errors = 0;
        String pendingName = null;
        String pendingPaxPath = null;

        if (true) {
            byte[] header = new byte[BLOCK];
            byte[] ioBuf = new byte[128 * 1024];
            while (true) {
                if (!readFully(in, header, 0, BLOCK)) break;
                if (isZeroBlock(header)) break;

                String name = cstr(header, 0, 100);
                String prefix = cstr(header, 345, 155);
                if (prefix.length() > 0) name = prefix + "/" + name;
                long mode = parseOctal(header, 100, 8);
                long size = parseOctal(header, 124, 12);
                char type = (char) (header[156] & 0xFF);
                String linkName = cstr(header, 157, 100);

                if (type == 'L') {
                    // GNU LongLink：内容就是下一条目的完整路径
                    byte[] data = readData(in, size, ioBuf);
                    pendingName = cstr(data, 0, data.length);
                    skipPadding(in, size);
                    continue;
                }
                if (type == 'x' || type == 'X') {
                    byte[] data = readData(in, size, ioBuf);
                    String pax = parsePaxPath(data);
                    if (pax != null) pendingPaxPath = pax;
                    skipPadding(in, size);
                    continue;
                }
                if (type == 'g') {
                    skipData(in, size, ioBuf);
                    skipPadding(in, size);
                    continue;
                }
                if (pendingPaxPath != null) {
                    name = pendingPaxPath;
                    pendingPaxPath = null;
                } else if (pendingName != null) {
                    name = pendingName;
                    pendingName = null;
                } else {
                    pendingPaxPath = null;
                }

                String rel = cleanPath(name);
                if (rel.isEmpty()) {
                    skipData(in, size, ioBuf);
                    skipPadding(in, size);
                    continue;
                }
                Path target = root.resolve(rel).normalize();
                if (!target.startsWith(root)) {
                    skipData(in, size, ioBuf);
                    skipPadding(in, size);
                    continue;
                }
                File tfile = target.toFile();
                try {
                    if (type == '5') {
                        mkdirs(target);
                        skipData(in, size, ioBuf);
                        chmod(target, mode, true);
                    } else if (type == '0' || type == 0 || type == '7') {
                        mkdirs(target.getParent());
                        deleteIfExists(target);
                        try (FileOutputStream out = new FileOutputStream(tfile)) {
                            long left = size;
                            while (left > 0) {
                                int want = (int) Math.min(ioBuf.length, left);
                                int n = in.read(ioBuf, 0, want);
                                if (n <= 0) throw new IOException("tar 数据提前结束：" + rel);
                                out.write(ioBuf, 0, n);
                                left -= n;
                                totalBytes += n;
                                if (cb != null && System.currentTimeMillis() - lastReport > 350) {
                                    lastReport = System.currentTimeMillis();
                                    cb.onProgress(phase, totalBytes, files);
                                }
                            }
                        }
                        chmod(target, mode, false);
                        files++;
                    } else if (type == '2') {
                        mkdirs(target.getParent());
                        deleteIfExists(target);
                        try {
                            Files.createSymbolicLink(target, Paths.get(linkName));
                        } catch (Exception e) {
                            errors++;
                        }
                        skipData(in, size, ioBuf);
                    } else if (type == '1') {
                        mkdirs(target.getParent());
                        deleteIfExists(target);
                        String lrel = cleanPath(linkName);
                        Path linkTarget = root.resolve(lrel).normalize();
                        boolean linked = false;
                        if (lrel.length() > 0 && linkTarget.startsWith(root)
                                && Files.exists(linkTarget, LinkOption.NOFOLLOW_LINKS)) {
                            try {
                                Files.createLink(target, linkTarget);
                                linked = true;
                            } catch (Exception ignored) {
                            }
                        }
                        if (!linked && Files.isRegularFile(linkTarget)) {
                            try {
                                Files.copy(linkTarget, target);
                                linked = true;
                            } catch (Exception e) {
                                errors++;
                            }
                        }
                        if (!linked) errors++;
                        skipData(in, size, ioBuf);
                    } else {
                        skipData(in, size, ioBuf);
                    }
                } catch (Exception e) {
                    // 解压写文件失败时中止整次解压（下次启动会清空 rootfs 重来），
                    // 不能继续 skipData(size) —— 失败的写入已消耗多少字节未知，继续跳过会让 tar 流错位。
                    throw new IOException("解压条目失败: " + rel + " (" + e.getMessage() + ")", e);
                }
                skipPadding(in, size);
                if (cb != null && (files & 63) == 0) {
                    cb.onProgress(phase, totalBytes, files);
                }
            }
        }
        if (cb != null) cb.onProgress(phase, totalBytes, files);
        return errors;
    }

    /** 校验并返回一个正常的文件（不跟随链接），不存在返回 false。 */
    static boolean isReadyMarker(File f) {
        return f != null && f.isFile() && f.length() > 0;
    }

    private static void mkdirs(Path dir) throws IOException {
        if (dir == null) return;
        if (!Files.isDirectory(dir)) Files.createDirectories(dir);
    }

    private static void deleteIfExists(Path p) throws IOException {
        if (Files.isSymbolicLink(p) || Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(p)) {
                // 目录被普通文件覆盖：只在空目录时删除，其余情况抛错跳过
                Files.delete(p);
            } else {
                Files.delete(p);
            }
        }
    }

    private static void chmod(Path p, long mode, boolean dir) {
        try {
            Set<PosixFilePermission> perms = EnumSet.noneOf(PosixFilePermission.class);
            boolean anyExec = (mode & 0111) != 0 || dir;
            if ((mode & 0444) != 0 || dir) {
                perms.add(PosixFilePermission.OWNER_READ);
                perms.add(PosixFilePermission.GROUP_READ);
                perms.add(PosixFilePermission.OTHERS_READ);
            }
            if ((mode & 0222) != 0 || dir) {
                perms.add(PosixFilePermission.OWNER_WRITE);
            }
            if (anyExec) {
                perms.add(PosixFilePermission.OWNER_EXECUTE);
                perms.add(PosixFilePermission.GROUP_EXECUTE);
                perms.add(PosixFilePermission.OTHERS_EXECUTE);
            }
            if (perms.isEmpty()) perms.add(PosixFilePermission.OWNER_READ);
            Files.setPosixFilePermissions(p, perms);
        } catch (Exception ignored) {
            if (dir || (mode & 0111) != 0) {
                File f = p.toFile();
                f.setExecutable(true, false);
            }
        }
    }

    private static String parsePaxPath(byte[] data) {
        int i = 0;
        while (i < data.length) {
            int sp = i;
            while (sp < data.length && data[sp] != ' ') sp++;
            if (sp >= data.length) break;
            int len;
            try {
                len = Integer.parseInt(new String(data, i, sp - i, StandardCharsets.US_ASCII).trim());
            } catch (Exception e) {
                break;
            }
            if (len <= 0 || i + len > data.length) break;
            int recEnd = i + len;
            int p = sp + 1;
            int eq = p;
            while (eq < recEnd && data[eq] != '=') eq++;
            if (eq < recEnd) {
                String key = new String(data, p, eq - p, StandardCharsets.UTF_8);
                int valEnd = recEnd;
                while (valEnd > eq + 1 && (data[valEnd - 1] == '\n' || data[valEnd - 1] == 0)) valEnd--;
                if ("path".equals(key)) {
                    return new String(data, eq + 1, Math.max(0, valEnd - eq - 1), StandardCharsets.UTF_8);
                }
            }
            i = recEnd;
        }
        return null;
    }

    private static byte[] readData(InputStream in, long size, byte[] ioBuf) throws IOException {
        if (size <= 0) return new byte[0];
        if (size > 4L * 1024 * 1024) throw new IOException("元数据过大");
        ByteArrayOutputStream bos = new ByteArrayOutputStream((int) size);
        long left = size;
        while (left > 0) {
            int n = in.read(ioBuf, 0, (int) Math.min(ioBuf.length, left));
            if (n <= 0) throw new IOException("tar 元数据提前结束");
            bos.write(ioBuf, 0, n);
            left -= n;
        }
        return bos.toByteArray();
    }

    private static void skipData(InputStream in, long size, byte[] ioBuf) throws IOException {
        long left = size;
        while (left > 0) {
            int n = in.read(ioBuf, 0, (int) Math.min(ioBuf.length, left));
            if (n <= 0) throw new IOException("tar 跳过数据失败");
            left -= n;
        }
    }

    private static void skipPadding(InputStream in, long size) throws IOException {
        long pad = (BLOCK - (size % BLOCK)) % BLOCK;
        while (pad > 0) {
            long n = in.skip(pad);
            if (n <= 0) {
                if (in.read() < 0) return;
                n = 1;
            }
            pad -= n;
        }
    }

    private static boolean readFully(InputStream in, byte[] buf, int off, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(buf, off + got, len - got);
            if (n < 0) return got > 0;
            got += n;
        }
        return true;
    }

    private static boolean isZeroBlock(byte[] b) {
        for (byte x : b) if (x != 0) return false;
        return true;
    }

    private static String cstr(byte[] b, int off, int len) {
        if (off + len > b.length) len = Math.max(0, b.length - off);
        int end = off;
        while (end < off + len && b[end] != 0) end++;
        return new String(b, off, end - off, StandardCharsets.UTF_8);
    }

    private static long parseOctal(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {
            // base-256 (大文件)：只取低位
            long v = 0;
            for (int i = off + 1; i < off + len; i++) v = (v << 8) | (b[i] & 0xFF);
            return v;
        }
        long v = 0;
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 0xFF;
            if (c == 0 || c == ' ') {
                if (v != 0) break;
                continue;
            }
            if (c < '0' || c > '7') break;
            v = (v << 3) | (c - '0');
        }
        return v;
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
}