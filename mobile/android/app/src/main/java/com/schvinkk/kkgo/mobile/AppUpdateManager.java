package com.schvinkk.kkgo.mobile;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KK Go 手机版自更新：检查 GitHub Release、定位最新手机版 APK、SHA-256 校验。
 *
 * 注意：GitHub Release 的 tag 是电脑版版本号（例如 v3.13.0），手机版版本号在 APK 文件名里
 * （KKGo-Mobile-2.3.0.apk）。所以必须从资产文件名解析手机版版本，不能拿 Release tag 直接比。
 *
 * 检查通道（按顺序自动回退）：
 *   1) GitHub Releases API（/releases?per_page=10，从新到旧找第一个带手机版 APK 的 Release）；
 *   2) 国内 CDN 更新清单 update.json（cdn.jsdelivr.net / gcore.jsdelivr.net，国内网络更稳、更快）；
 *   3) releases.atom + expanded_assets 页面。
 * 下载通道：优先 GitHub 直连；失败时自动切换 gh-proxy.com / ghproxy.net 镜像，最终均用 SHA-256 校验。
 */
final class AppUpdateManager {

    static final String REPO = "schvinkk/KK-GO-DSH-Desktop";
    static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases";
    private static final String API_RELEASES = "https://api.github.com/repos/" + REPO + "/releases?per_page=10";
    private static final String ATOM_URL = "https://github.com/" + REPO + "/releases.atom";
    private static final String EXPANDED_URL = "https://github.com/" + REPO + "/releases/expanded_assets/";
    private static final String TAG_PAGE_URL = "https://github.com/" + REPO + "/releases/tag/";
    private static final String[] MANIFEST_URLS = new String[]{
            "https://cdn.jsdelivr.net/gh/" + REPO + "@main/update.json",
            "https://gcore.jsdelivr.net/gh/" + REPO + "@main/update.json"
    };
    private static final String[] DOWNLOAD_MIRRORS = new String[]{
            "https://gh-proxy.com/",
            "https://ghproxy.net/"
    };

    private static final Pattern APK_NAME = Pattern.compile("^KKGo-Mobile-(\\d+(?:\\.\\d+)*)\\.apk$", Pattern.CASE_INSENSITIVE);
    private static final Pattern APK_HREF = Pattern.compile("href=\"([^\"]*?KKGo-Mobile-(\\d+(?:\\.\\d+)*)\\.apk)\"");
    private static final Pattern SHA_HREF = Pattern.compile("href=\"([^\"]*?KKGo-Mobile-[^\"]*?\\.apk\\.sha256)\"");

    static final class UpdateInfo {
        String tag = "";
        String mobileVersion = "";
        String name = "";
        String notes = "";
        String pageUrl = RELEASES_PAGE;
        String publishedAt = "";
        String apkName = "";
        String apkUrl = "";
        String shaUrl = "";
        String sha256 = "";
        long apkSize = 0;
        String source = "";
    }

    private AppUpdateManager() {
    }

    /** 阻塞网络调用，请放到后台线程执行。 */
    static UpdateInfo fetchLatest(Context ctx, String currentVersion) throws IOException {
        String apiError = null;
        try {
            String json = httpGet(API_RELEASES, "application/vnd.github+json", 10000, 18000);
            UpdateInfo fromApi = parseApi(json);
            if (fromApi != null) return fromApi;
            apiError = "API 返回的 Release 中没有手机版 APK";
        } catch (Exception e) {
            apiError = shortErr(e);
        }
        String manifestError = null;
        try {
            UpdateInfo fromManifest = fetchViaManifest();
            if (fromManifest != null) return fromManifest;
            manifestError = "更新清单无手机版信息";
        } catch (Exception e) {
            manifestError = shortErr(e);
        }
        try {
            UpdateInfo fromAtom = fetchViaAtom();
            if (fromAtom != null) return fromAtom;
            throw new IOException("发布页里没有找到手机版 APK");
        } catch (Exception e2) {
            throw new IOException("GitHub API: " + apiError + "；CDN 清单: " + manifestError + "；发布页回退: " + shortErr(e2));
        }
    }

    /** 国内 CDN 更新清单（仓库根目录 update.json，由发布脚本随版本更新）。 */
    private static UpdateInfo fetchViaManifest() throws Exception {
        Exception last = null;
        for (String url : MANIFEST_URLS) {
            try {
                String json = httpGet(url, "application/json", 8000, 12000);
                UpdateInfo u = parseManifest(json);
                if (u != null) return u;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("更新清单为空");
    }

    private static UpdateInfo parseManifest(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject m = root.optJSONObject("mobile");
        if (m == null) return null;
        String ver = m.optString("version", "").trim();
        String apkUrl = m.optString("url", "").trim();
        if (ver.isEmpty() || apkUrl.isEmpty()) return null;
        UpdateInfo u = new UpdateInfo();
        u.mobileVersion = ver;
        u.tag = m.optString("tag", "").trim();
        u.name = m.optString("name", "KK Go 手机版 v" + ver);
        u.notes = m.optString("notes", "");
        u.pageUrl = m.optString("page_url", RELEASES_PAGE);
        u.publishedAt = m.optString("published_at", "");
        u.apkName = m.optString("apk", "KKGo-Mobile-" + ver + ".apk");
        u.apkUrl = apkUrl;
        u.sha256 = m.optString("sha256", "").trim().toLowerCase(Locale.US);
        u.shaUrl = m.optString("sha256_url", "");
        u.apkSize = m.optLong("size", 0);
        u.source = "国内 CDN 更新清单";
        return u;
    }

    /** 下载候选地址：GitHub 直连优先，失败后自动切国内加速镜像（最终仍会校验 SHA-256）。 */
    static List<String> downloadCandidates(String apkUrl) {
        List<String> list = new ArrayList<>();
        if (apkUrl == null || apkUrl.trim().isEmpty()) return list;
        String u = apkUrl.trim();
        list.add(u);
        if (u.contains("github.com/") && u.contains("/releases/download/")) {
            for (String m : DOWNLOAD_MIRRORS) {
                String mirror = m + u;
                if (!list.contains(mirror)) list.add(mirror);
            }
        }
        return list;
    }

    /** 解析 /releases 数组：从新到旧找第一个带 KKGo-Mobile-<version>.apk 的 Release。 */
    private static UpdateInfo parseApi(String json) throws Exception {
        JSONArray arr = new JSONArray(json);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject rel = arr.optJSONObject(i);
            if (rel == null) continue;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets == null) continue;
            List<JSONObject> list = new ArrayList<>();
            for (int j = 0; j < assets.length(); j++) {
                JSONObject a = assets.optJSONObject(j);
                if (a != null) list.add(a);
            }
            JSONObject apk = null;
            String ver = null;
            for (JSONObject a : list) {
                String n = a.optString("name", "");
                Matcher m = APK_NAME.matcher(n);
                // 同一个 Release 里可能同时存在多个手机版 APK（例如后续补传修复版），必须取版本号最大的那个
                if (m.matches() && (ver == null || isNewer(m.group(1), ver))) {
                    apk = a;
                    ver = m.group(1);
                }
            }
            if (apk == null || ver == null) continue;
            String apkName = apk.optString("name", "");
            String shaUrl = "";
            for (JSONObject a : list) {
                String n = a.optString("name", "");
                if (n.equalsIgnoreCase(apkName + ".sha256")) {
                    shaUrl = a.optString("browser_download_url", "");
                    break;
                }
            }
            UpdateInfo u = new UpdateInfo();
            u.tag = rel.optString("tag_name", "");
            u.mobileVersion = ver;
            u.name = rel.optString("name", "KK Go " + u.tag);
            u.notes = rel.optString("body", "");
            u.pageUrl = rel.optString("html_url", RELEASES_PAGE);
            u.publishedAt = rel.optString("published_at", "");
            u.apkName = apkName;
            u.apkUrl = apk.optString("browser_download_url", "");
            u.apkSize = apk.optLong("size", 0);
            u.shaUrl = shaUrl;
            u.source = "GitHub API";
            if (u.apkUrl.isEmpty()) continue;
            return u;
        }
        return null;
    }

    /** 回退通道：releases.atom 取最新 Release，再抓 expanded_assets 资产列表解析手机版 APK。 */
    private static UpdateInfo fetchViaAtom() throws Exception {
        String xml = httpGet(ATOM_URL, "application/atom+xml", 10000, 15000);
        Matcher em = Pattern.compile("<entry[^>]*>([\\s\\S]*?)</entry>").matcher(xml);
        if (!em.find()) return null;
        String entry = em.group(1);
        String title = firstGroup(entry, "<title[^>]*>([\\s\\S]*?)</title>");
        String link = firstGroup(entry, "<link[^>]*href=\"([^\"]+)\"");
        String content = firstGroup(entry, "<content[^>]*>([\\s\\S]*?)</content>");
        String updated = firstGroup(entry, "<updated>([^<]+)</updated>");

        String tag = "";
        int ti = link.indexOf("/releases/tag/");
        if (ti >= 0) tag = link.substring(ti + "/releases/tag/".length());
        if (tag.isEmpty()) {
            Matcher vm = Pattern.compile("v?(\\d+(?:\\.\\d+)+)").matcher(title);
            if (vm.find()) tag = "v" + vm.group(1);
        }
        if (tag.isEmpty()) return null;
        tag = tag.replace("&amp;", "&").trim();

        String apkRel = null, shaRel = null, ver = null;
        String html = null;
        try {
            html = httpGet(EXPANDED_URL + tag, "text/html", 10000, 15000);
        } catch (Exception ignored) {
        }
        if (html != null) {
            Matcher am = APK_HREF.matcher(html);
            while (am.find()) {
                String cand = am.group(2);
                if (ver == null || isNewer(cand, ver)) {
                    apkRel = am.group(1);
                    ver = cand;
                }
            }
            if (ver != null) {
                Matcher sm = SHA_HREF.matcher(html);
                while (sm.find()) {
                    if (sm.group(1).contains("KKGo-Mobile-" + ver + ".apk.sha256")) {
                        shaRel = sm.group(1);
                        break;
                    }
                }
            }
        }
        if (apkRel == null) {
            // 再试一次 Release 详情页 HTML
            try {
                String page = httpGet(TAG_PAGE_URL + tag, "text/html", 10000, 15000);
                Matcher am = APK_HREF.matcher(page);
                while (am.find()) {
                    String cand = am.group(2);
                    if (ver == null || isNewer(cand, ver)) {
                        apkRel = am.group(1);
                        ver = cand;
                    }
                }
                if (ver != null) {
                    Matcher sm = SHA_HREF.matcher(page);
                    while (sm.find()) {
                        if (sm.group(1).contains("KKGo-Mobile-" + ver + ".apk.sha256")) {
                            shaRel = sm.group(1);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (apkRel == null || ver == null) return null;

        UpdateInfo u = new UpdateInfo();
        u.tag = tag;
        u.mobileVersion = ver;
        u.name = decodeXml(title);
        u.notes = stripHtml(decodeXml(content));
        u.pageUrl = link.isEmpty() ? (TAG_PAGE_URL + tag) : link;
        u.publishedAt = updated;
        u.apkName = "KKGo-Mobile-" + ver + ".apk";
        u.apkUrl = absoluteGithubUrl(apkRel);
        u.shaUrl = shaRel == null ? "" : absoluteGithubUrl(shaRel);
        u.source = "GitHub 发布页（API 回退）";
        return u;
    }

    private static String absoluteGithubUrl(String href) {
        String h = href.replace("&amp;", "&").trim();
        if (h.startsWith("http://") || h.startsWith("https://")) return h;
        if (h.startsWith("/")) return "https://github.com" + h;
        return "https://github.com/" + h;
    }

    static boolean isNewer(String latest, String current) {
        if (latest == null || current == null) return false;
        String[] a = latest.replaceAll("^[vV]", "").split("[^0-9]+");
        String[] b = current.replaceAll("^[vV]", "").split("[^0-9]+");
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = parseIntSafe(i < a.length ? a[i] : "0");
            int y = parseIntSafe(i < b.length ? b[i] : "0");
            if (x != y) return x > y;
        }
        return false;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    static String formatSize(long bytes) {
        if (bytes <= 0) return "大小未知";
        double mb = bytes / 1048576.0;
        if (mb >= 100) return String.format(Locale.US, "%.0f MB", mb);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    /** 下载并解析 .sha256 文本，返回 64 位小写十六进制；失败返回空串。 */
    static String fetchExpectedSha(String shaUrl) {
        if (shaUrl == null || shaUrl.isEmpty()) return "";
        for (String u : downloadCandidates(shaUrl)) {
            try {
                String txt = httpGet(u, "text/plain", 8000, 12000);
                String sha = extractSha(txt);
                if (!sha.isEmpty()) return sha;
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    static String extractSha(String text) {
        if (text == null) return "";
        Matcher m = Pattern.compile("[0-9a-fA-F]{64}").matcher(text);
        return m.find() ? m.group().toLowerCase(Locale.US) : "";
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    static String httpGet(String url, String accept, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "KKGoMobile-UpdateChecker/" + "2.3.0");
            conn.setRequestProperty("Accept", accept == null ? "*/*" : accept);
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            String body = in == null ? "" : readAll(in, 4 * 1024 * 1024);
            if (code < 200 || code >= 300) {
                String snippet = body.length() > 160 ? body.substring(0, 160) : body;
                throw new IOException("HTTP " + code + (snippet.isEmpty() ? "" : (" " + snippet.replace('\n', ' '))));
            }
            return body;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        try {
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > limit) throw new IOException("响应内容过大");
                bos.write(buf, 0, n);
            }
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static String firstGroup(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private static String stripHtml(String s) {
        if (s == null) return "";
        String t = s.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n")
                .replace("</p>", "\n").replace("</li>", "\n").replace("<li>", "· ");
        t = t.replaceAll("<[^>]+>", "");
        return t.replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String decodeXml(String s) {
        if (s == null) return "";
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'").replace("&nbsp;", " ")
                .replace("&amp;", "&");
    }

    static String shortErr(Throwable t) {
        if (t == null) return "未知错误";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) m = t.getClass().getSimpleName();
        return m.trim();
    }
}
