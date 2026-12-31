package com.schvinkk.kkgo.mobile;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/**
 * 纯 Java 流式 tar.gz 写入器，用于 KK Go 手机版「数据与备份」：
 *   · 只写普通文件与元数据（跳过符号链接/设备，避免备份环路与越权）；
 *   · 超长路径自动使用 GNU LongLink（TarGzExtractor 与 GNU tar 均可正确读取）；
 *   · 不依赖任何第三方库，可在桌面 JVM 上独立做单元测试。
 */
final class TarGzWriter implements Closeable {

    interface Progress {
        void onBytes(long bytes, int files);
    }

    private static final int BLOCK = 512;
    private static final int BUF = 64 * 1024;
    private int paxSeq = 0;

    private final OutputStream out;
    private final byte[] buf = new byte[BUF];
    private final byte[] zeroBlock = new byte[BLOCK];
    private Progress progress;
    private long totalBytes;
    private int files;
    private long lastReportBytes;
    private long lastReportTime;
    private boolean closed;

    TarGzWriter(File dest, Progress progress) throws IOException {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建备份目录: " + parent.getAbsolutePath());
        }
        this.out = new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(dest), BUF), BUF);
        this.progress = progress;
    }

    void addMeta(String name, byte[] content) throws IOException {
        writeHeader(name, '0', content.length, 0644, System.currentTimeMillis() / 1000L);
        out.write(content);
        pad(content.length);
        files++;
        totalBytes += content.length;
        report(false);
    }

    void addFile(String archivePath, File file) throws IOException {
        if (file == null || !file.isFile()) return;
        long len = file.length();
        int mode = file.canExecute() ? 0755 : 0644;
        long mtime = file.lastModified() / 1000L;
        writeHeader(archivePath, '0', len, mode, mtime);
        try (InputStream in = new FileInputStream(file)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                totalBytes += n;
                report(false);
            }
        }
        pad(len);
        files++;
        report(false);
    }

    private void writeHeader(String name, char type, long size, int mode, long mtime) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        boolean ascii = true;
        for (byte b : nameBytes) if ((b & 0x80) != 0) { ascii = false; break; }
        boolean needPax = nameBytes.length > 100 || !ascii;
        if (needPax) {
            writePaxPath(name);
        }
        byte[] h = new byte[BLOCK];
        byte[] headerName = needPax ? ("PaxFile" + (++paxSeq)).getBytes(StandardCharsets.US_ASCII)
                : nameBytes;
        if (headerName.length > 100) headerName = truncate(headerName, 100);
        putBytes(h, 0, 100, headerName);
        octal(h, 100, 8, mode & 07777);
        octal(h, 108, 8, 0);          // uid
        octal(h, 116, 8, 0);          // gid
        octal(h, 124, 12, size);
        octal(h, 136, 12, mtime);
        for (int i = 148; i < 156; i++) h[i] = ' '; // checksum placeholder
        h[156] = (byte) type;
        putBytes(h, 257, 8, "ustar".getBytes(StandardCharsets.US_ASCII));
        h[263] = '0'; h[264] = '0';
        putBytes(h, 265, 32, "root".getBytes(StandardCharsets.US_ASCII));
        putBytes(h, 297, 32, "root".getBytes(StandardCharsets.US_ASCII));
        long sum = 0;
        for (byte b : h) sum += (b & 0xFF);
        octal(h, 148, 8, sum);
        out.write(h);
    }

    /** PAX 扩展头（type 'x'）：UTF-8 路径与超长路径交给标准 path 记录，GNU tar / bsdtar / 7-Zip / 本 App 均可识别。 */
    private void writePaxPath(String name) throws IOException {
        byte[] value = name.getBytes(StandardCharsets.UTF_8);
        byte[] key = " path=".getBytes(StandardCharsets.US_ASCII);
        int bodyLen = value.length + 1; // '=' + value + '\n'
        int len = key.length + bodyLen;
        int total = len;
        int digits = Integer.toString(total).length();
        if (digits != Integer.toString(total + digits).length()) digits++;
        total = len + digits;
        byte[] rec = new byte[total];
        int p = 0;
        byte[] num = Integer.toString(total).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(num, 0, rec, p, num.length); p += num.length;
        rec[p++] = ' ';
        rec[p++] = 'p'; rec[p++] = 'a'; rec[p++] = 't'; rec[p++] = 'h'; rec[p++] = '=';
        System.arraycopy(value, 0, rec, p, value.length); p += value.length;
        rec[p] = '\n';

        byte[] h = new byte[BLOCK];
        putBytes(h, 0, 100, ("./PaxHeaders.0/kkgo" + (++paxSeq)).getBytes(StandardCharsets.US_ASCII));
        octal(h, 100, 8, 0644);
        octal(h, 108, 8, 0);
        octal(h, 116, 8, 0);
        octal(h, 124, 12, rec.length);
        octal(h, 136, 12, System.currentTimeMillis() / 1000L);
        for (int i = 148; i < 156; i++) h[i] = ' ';
        h[156] = 'x';
        putBytes(h, 257, 8, "ustar".getBytes(StandardCharsets.US_ASCII));
        h[263] = '0'; h[264] = '0';
        putBytes(h, 265, 32, "root".getBytes(StandardCharsets.US_ASCII));
        putBytes(h, 297, 32, "root".getBytes(StandardCharsets.US_ASCII));
        long sum = 0;
        for (byte b : h) sum += (b & 0xFF);
        octal(h, 148, 8, sum);
        out.write(h);
        out.write(rec);
        pad(rec.length);
    }

    private void pad(long size) throws IOException {
        int rem = (int) (size % BLOCK);
        if (rem != 0) out.write(zeroBlock, 0, BLOCK - rem);
    }

    private static void putBytes(byte[] dst, int off, int len, byte[] src) {
        System.arraycopy(src, 0, dst, off, Math.min(len, src.length));
    }

    private static byte[] truncate(byte[] src, int len) {
        byte[] out = new byte[len];
        System.arraycopy(src, 0, out, 0, len);
        return out;
    }

    /** 八进制 ASCII 数字，遵循 tar 末尾 NUL 约定（GNU/PAX 均兼容）。 */
    private static void octal(byte[] dst, int off, int len, long value) {
        String s = Long.toOctalString(Math.max(0, value));
        int digits = len - 1;
        if (s.length() > digits) s = s.substring(s.length() - digits);
        for (int i = 0; i < digits - s.length(); i++) dst[off + i] = '0';
        for (int i = 0; i < s.length(); i++) dst[off + digits - s.length() + i] = (byte) s.charAt(i);
        dst[off + len - 1] = 0;
    }

    private void report(boolean force) {
        if (progress == null) return;
        long now = System.nanoTime();
        if (force || totalBytes - lastReportBytes >= 1024 * 1024 || now - lastReportTime > 250_000_000L) {
            lastReportBytes = totalBytes;
            lastReportTime = now;
            progress.onBytes(totalBytes, files);
        }
    }

    void flushProgress() {
        report(true);
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            out.write(zeroBlock);
            out.write(zeroBlock);
            out.flush();
        } finally {
            out.close();
        }
    }
}
