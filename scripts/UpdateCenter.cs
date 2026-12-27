// KK Go Aurora —— 更新中心（原生 WinForms）
// 五个分区：
//   1) 软件更新：检查 GitHub Release、下载新版安装包并静默覆盖安装；
//   2) 内核升级：从 npm 镜像拉取 @deepseek-ai/dsh 版本列表，下载到暂存区、
//      打补丁、替换 app\dsh，服务启动失败自动回滚；
//   3) 项目库：拉取 schvinkk 名下各仓库的最新 Release / 新包，未读高亮 + 标为已读；
//   4) 精选插件：第三方实用插件清单一键安装（随包自带 pnpm）；
//   5) 更新记录：阅读内置更新日志。
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace DshGo
{
    internal delegate bool KernelApplyDelegate(string preparedDshDir, Action<string> report, out string error);
    internal delegate bool RestartServiceDelegate(int timeoutSeconds);

    // ============================================================
    // 数据模型
    // ============================================================
    internal sealed class AssetInfo
    {
        internal string Name;
        internal string Url;
        internal long Size;
    }

    internal sealed class RepoRelease
    {
        internal string Repo;
        internal string Tag;
        internal string Name;
        internal string PublishedAt;
        internal string Notes;
        internal string ReleasePageUrl;
        internal List<AssetInfo> Assets = new List<AssetInfo>();
        internal bool IsNew;
    }

    internal sealed class KernelChoice
    {
        internal string Version;
        internal string Tags;
        public override string ToString() { return Version; }
    }

    internal sealed class CuratedPlugin
    {
        internal string Name;
        internal string Desc;
        internal bool Installed;
        public override string ToString() { return Name; }
    }

    // ============================================================
    // 项目库：GitHub Releases 拉取 + 本地缓存 / 已读记录
    // ============================================================
    internal static class ProjectLibrary
    {
        internal static readonly string[] Repos = new string[]
        {
            "KK-GO-DSH-Desktop",
            "dsh-xiaokai-token-bank",
            "dsh-go-pocket",
            "dsh-lingxi-tabbit-models",
            "dsh-examboost-ai"
        };
        static readonly JavaScriptSerializer Json = new JavaScriptSerializer();
        static readonly object CacheLock = new object();

        static string CachePath { get { return Path.Combine(Program.DataDir, "kkgo-updates-cache.json"); } }

        static Dictionary<string, object> LoadCache()
        {
            try
            {
                if (File.Exists(CachePath))
                {
                    var d = Json.Deserialize<Dictionary<string, object>>(File.ReadAllText(CachePath, Encoding.UTF8));
                    if (d != null) return d;
                }
            }
            catch { }
            var fresh = new Dictionary<string, object>();
            fresh["seen"] = new Dictionary<string, object>();
            fresh["releases"] = new Dictionary<string, object>();
            return fresh;
        }

        static void SaveCache(Dictionary<string, object> cache)
        {
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(CachePath));
                File.WriteAllText(CachePath, Json.Serialize(cache), new UTF8Encoding(false));
            }
            catch { }
        }

        static Dictionary<string, object> SubDict(Dictionary<string, object> root, string key)
        {
            object o;
            var d = root.TryGetValue(key, out o) ? o as Dictionary<string, object> : null;
            if (d == null) { d = new Dictionary<string, object>(); root[key] = d; }
            return d;
        }

        internal static Dictionary<string, string> GetSeen()
        {
            var result = new Dictionary<string, string>();
            lock (CacheLock)
            {
                var seen = SubDict(LoadCache(), "seen");
                foreach (var kv in seen)
                    if (kv.Value != null) result[kv.Key] = Convert.ToString(kv.Value);
            }
            return result;
        }

        internal static void MarkSeen(Dictionary<string, string> updates)
        {
            lock (CacheLock)
            {
                var cache = LoadCache();
                var seen = SubDict(cache, "seen");
                foreach (var kv in updates) seen[kv.Key] = kv.Value;
                SaveCache(cache);
            }
        }

        internal static List<RepoRelease> FetchReleases(string repo, bool force)
        {
            lock (CacheLock)
            {
                var cache = LoadCache();
                var releases = SubDict(cache, "releases");
                object entryObj;
                if (!force && releases.TryGetValue(repo, out entryObj))
                {
                    var entry = entryObj as Dictionary<string, object>;
                    if (entry != null)
                    {
                        object fetchedObj; double fetched = 0;
                        if (entry.TryGetValue("fetched", out fetchedObj)) double.TryParse(Convert.ToString(fetchedObj), out fetched);
                        var age = (DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalSeconds - fetched;
                        if (age >= 0 && age < 600)
                        {
                            var cached = DecodeReleases(repo, entry);
                            if (cached != null) return ApplySeen(cached, SubDict(cache, "seen"));
                        }
                    }
                }
            }

            string url = "https://api.github.com/repos/schvinkk/" + repo + "/releases?per_page=6";
            string json = Aurora.HttpGet(url, 15000, "application/vnd.github+json", null);
            var parsed = ParseReleases(repo, json);
            if (parsed == null) parsed = new List<RepoRelease>();

            lock (CacheLock)
            {
                var cache = LoadCache();
                var releases = SubDict(cache, "releases");
                var entry = new Dictionary<string, object>();
                entry["fetched"] = (DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalSeconds;
                var items = new List<object>();
                foreach (var r in parsed)
                {
                    var d = new Dictionary<string, object>();
                    d["tag"] = r.Tag; d["name"] = r.Name; d["publishedAt"] = r.PublishedAt; d["notes"] = r.Notes; d["page"] = r.ReleasePageUrl;
                    var assets = new List<object>();
                    foreach (var a in r.Assets)
                    {
                        var ad = new Dictionary<string, object>();
                        ad["name"] = a.Name; ad["url"] = a.Url; ad["size"] = a.Size;
                        assets.Add(ad);
                    }
                    d["assets"] = assets.ToArray();
                    items.Add(d);
                }
                entry["items"] = items.ToArray();
                releases[repo] = entry;
                SaveCache(cache);
                return ApplySeen(parsed, SubDict(cache, "seen"));
            }
        }

        static List<RepoRelease> ApplySeen(List<RepoRelease> list, Dictionary<string, object> seen)
        {
            object seenTag;
            string seenStr = seen.TryGetValue(list.Count > 0 ? list[0].Repo : "", out seenTag) && seenTag != null ? Convert.ToString(seenTag) : null;
            foreach (var r in list)
                r.IsNew = seenStr == null || !string.Equals(seenStr, r.Tag, StringComparison.OrdinalIgnoreCase);
            return list;
        }

        static List<RepoRelease> DecodeReleases(string repo, Dictionary<string, object> entry)
        {
            try
            {
                var result = new List<RepoRelease>();
                object itemsObj;
                var items = entry.TryGetValue("items", out itemsObj) ? itemsObj as object[] : null;
                if (items == null) return result;
                foreach (var it in items)
                {
                    var d = it as Dictionary<string, object>;
                    if (d == null) continue;
                    var r = new RepoRelease();
                    r.Repo = repo;
                    r.Tag = Str(d, "tag"); r.Name = Str(d, "name"); r.PublishedAt = Str(d, "publishedAt");
                    r.Notes = Str(d, "notes"); r.ReleasePageUrl = Str(d, "page");
                    object assetsObj;
                    var assets = d.TryGetValue("assets", out assetsObj) ? assetsObj as object[] : null;
                    if (assets != null)
                    {
                        foreach (var ao in assets)
                        {
                            var ad = ao as Dictionary<string, object>;
                            if (ad == null) continue;
                            long size = 0; object so;
                            if (ad.TryGetValue("size", out so) && so != null) long.TryParse(Convert.ToString(so), out size);
                            r.Assets.Add(new AssetInfo { Name = Str(ad, "name"), Url = Str(ad, "url"), Size = size });
                        }
                    }
                    result.Add(r);
                }
                return result;
            }
            catch { return null; }
        }

        static string Str(Dictionary<string, object> d, string key)
        {
            object o;
            return d.TryGetValue(key, out o) && o != null ? Convert.ToString(o) : "";
        }

        static List<RepoRelease> ParseReleases(string repo, string json)
        {
            var result = new List<RepoRelease>();
            var arr = Json.DeserializeObject(json) as object[];
            if (arr == null) return result;
            foreach (var o in arr)
            {
                var d = o as Dictionary<string, object>;
                if (d == null) continue;
                object draftObj;
                if (d.TryGetValue("draft", out draftObj) && draftObj is bool && (bool)draftObj) continue;
                var r = new RepoRelease();
                r.Repo = repo;
                r.Tag = Str(d, "tag_name");
                r.Name = Str(d, "name");
                r.PublishedAt = Str(d, "published_at");
                r.Notes = Str(d, "body");
                r.ReleasePageUrl = Str(d, "html_url");
                if (string.IsNullOrEmpty(r.ReleasePageUrl))
                    r.ReleasePageUrl = "https://github.com/schvinkk/" + repo + "/releases/tag/" + r.Tag;
                object assetsObj;
                var assets = d.TryGetValue("assets", out assetsObj) ? assetsObj as object[] : null;
                if (assets != null)
                {
                    foreach (var ao in assets)
                    {
                        var ad = ao as Dictionary<string, object>;
                        if (ad == null) continue;
                        long size = 0; object so;
                        if (ad.TryGetValue("size", out so) && so != null) long.TryParse(Convert.ToString(so), out size);
                        r.Assets.Add(new AssetInfo
                        {
                            Name = Str(ad, "name"),
                            Url = Str(ad, "browser_download_url"),
                            Size = size
                        });
                    }
                }
                result.Add(r);
            }
            return result;
        }
    }

    // ============================================================
    // 内核目录：npm 镜像版本列表 + 升级引擎
    // ============================================================
    internal static class KernelCatalog
    {
        internal static List<KernelChoice> Fetch()
        {
            string json = Aurora.HttpGet("https://registry.npmmirror.com/@deepseek-ai/dsh", 15000, "application/json", null);
            var ser = new JavaScriptSerializer();
            var root = ser.Deserialize<Dictionary<string, object>>(json);
            var tagByVersion = new Dictionary<string, List<string>>();
            object tagsObj;
            var tags = root != null && root.TryGetValue("dist-tags", out tagsObj) ? tagsObj as Dictionary<string, object> : null;
            if (tags != null)
            {
                foreach (var kv in tags)
                {
                    string v = Convert.ToString(kv.Value);
                    if (string.IsNullOrEmpty(v)) continue;
                    if (!tagByVersion.ContainsKey(v)) tagByVersion[v] = new List<string>();
                    tagByVersion[v].Add(kv.Key);
                }
            }
            object versionsObj;
            var versions = root != null && root.TryGetValue("versions", out versionsObj) ? versionsObj as Dictionary<string, object> : null;
            var list = new List<KernelChoice>();
            if (versions != null)
            {
                foreach (var kv in versions.Keys)
                {
                    if (string.IsNullOrEmpty(kv)) continue;
                    var kc = new KernelChoice();
                    kc.Version = kv;
                    List<string> t;
                    kc.Tags = tagByVersion.TryGetValue(kv, out t) ? string.Join("/", t.ToArray()) : "";
                    list.Add(kc);
                }
            }
            list.Sort(delegate (KernelChoice a, KernelChoice b) { return CompareVersion(b.Version, a.Version); });
            return list;
        }

        internal static int CompareVersion(string a, string b)
        {
            try
            {
                string[] ap = SplitPre(a), bp = SplitPre(b);
                string[] an = ap[0].Split('.'), bn = bp[0].Split('.');
                for (int i = 0; i < Math.Max(an.Length, bn.Length); i++)
                {
                    int x = i < an.Length ? ParseInt(an[i]) : 0;
                    int y = i < bn.Length ? ParseInt(bn[i]) : 0;
                    if (x != y) return x.CompareTo(y);
                }
                bool apre = ap.Length > 1 && ap[1].Length > 0;
                bool bpre = bp.Length > 1 && bp[1].Length > 0;
                if (!apre && !bpre) return 0;
                if (!apre) return 1;
                if (!bpre) return -1;
                string[] ai = ap[1].Split('.'), bi = bp[1].Split('.');
                for (int i = 0; i < Math.Max(ai.Length, bi.Length); i++)
                {
                    if (i >= ai.Length) return -1;
                    if (i >= bi.Length) return 1;
                    int ax, bx;
                    bool anx = int.TryParse(ai[i], out ax), bnx = int.TryParse(bi[i], out bx);
                    if (anx && bnx) { if (ax != bx) return ax.CompareTo(bx); }
                    else { int c = string.CompareOrdinal(ai[i], bi[i]); if (c != 0) return c; }
                }
                return 0;
            }
            catch { return string.CompareOrdinal(a, b); }
        }

        static string[] SplitPre(string v)
        {
            int idx = v.IndexOf('-');
            if (idx < 0) return new string[] { v };
            return new string[] { v.Substring(0, idx), v.Substring(idx + 1) };
        }

        static int ParseInt(string s)
        {
            int n;
            return int.TryParse(s, out n) ? n : 0;
        }
    }

    internal static class ProcessRunner
    {
        /// <summary>写一个临时 .cmd 执行（绕开 .NET 环境变量字典重复键缺陷），返回退出码。</summary>
        internal static int RunCmd(string lines, string workDir, string logFile, int timeoutMs, out string tail)
        {
            tail = "";
            string script = Path.Combine(Program.AppDir, ".kkgo", "kkgo-task-" + Guid.NewGuid().ToString("N").Substring(0, 8) + ".cmd");
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(script));
                File.WriteAllText(script, "@echo off\r\nchcp 65001 >nul\r\n" + lines + "\r\nexit /b %ERRORLEVEL%\r\n", new UTF8Encoding(false));
                var psi = new ProcessStartInfo("cmd.exe", "/c \"" + script + "\"");
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.WorkingDirectory = workDir;
                using (var p = Process.Start(psi))
                {
                    if (p == null) return -1;
                    if (!p.WaitForExit(timeoutMs))
                    {
                        try { p.Kill(); } catch { }
                        tail = "命令超时（" + (timeoutMs / 1000) + " 秒）";
                        return -2;
                    }
                    tail = ReadTail(logFile, 1400);
                    return p.ExitCode;
                }
            }
            catch (Exception ex)
            {
                tail = ex.Message;
                return -1;
            }
            finally
            {
                try { File.Delete(script); } catch { }
            }
        }

        internal static string ReadTail(string file, int chars)
        {
            try
            {
                if (!File.Exists(file)) return "";
                string t = File.ReadAllText(file, Encoding.UTF8);
                return t.Length > chars ? t.Substring(t.Length - chars) : t;
            }
            catch { return ""; }
        }
    }

    internal static class KernelUpgradeEngine
    {
        internal static string StagingRoot { get { return Path.Combine(Program.AppDir, ".kkgo", "kernel-staging"); } }

        /// <summary>下载新版内核并准备成可直接替换 app\dsh 的目录；失败返回 null 并给出原因。</summary>
        internal static string Prepare(string version, Action<string> report, out string error)
        {
            error = null;
            try
            {
                Program.Log("内核升级: 开始准备 " + version);
                string node = Path.Combine(Program.AppDir, "runtime", "node.exe");
                string npmCli = Path.Combine(Program.AppDir, "runtime", "node_modules", "npm", "bin", "npm-cli.js");
                if (!File.Exists(node) || !File.Exists(npmCli))
                {
                    error = "安装包缺少内置 npm 运行时，请重新安装 KK Go 3.2.0+ 完整版。";
                    return null;
                }
                string staging = StagingRoot;
                try { if (Directory.Exists(staging)) Directory.Delete(staging, true); } catch { }
                Directory.CreateDirectory(staging);

                report("正在从镜像站下载 @deepseek-ai/dsh@" + version + " …（约 3-6 分钟，请保持网络畅通）");
                string log = Path.Combine(staging, "npm-install.log");
                string lines =
                    "set \"NODE_OPTIONS=\"\r\n" +
                    "set \"NODE_PATH=\"\r\n" +
                    "set \"KKGO_PNPM_CMD=\"\r\n" +
                    "\"" + node + "\" \"" + npmCli + "\" install --prefix \"" + staging + "\" \"@deepseek-ai/dsh@" + version + "\" " +
                    "--registry=https://registry.npmmirror.com --no-audit --no-fund --loglevel=error > \"" + log + "\" 2>&1\r\n";
                string tail;
                int exit = ProcessRunner.RunCmd(lines, staging, log, 15 * 60 * 1000, out tail);
                if (exit != 0)
                {
                    error = "下载安装内核失败（exit=" + exit + "）：\n" + tail;
                    return null;
                }
                string npmNm = Path.Combine(staging, "node_modules");
                string newMainSrc = Path.Combine(npmNm, "@deepseek-ai", "dsh");
                string installedVersion = ReadJsonVersion(Path.Combine(newMainSrc, "package.json"));
                if (!string.Equals(installedVersion, version, StringComparison.OrdinalIgnoreCase))
                {
                    error = "下载的版本不符：期望 " + version + "，实际 " + (installedVersion ?? "未知");
                    return null;
                }

                report("正在整理新版内核文件…");
                string newDsh = Path.Combine(staging, "new-dsh");
                if (Directory.Exists(newDsh)) Directory.Delete(newDsh, true);
                CopyDir(newMainSrc, newDsh, true);
                Directory.Move(npmNm, Path.Combine(newDsh, "node_modules"));

                // 注入 KK Go 品牌插件（从当前安装复制），并登记为安装域依赖
                string oldBrand = Path.Combine(Program.AppDir, "dsh", "node_modules", "@deepseek-ai", "dsh-client-ui-brand-kkgo");
                string newBrand = Path.Combine(newDsh, "node_modules", "@deepseek-ai", "dsh-client-ui-brand-kkgo");
                if (Directory.Exists(oldBrand))
                {
                    if (Directory.Exists(newBrand)) Directory.Delete(newBrand, true);
                    CopyDir(oldBrand, newBrand, false);
                }
                string brandVer = "3.3.0";
                string brandPkg = Path.Combine(newBrand, "package.json");
                if (File.Exists(brandPkg))
                {
                    var v = ReadJsonVersion(brandPkg);
                    if (!string.IsNullOrEmpty(v)) brandVer = v;
                }
                InjectBrandDependency(Path.Combine(newDsh, "package.json"), brandVer);

                // 打运行时自愈补丁（BOM 容错 / pnpm 默认命令等）
                string patchJs = Path.Combine(Program.AppDir, "tools", "kkgo", "patch-runtime.js");
                if (File.Exists(patchJs))
                {
                    report("正在为新内核打 KK Go 运行时补丁…");
                    string patchLog = Path.Combine(staging, "patch.log");
                    string plines = "set \"NODE_OPTIONS=\"\r\n\"" + node + "\" \"" + patchJs + "\" \"--dsh=" + newDsh + "\" > \"" + patchLog + "\" 2>&1\r\n";
                    string ptail;
                    int pexit = ProcessRunner.RunCmd(plines, staging, patchLog, 60000, out ptail);
                    Program.Log("内核升级: patch-runtime exit=" + pexit + " " + ptail);
                }

                report("正在为新内核应用 KK Go 品牌皮肤…");
                RebrandFrontend(Path.Combine(newDsh, "node_modules"), newDsh);
                return newDsh;
            }
            catch (Exception ex)
            {
                error = ex.Message;
                return null;
            }
        }

        internal static string ReadJsonVersion(string packageJsonPath)
        {
            try
            {
                if (!File.Exists(packageJsonPath)) return null;
                string text = File.ReadAllText(packageJsonPath, Encoding.UTF8).TrimStart('\uFEFF');
                var m = Regex.Match(text, "\"version\"\\s*:\\s*\"([^\"]+)\"");
                return m.Success ? m.Groups[1].Value : null;
            }
            catch { return null; }
        }

        static void InjectBrandDependency(string packageJsonPath, string version)
        {
            try
            {
                if (!File.Exists(packageJsonPath)) return;
                string text = File.ReadAllText(packageJsonPath, Encoding.UTF8).TrimStart('\uFEFF');
                if (text.IndexOf("dsh-client-ui-brand-kkgo", StringComparison.Ordinal) >= 0) return;
                string addition = "\"@deepseek-ai/dsh-client-ui-brand-kkgo\":\"" + version + "\",";
                var m = Regex.Match(text, "\"dependencies\"\\s*:\\s*\\{");
                if (!m.Success) return;
                text = text.Insert(m.Index + m.Length, addition);
                File.WriteAllText(packageJsonPath, text, new UTF8Encoding(false));
            }
            catch (Exception ex) { Program.Log("注入品牌依赖失败: " + ex.Message); }
        }

        internal static void RebrandFrontend(string newDshNodeModules, string newDshDir)
        {
            try
            {
                string dist = Path.Combine(newDshNodeModules, "@deepseek-ai", "dsh-web-frontend", "dist");
                if (!Directory.Exists(dist)) return;
                string brandDir = Path.Combine(Program.AppDir, "brand");
                if (Directory.Exists(brandDir))
                {
                    foreach (var f in Directory.GetFiles(brandDir, "*.png"))
                        File.Copy(f, Path.Combine(dist, Path.GetFileName(f)), true);
                    if (File.Exists(Path.Combine(brandDir, "manifest.webmanifest")))
                        File.Copy(Path.Combine(brandDir, "manifest.webmanifest"), Path.Combine(dist, "manifest.webmanifest"), true);
                }
                string index = Path.Combine(dist, "index.html");
                if (!File.Exists(index)) return;
                string html = File.ReadAllText(index, Encoding.UTF8);
                html = Regex.Replace(html, "<title>[^<]*</title>", "<title>KK Go</title>");
                html = Regex.Replace(html, "(<meta name=\"apple-mobile-web-app-title\" content=\")[^\"]*(\")", "${1}KK Go${2}");
                // 图标：统一换成新立绘 PNG（不再用上游 svg 鲸鱼）
                html = Regex.Replace(html, "<link rel=\"icon\"[^>]*>\\s*", "");
                html = html.Replace("<link rel=\"apple-touch-icon\" href=\"./apple-touch-icon.png\" />",
                    "<link rel=\"icon\" type=\"image/png\" href=\"./icon-192.png\" />\r\n    <link rel=\"apple-touch-icon\" href=\"./apple-touch-icon.png\" />");
                html = Regex.Replace(html, "<link rel=\"icon\"[^>]*>", "");
                if (html.IndexOf("icon-192.png", StringComparison.Ordinal) < 0)
                    html = html.Replace("</head>", "    <link rel=\"icon\" type=\"image/png\" href=\"./icon-192.png\" />\r\n  </head>");
                File.WriteAllText(index, html, new UTF8Encoding(false));
                // manifest 名称与主题色
                string manifest = Path.Combine(dist, "manifest.webmanifest");
                if (File.Exists(manifest))
                {
                    string mf = File.ReadAllText(manifest, Encoding.UTF8);
                    mf = Regex.Replace(mf, "\"name\"\\s*:\\s*\"[^\"]*\"", "\"name\":\"KK Go\"");
                    mf = Regex.Replace(mf, "\"short_name\"\\s*:\\s*\"[^\"]*\"", "\"short_name\":\"KK Go\"");
                    File.WriteAllText(manifest, mf, new UTF8Encoding(false));
                }
            }
            catch (Exception ex) { Program.Log("新内核品牌化失败（非致命）: " + ex.Message); }
        }

        internal static void CopyDir(string src, string dst, bool skipNodeModules)
        {
            Directory.CreateDirectory(dst);
            foreach (var f in Directory.GetFiles(src))
            {
                if (f.EndsWith(".map", StringComparison.OrdinalIgnoreCase)) continue;
                File.Copy(f, Path.Combine(dst, Path.GetFileName(f)), true);
            }
            foreach (var d in Directory.GetDirectories(src))
            {
                string name = Path.GetFileName(d);
                if (skipNodeModules && string.Equals(name, "node_modules", StringComparison.OrdinalIgnoreCase)) continue;
                if (string.Equals(name, ".cache", StringComparison.OrdinalIgnoreCase)) continue;
                CopyDir(d, Path.Combine(dst, name), skipNodeModules);
            }
        }
    }

    // ============================================================
    // 更新中心窗口
    // ============================================================
    internal sealed class UpdateCenterForm : Form
    {
        static UpdateCenterForm _instance;

        readonly string[] _tabKeys = new string[] { "software", "kernel", "projects", "plugins", "changelog", "health" };
        readonly string[] _tabLabels = new string[] { "软件更新", "内核升级", "我的项目库", "精选插件", "更新记录", "健康中心" };
        Panel _content;
        AuroraButton[] _nav;
        int _currentTab = -1;

        // 软件更新页
        Label _lblSwCur, _lblSwLatest, _lblSwStatus;
        AuroraButton _btnSwInstall, _btnSwCheck;
        TextBox _txtSwNotes;
        RepoRelease _swLatest;
        bool _swBusy;
        bool _swAutoChecked;

        // 内核升级页
        Label _lblKernelCur, _lblKernelPick, _lblKernelStatus;
        ListBox _lbKernel;
        AuroraButton _btnKernelInstall, _btnKernelReload;
        ProgressBar _pbKernel;
        List<KernelChoice> _kernelList = new List<KernelChoice>();
        bool _kernelBusy;
        bool _kernelAutoLoaded;

        // 项目库页
        ListBox _lbReleases;
        TextBox _txtProjDetail;
        AuroraButton _btnProjOpen;
        List<RepoRelease> _releaseRows = new List<RepoRelease>();
        bool _projBusy;
        bool _projAutoLoaded;

        // 精选插件页
        CheckedListBox _clPlugins;
        Label _lblPlugStatus;
        List<CuratedPlugin> _plugins = new List<CuratedPlugin>();
        bool _plugBusy;

        // 更新记录页
        TextBox _txtChangelog;
        bool _changelogLoaded;

        // 健康中心页
        TextBox _txtHealth;
        AuroraButton _btnHealthFix, _btnHealthCheck;
        bool _healthBusy;
        bool _healthAutoChecked;

        internal UpdateCenterForm()
        {
            Text = "KK Go 更新中心 · HyperOS";
            Icon = Aurora.LoadAppIcon();
            BackColor = Aurora.BgDeep;
            ForeColor = Aurora.Text;
            StartPosition = FormStartPosition.CenterScreen;
            Width = 1120;
            Height = 760;
            MinimumSize = new Size(1040, 700);
            Font = Aurora.FontBase;
            DoubleBuffered = true;

            BuildChrome();
        }

        internal static void Open(string tabKey)
        {
            if (_instance != null && !_instance.IsDisposed)
            {
                if (_instance.WindowState == FormWindowState.Minimized) _instance.WindowState = FormWindowState.Normal;
                _instance.Activate();
                _instance.ShowKey(tabKey);
                return;
            }
            _instance = new UpdateCenterForm();
            _instance.Show();
            _instance.ShowKey(tabKey);
        }

        protected override void OnHandleCreated(EventArgs e)
        {
            base.OnHandleCreated(e);
            try { Aurora.ApplyHyperChrome(Handle); }
            catch { }
        }

        void BuildChrome()
        {
            var header = new Panel();
            header.Dock = DockStyle.Top;
            header.Height = 84;
            header.Paint += delegate (object s, PaintEventArgs e)
            {
                var g = e.Graphics;
                using (var bg = new SolidBrush(Color.White))
                    g.FillRectangle(bg, 0, 0, header.Width, header.Height);
                using (var line = new Pen(Aurora.Line))
                    g.DrawLine(line, 0, header.Height - 1, header.Width, header.Height - 1);
                try
                {
                    using (var bmp = Aurora.LoadBrandBitmap(44))
                    {
                        if (bmp != null) g.DrawImage(bmp, 20, 17, 44, 44);
                    }
                }
                catch { }
                Aurora.DrawText(g, "KK Go 更新中心", Aurora.FontTitle, Aurora.Text, new Rectangle(78, 12, 520, 34), StringAlignment.Near, StringAlignment.Center);
                Aurora.DrawText(g, "HyperOS 清爽设计 · 软件更新 / 内核升级 / 项目库 / 精选插件 / 更新记录 / 健康中心", Aurora.FontSmall, Aurora.SubText,
                    new Rectangle(80, 44, 780, 22), StringAlignment.Near, StringAlignment.Center);
                string chip = "v" + Program.AppVersion + "  ·  内核 " + Program.CurrentKernelVersion;
                var cr = new Rectangle(header.Width - 300, 24, 280, 32);
                Aurora.FillRound(g, cr, 16, Aurora.SoftBlue);
                Aurora.DrawRound(g, cr, 16, Color.FromArgb(190, 214, 250), 1f);
                Aurora.DrawText(g, chip, Aurora.FontBold, Aurora.AccentDeep, cr, StringAlignment.Center, StringAlignment.Center);
            };

            var nav = new Panel();
            nav.Dock = DockStyle.Left;
            nav.Width = 196;
            nav.BackColor = Aurora.BgPanel;
            nav.Paint += delegate (object s, PaintEventArgs e)
            {
                using (var pen = new Pen(Aurora.Line))
                    e.Graphics.DrawLine(pen, nav.Width - 1, 0, nav.Width - 1, nav.Height);
            };

            _nav = new AuroraButton[_tabLabels.Length];
            for (int i = 0; i < _tabLabels.Length; i++)
            {
                int idx = i;
                var b = new AuroraButton();
                b.Text = _tabLabels[i];
                b.Kind = "ghost";
                b.SetBounds(14, 20 + i * 48, 168, 40);
                b.Font = Aurora.FontBold;
                b.Click += delegate { SelectTab(idx); };
                _nav[i] = b;
                nav.Controls.Add(b);
            }

            _content = new Panel();
            _content.Dock = DockStyle.Fill;
            _content.BackColor = Aurora.BgDeep;
            _content.Padding = new Padding(18, 14, 18, 16);

            Controls.Add(_content);
            Controls.Add(nav);
            Controls.Add(header);
            _content.BringToFront();

            _content.Controls.Add(BuildSoftwarePage());
            _content.Controls.Add(BuildKernelPage());
            _content.Controls.Add(BuildProjectsPage());
            _content.Controls.Add(BuildPluginsPage());
            _content.Controls.Add(BuildChangelogPage());
            _content.Controls.Add(BuildHealthPage());
        }

        void ShowKey(string tabKey)
        {
            int idx = 0;
            for (int i = 0; i < _tabKeys.Length; i++)
                if (_tabKeys[i] == tabKey) idx = i;
            SelectTab(idx);
        }

        void SelectTab(int idx)
        {
            if (idx < 0 || idx >= _content.Controls.Count) return;
            _currentTab = idx;
            for (int i = 0; i < _nav.Length; i++)
                _nav[i].Kind = i == idx ? "primary" : "ghost";
            for (int i = 0; i < _content.Controls.Count; i++)
                _content.Controls[i].Visible = i == idx;
            _content.Controls[idx].BringToFront();
            Invalidate(true);
            if (idx == 0 && !_swAutoChecked) { _swAutoChecked = true; CheckSoftware(false); }
            if (idx == 1 && !_kernelAutoLoaded) { _kernelAutoLoaded = true; LoadKernelCatalog(); }
            if (idx == 2 && !_projAutoLoaded) { _projAutoLoaded = true; LoadProjectLibrary(false); }
            if (idx == 3) ReloadPluginStates();
            if (idx == 5 && !_healthAutoChecked) { _healthAutoChecked = true; RunHealthCheck(); }
        }

        // ---------- 小工具 ----------
        Label MakeLabel(string text, Font font, Color color)
        {
            var l = new Label();
            l.Text = text; l.Font = font; l.ForeColor = color;
            l.BackColor = Color.Transparent; l.AutoSize = false;
            return l;
        }

        AuroraButton MakeButton(string text, string kind, int width)
        {
            var b = new AuroraButton();
            b.Text = text; b.Kind = kind; b.Size = new Size(width, 34);
            return b;
        }

        void UI(Action a)
        {
            try
            {
                if (IsDisposed) return;
                if (InvokeRequired) BeginInvoke(a);
                else a();
            }
            catch { }
        }

        static string AssetLabel(AssetInfo a)
        {
            return a.Name + "  (" + (a.Size > 0 ? Math.Round(a.Size / 1048576.0, 1) + " MB" : "?") + ")";
        }

        // ============================================================
        // 页面 1：软件更新
        // ============================================================
        Panel BuildSoftwarePage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;

            var hero = new Panel();
            hero.Dock = DockStyle.Top;
            hero.Height = 156;
            hero.Paint += delegate (object s, PaintEventArgs e)
            {
                var g = e.Graphics;
                var r = new Rectangle(0, 0, hero.Width - 1, hero.Height - 1);
                Aurora.DrawCard(g, r, 18);
                // 清爽蓝渐变光斑（HyperOS 控制中心卡片质感）
                using (var glow = new SolidBrush(Color.FromArgb(26, 52, 130, 255)))
                    g.FillEllipse(glow, hero.Width - 240, -70, 280, 220);
                using (var glow = new SolidBrush(Color.FromArgb(18, 43, 200, 165)))
                    g.FillEllipse(glow, hero.Width - 380, 70, 180, 150);
            };
            _lblSwCur = MakeLabel("KK Go 桌面版", Aurora.FontTitle, Aurora.Text);
            _lblSwCur.SetBounds(24, 16, 500, 36);
            _lblSwCur.BackColor = Color.Transparent;
            _lblSwCur.Parent = hero;
            var lblSwSub = MakeLabel("当前版本 v" + Program.AppVersion + "  ·  内核 " + Program.CurrentKernelVersion + "  ·  HyperOS 清爽主题", Aurora.FontBase, Aurora.SubText);
            lblSwSub.SetBounds(26, 54, 760, 24);
            lblSwSub.Parent = hero;
            _lblSwLatest = MakeLabel("最新版本：等待检查…", Aurora.FontH1, Aurora.AccentDeep);
            _lblSwLatest.SetBounds(26, 84, 760, 28);
            _lblSwLatest.Parent = hero;
            _lblSwStatus = MakeLabel("点「检查更新」获取 GitHub 上的最新安装包。", Aurora.FontSmall, Aurora.SubText);
            _lblSwStatus.SetBounds(26, 118, 860, 22);
            _lblSwStatus.Parent = hero;

            var bar = new Panel();
            bar.Dock = DockStyle.Top;
            bar.Height = 54;
            bar.BackColor = Aurora.BgDeep;
            _btnSwCheck = MakeButton("检查更新", "secondary", 108);
            _btnSwCheck.Location = new Point(0, 12);
            _btnSwCheck.Click += delegate { CheckSoftware(true); };
            _btnSwInstall = MakeButton("下载并安装新版", "primary", 152);
            _btnSwInstall.Location = new Point(118, 12);
            _btnSwInstall.Enabled = false;
            _btnSwInstall.Click += delegate { InstallSoftware(); };
            var btnSwOpen = MakeButton("打开发布页", "secondary", 110);
            btnSwOpen.Location = new Point(280, 12);
            btnSwOpen.Click += delegate { Aurora.OpenUrl("https://github.com/schvinkk/KK-GO-DSH-Desktop/releases"); };
            var btnSwLog = MakeButton("查看更新记录", "ghost", 120);
            btnSwLog.Location = new Point(400, 12);
            btnSwLog.Click += delegate { SelectTab(4); };
            bar.Controls.Add(_btnSwCheck);
            bar.Controls.Add(_btnSwInstall);
            bar.Controls.Add(btnSwOpen);
            bar.Controls.Add(btnSwLog);

            var notesBox = new Panel();
            notesBox.Dock = DockStyle.Fill;
            notesBox.BackColor = Aurora.BgPanel;
            notesBox.Padding = new Padding(14, 10, 14, 10);
            notesBox.Paint += delegate (object s, PaintEventArgs e) { Aurora.DrawRound(e.Graphics, new Rectangle(0, 0, notesBox.Width - 1, notesBox.Height - 1), 12, Aurora.Line, 1f); };
            _txtSwNotes = new TextBox();
            _txtSwNotes.Dock = DockStyle.Fill;
            _txtSwNotes.Multiline = true;
            _txtSwNotes.ReadOnly = true;
            _txtSwNotes.ScrollBars = ScrollBars.Vertical;
            _txtSwNotes.BorderStyle = BorderStyle.None;
            _txtSwNotes.BackColor = Aurora.BgPanel;
            _txtSwNotes.ForeColor = Aurora.SubText;
            _txtSwNotes.Font = Aurora.FontBase;
            _txtSwNotes.Text = "这里会显示 GitHub 上最新版本的更新说明。";
            notesBox.Controls.Add(_txtSwNotes);

            page.Controls.Add(notesBox);
            page.Controls.Add(bar);
            page.Controls.Add(hero);
            return page;
        }

        void CheckSoftware(bool force)
        {
            if (_swBusy) return;
            _swBusy = true;
            UI(delegate
            {
                _lblSwStatus.Text = "正在连接 GitHub 检查更新…";
                _btnSwCheck.Enabled = false;
                _btnSwInstall.Enabled = false;
            });
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    var list = ProjectLibrary.FetchReleases("KK-GO-DSH-Desktop", force);
                    RepoRelease latest = list.Count > 0 ? list[0] : null;
                    UI(delegate { ApplySoftwareRelease(latest); });
                }
                catch (Exception ex)
                {
                    UI(delegate { _lblSwStatus.Text = "检查更新失败：" + ex.Message + "（可稍后重试）"; });
                }
                finally
                {
                    _swBusy = false;
                    UI(delegate { _btnSwCheck.Enabled = true; });
                }
            });
        }

        void ApplySoftwareRelease(RepoRelease rel)
        {
            _swLatest = rel;
            if (rel == null)
            {
                _lblSwLatest.Text = "最新版本：未找到 Release";
                _lblSwStatus.Text = "GitHub 仓库没有可用的 Release。";
                return;
            }
            string latestTag = (rel.Tag ?? "").TrimStart('v', 'V');
            Version lv, cv;
            bool hasNew = Version.TryParse(latestTag, out lv) && Version.TryParse(Program.AppVersion, out cv) && lv > cv;
            _lblSwLatest.Text = "最新版本：v" + latestTag + "    ·    发布时间 " + Aurora.FormatTime(rel.PublishedAt);
            _lblSwStatus.Text = hasNew
                ? "发现新版本 v" + latestTag + " ！点击「下载并安装新版」即可自动下载并覆盖安装（数据不丢）。"
                : "当前已是最新版本 v" + Program.AppVersion + "。";
            _btnSwInstall.Enabled = hasNew;
            var sb = new StringBuilder();
            sb.AppendLine("[" + rel.Tag + "] " + rel.Name);
            sb.AppendLine("发布时间：" + Aurora.FormatTime(rel.PublishedAt));
            sb.AppendLine();
            sb.AppendLine("下载资产：");
            foreach (var a in rel.Assets) sb.AppendLine("  · " + AssetLabel(a));
            sb.AppendLine();
            sb.AppendLine("更新说明：");
            sb.AppendLine(string.IsNullOrEmpty(rel.Notes) ? "（无说明）" : rel.Notes);
            _txtSwNotes.Text = sb.ToString().Replace("\n", "\r\n").Replace("\r\r\n", "\r\n");
        }

        void InstallSoftware()
        {
            var rel = _swLatest;
            if (rel == null) return;
            AssetInfo exe = null;
            foreach (var a in rel.Assets)
                if (a.Name != null && a.Name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) { exe = a; break; }
            if (exe == null)
            {
                MessageBox.Show(this, "该 Release 没有可执行的安装包（.exe），请到发布页手动下载。", Program.AppName,
                    MessageBoxButtons.OK, MessageBoxIcon.Information);
                Aurora.OpenUrl(rel.ReleasePageUrl);
                return;
            }
            var confirm = MessageBox.Show(this,
                "即将下载并安装 v" + rel.Tag.TrimStart('v', 'V') + "：\r\n\r\n" + exe.Name +
                "\r\n\r\n安装程序会自动关闭当前 KK Go 并覆盖安装，你的会话、配置、插件和凭据都会保留。\r\n\r\n继续吗？",
                "软件更新", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
            if (confirm != DialogResult.Yes) return;

            _btnSwInstall.Enabled = false;
            _btnSwCheck.Enabled = false;
            string dir = Path.Combine(Path.GetTempPath(), "KKGoUpdate");
            try { Directory.CreateDirectory(dir); } catch { }
            string file = Path.Combine(dir, exe.Name);
            _lblSwStatus.Text = "开始下载 " + exe.Name + " …";
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    DownloadFile(exe.Url, file, exe.Size, delegate (long got, long total)
                    {
                        string pct = total > 0 ? (got * 100 / total) + "%" : (got / 1048576) + "MB";
                        string msg = "正在下载 " + exe.Name + "  " + pct + "  (" + Math.Round(got / 1048576.0, 1) + " / " + Math.Round(total / 1048576.0, 1) + " MB)";
                        UI(delegate { _lblSwStatus.Text = msg; });
                    });
                    if (!File.Exists(file) || new FileInfo(file).Length < 1024 * 1024)
                        throw new Exception("下载的文件不完整");
                    UI(delegate
                    {
                        _lblSwStatus.Text = "下载完成，正在启动安装程序…KK Go 将自动关闭并重新打开。";
                        string cmdFile = Path.Combine(dir, "kkgo-apply-update.cmd");
                        string script =
                            "@echo off\r\n" +
                            "\"" + file + "\" /VERYSILENT /SUPPRESSMSGBOXES /NORESTART\r\n" +
                            "timeout /t 2 /nobreak >nul\r\n" +
                            "start \"\" \"" + Path.Combine(Program.AppDir, "KK Go.exe") + "\"\r\n";
                        File.WriteAllText(cmdFile, script, new UTF8Encoding(false));
                        var psi = new ProcessStartInfo("cmd.exe", "/c \"" + cmdFile + "\"");
                        psi.UseShellExecute = false;
                        psi.CreateNoWindow = true;
                        psi.WorkingDirectory = dir;
                        Process.Start(psi);
                        Program.Log("软件更新: 已启动安装程序 " + file);
                    });
                }
                catch (Exception ex)
                {
                    UI(delegate
                    {
                        _lblSwStatus.Text = "下载失败：" + ex.Message;
                        _btnSwInstall.Enabled = true;
                        _btnSwCheck.Enabled = true;
                    });
                }
            });
        }

        static void DownloadFile(string url, string dest, long expectedSize, Action<long, long> progress)
        {
            var req = (HttpWebRequest)WebRequest.Create(url);
            req.UserAgent = "KKGo-HyperOS/3.3";
            req.Timeout = 30000;
            req.ReadWriteTimeout = 60000;
            req.AllowAutoRedirect = true;
            using (var resp = (HttpWebResponse)req.GetResponse())
            using (var s = resp.GetResponseStream())
            using (var fs = new FileStream(dest, FileMode.Create, FileAccess.Write, FileShare.None))
            {
                long total = resp.ContentLength > 0 ? resp.ContentLength : expectedSize;
                byte[] buf = new byte[65536];
                long got = 0; int lastPct = -1;
                int n;
                while ((n = s.Read(buf, 0, buf.Length)) > 0)
                {
                    fs.Write(buf, 0, n);
                    got += n;
                    if (progress != null)
                    {
                        int pct = total > 0 ? (int)(got * 100 / total) : 0;
                        if (pct != lastPct) { lastPct = pct; progress(got, total); }
                    }
                }
            }
        }

        // ============================================================
        // 页面 2：内核升级
        // ============================================================
        Panel BuildKernelPage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;

            var top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 118;
            top.Paint += delegate (object s, PaintEventArgs e)
            {
                var r = new Rectangle(0, 0, top.Width - 1, top.Height - 1);
                Aurora.DrawCard(e.Graphics, r, 18);
            };
            _lblKernelCur = MakeLabel("内核 @deepseek-ai/dsh", Aurora.FontH1, Aurora.Text);
            _lblKernelCur.SetBounds(22, 14, 620, 28); _lblKernelCur.Parent = top;
            var hint = MakeLabel("内核就是 KK Go 的「发动机」。这里可以直接升级到 npm 上的新版内核：自动下载 → 打 KK Go 补丁 → 切换 → 启动验证，失败自动回滚旧版。", Aurora.FontSmall, Aurora.SubText);
            hint.SetBounds(22, 44, 880, 22); hint.Parent = top;
            _lblKernelPick = MakeLabel("请从下方列表选择要升级到的版本。", Aurora.FontBold, Aurora.AccentDeep);
            _lblKernelPick.SetBounds(22, 72, 900, 24); _lblKernelPick.Parent = top;

            _lbKernel = new ListBox();
            _lbKernel.Dock = DockStyle.Top;
            _lbKernel.Height = 188;
            Aurora.StyleListBox(_lbKernel);
            _lbKernel.ItemHeight = 36;
            _lbKernel.DrawItem += delegate (object s, DrawItemEventArgs e)
            {
                if (e.Index < 0) return;
                var k = _lbKernel.Items[e.Index] as KernelChoice;
                if (k == null) return;
                bool sel = (e.State & DrawItemState.Selected) == DrawItemState.Selected;
                using (var bg = new SolidBrush(sel ? Aurora.SoftBlue : Aurora.BgDeep))
                    e.Graphics.FillRectangle(bg, e.Bounds);
                if (sel)
                {
                    using (var barBrush = new SolidBrush(Aurora.Accent)) e.Graphics.FillRectangle(barBrush, e.Bounds.X, e.Bounds.Y + 6, 3, e.Bounds.Height - 12);
                }
                bool isCur = string.Equals(k.Version, Program.CurrentKernelVersion, StringComparison.OrdinalIgnoreCase);
                Aurora.DrawText(e.Graphics, k.Version, Aurora.FontBold, sel ? Aurora.AccentDeep : Aurora.Text,
                    new Rectangle(e.Bounds.X + 14, e.Bounds.Y, 160, e.Bounds.Height), StringAlignment.Near, StringAlignment.Center);
                string tags = (k.Tags ?? "").Replace("/", " · ");
                if (tags.Length > 0) tags = "「" + tags + "」";
                Aurora.DrawText(e.Graphics, tags, Aurora.FontSmall, Aurora.Accent,
                    new Rectangle(e.Bounds.X + 180, e.Bounds.Y, 200, e.Bounds.Height), StringAlignment.Near, StringAlignment.Center);
                if (isCur)
                {
                    var pr = new Rectangle(e.Bounds.Right - 88, e.Bounds.Y + 7, 72, 22);
                    Aurora.FillRound(e.Graphics, pr, 11, Aurora.SoftGreen);
                    Aurora.DrawText(e.Graphics, "当前", Aurora.FontTiny, Aurora.Green, pr, StringAlignment.Center, StringAlignment.Center);
                }
            };
            _lbKernel.SelectedIndexChanged += delegate
            {
                var k = _lbKernel.SelectedItem as KernelChoice;
                if (k == null) return;
                bool isCur = string.Equals(k.Version, Program.CurrentKernelVersion, StringComparison.OrdinalIgnoreCase);
                _lblKernelPick.Text = isCur
                    ? "所选版本 " + k.Version + " 就是当前内核。"
                    : "所选版本 " + k.Version + (string.IsNullOrEmpty(k.Tags) ? "" : "（" + k.Tags + "）") + " → 点击右侧「升级到所选版本」。";
                _btnKernelInstall.Enabled = !isCur && !_kernelBusy;
            };

            var bar = new Panel();
            bar.Dock = DockStyle.Top;
            bar.Height = 54;
            _btnKernelReload = MakeButton("刷新版本列表", "secondary", 128);
            _btnKernelReload.Location = new Point(0, 12);
            _btnKernelReload.Click += delegate { LoadKernelCatalog(); };
            _btnKernelInstall = MakeButton("升级到所选版本", "primary", 156);
            _btnKernelInstall.Location = new Point(138, 12);
            _btnKernelInstall.Enabled = false;
            _btnKernelInstall.Click += delegate { InstallSelectedKernel(); };
            _pbKernel = new ProgressBar();
            _pbKernel.Style = ProgressBarStyle.Marquee;
            _pbKernel.Size = new Size(120, 8);
            _pbKernel.Location = new Point(308, 25);
            _pbKernel.Visible = false;
            bar.Controls.Add(_btnKernelReload);
            bar.Controls.Add(_btnKernelInstall);
            bar.Controls.Add(_pbKernel);

            var logBox = new Panel();
            logBox.Dock = DockStyle.Fill;
            logBox.BackColor = Aurora.BgPanel;
            logBox.Padding = new Padding(14, 10, 14, 10);
            logBox.Paint += delegate (object s, PaintEventArgs e) { Aurora.DrawRound(e.Graphics, new Rectangle(0, 0, logBox.Width - 1, logBox.Height - 1), 12, Aurora.Line, 1f); };
            _lblKernelStatus = MakeLabel("就绪。升级期间请勿关闭 KK Go；失败会自动回滚并保留原内核。", Aurora.FontBase, Aurora.SubText);
            _lblKernelStatus.Dock = DockStyle.Fill;
            _lblKernelStatus.TextAlign = ContentAlignment.TopLeft;
            logBox.Controls.Add(_lblKernelStatus);

            page.Controls.Add(logBox);
            page.Controls.Add(bar);
            page.Controls.Add(_lbKernel);
            page.Controls.Add(top);
            return page;
        }

        void LoadKernelCatalog()
        {
            if (_kernelBusy) return;
            _kernelBusy = true;
            UI(delegate
            {
                _lblKernelCur.Text = "内核 @deepseek-ai/dsh  ·  当前 " + Program.CurrentKernelVersion;
                _lblKernelStatus.Text = "正在拉取 npm 版本列表…";
                _btnKernelReload.Enabled = false;
                _btnKernelInstall.Enabled = false;
            });
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    var list = KernelCatalog.Fetch();
                    UI(delegate
                    {
                        _kernelList = list;
                        _lbKernel.BeginUpdate();
                        _lbKernel.Items.Clear();
                        foreach (var k in list) _lbKernel.Items.Add(k);
                        _lbKernel.EndUpdate();
                        int curIdx = 0;
                        for (int i = 0; i < list.Count; i++)
                            if (string.Equals(list[i].Version, Program.CurrentKernelVersion, StringComparison.OrdinalIgnoreCase)) { curIdx = i; break; }
                        if (list.Count > 0) _lbKernel.SelectedIndex = curIdx;
                        _lblKernelStatus.Text = "共找到 " + list.Count + " 个可用版本。当前内核 " + Program.CurrentKernelVersion + "。";
                        _lblKernelCur.Text = "内核 @deepseek-ai/dsh  ·  当前 " + Program.CurrentKernelVersion;
                    });
                }
                catch (Exception ex)
                {
                    UI(delegate { _lblKernelStatus.Text = "拉取版本列表失败：" + ex.Message; });
                }
                finally
                {
                    _kernelBusy = false;
                    UI(delegate { _btnKernelReload.Enabled = true; UpdateKernelInstallButton(); });
                }
            });
        }

        void UpdateKernelInstallButton()
        {
            var k = _lbKernel.SelectedItem as KernelChoice;
            _btnKernelInstall.Enabled = k != null && !_kernelBusy &&
                !string.Equals(k.Version, Program.CurrentKernelVersion, StringComparison.OrdinalIgnoreCase);
        }

        void InstallSelectedKernel()
        {
            if (_kernelBusy) return;
            var k = _lbKernel.SelectedItem as KernelChoice;
            if (k == null) return;
            string ver = k.Version;
            string old = Program.CurrentKernelVersion;
            var confirm = MessageBox.Show(this,
                "即将把内核从 " + old + " 升级到 " + ver + "：\r\n\r\n" +
                "1) 从 npmmirror 下载约 200MB 的新内核到暂存目录；\r\n" +
                "2) 自动注入 KK Go 品牌皮肤并打补丁；\r\n" +
                "3) 停止服务 → 备份旧内核 → 切换 → 启动验证；\r\n" +
                "4) 新内核启动失败会自动回滚到 " + old + "，不会把软件弄坏。\r\n\r\n" +
                "注意：若你安装的第三方插件只兼容旧内核，新内核下可能不可用（可再次切回旧版本）。\r\n\r\n继续升级吗？",
                "内核升级", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
            if (confirm != DialogResult.Yes) return;
            _kernelBusy = true;
            _btnKernelInstall.Enabled = false;
            _btnKernelReload.Enabled = false;
            _pbKernel.Visible = true;
            Action<string> report = delegate (string msg)
            {
                Program.Log("内核升级: " + msg);
                UI(delegate { _lblKernelStatus.Text = msg; });
            };
            ThreadPool.QueueUserWorkItem(delegate
            {
                string error = null;
                bool ok = false;
                try
                {
                    string prepared = KernelUpgradeEngine.Prepare(ver, report, out error);
                    if (prepared == null)
                    {
                        UI(delegate { _lblKernelStatus.Text = "升级失败：" + error; });
                        return;
                    }
                    var apply = Program.Tray != null ? new KernelApplyDelegate(Program.Tray.ApplyKernelDirectory) : null;
                    if (apply == null)
                    {
                        UI(delegate { _lblKernelStatus.Text = "升级失败：内部错误（无托盘上下文）"; });
                        return;
                    }
                    ok = apply(prepared, report, out error);
                }
                catch (Exception ex) { error = ex.Message; }
                finally
                {
                    _kernelBusy = false;
                    UI(delegate
                    {
                        _pbKernel.Visible = false;
                        _btnKernelReload.Enabled = true;
                        _lblKernelCur.Text = "内核 @deepseek-ai/dsh  ·  当前 " + Program.CurrentKernelVersion;
                        if (ok)
                        {
                            _lblKernelStatus.Text = "✔ 内核已成功升级到 " + ver + "，服务已用新内核重启并刷新界面。\r\n旧内核备份已清理。\r\n如需回到旧版本，在列表中选择 " + old + " 再点一次「升级到所选版本」即可。";
                            Program.Log("内核升级成功: " + old + " -> " + ver);
                            LoadKernelCatalog();
                        }
                        else
                        {
                            _lblKernelStatus.Text = "✘ 升级未完成：\r\n" + (error ?? "未知错误");
                        }
                    });
                }
            });
        }

        // ============================================================
        // 页面 3：项目库
        // ============================================================
        Panel BuildProjectsPage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;

            var top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 76;
            top.Paint += delegate (object s, PaintEventArgs e)
            {
                var r = new Rectangle(0, 0, top.Width - 1, top.Height - 1);
                Aurora.DrawCard(e.Graphics, r, 18);
            };
            var t1 = MakeLabel("我的项目库  ·  GitHub @schvinkk", Aurora.FontH1, Aurora.Text);
            t1.SetBounds(20, 10, 600, 26); t1.Parent = top;
            var t2 = MakeLabel("实时汇总各仓库最新的 Release / 新包：NEW = 你还没看过的新版本。双击条目快速打开下载。", Aurora.FontSmall, Aurora.SubText);
            t2.SetBounds(20, 38, 880, 22); t2.Parent = top;

            var bar = new Panel();
            bar.Dock = DockStyle.Top;
            bar.Height = 52;
            var btnRefresh = MakeButton("刷新项目库", "primary", 118);
            btnRefresh.Location = new Point(0, 10);
            btnRefresh.Click += delegate { LoadProjectLibrary(true); };
            var btnRead = MakeButton("全部标为已读", "secondary", 128);
            btnRead.Location = new Point(128, 10);
            btnRead.Click += delegate { MarkAllReleasesRead(); };
            _btnProjOpen = MakeButton("打开下载 / 发布页", "accent", 152);
            _btnProjOpen.Location = new Point(266, 10);
            _btnProjOpen.Click += delegate { OpenSelectedRelease(); };
            bar.Controls.Add(btnRefresh);
            bar.Controls.Add(btnRead);
            bar.Controls.Add(_btnProjOpen);

            _lbReleases = new ListBox();
            _lbReleases.Dock = DockStyle.Top;
            _lbReleases.Height = 250;
            Aurora.StyleListBox(_lbReleases);
            _lbReleases.ItemHeight = 46;
            _lbReleases.DrawItem += delegate (object s, DrawItemEventArgs e)
            {
                if (e.Index < 0 || e.Index >= _releaseRows.Count) return;
                var r = _releaseRows[e.Index];
                bool sel = (e.State & DrawItemState.Selected) == DrawItemState.Selected;
                using (var bg = new SolidBrush(sel ? Aurora.SoftBlue : Aurora.BgDeep))
                    e.Graphics.FillRectangle(bg, e.Bounds);
                int x = e.Bounds.X + 10;
                if (r.IsNew)
                {
                    var nr = new Rectangle(x, e.Bounds.Y + 13, 46, 20);
                    Aurora.FillRound(e.Graphics, nr, 10, Aurora.Red);
                    Aurora.DrawText(e.Graphics, "NEW", Aurora.FontTiny, Color.White, nr, StringAlignment.Center, StringAlignment.Center);
                    x += 54;
                }
                Aurora.DrawText(e.Graphics, r.Repo, Aurora.FontBold, sel ? Aurora.AccentDeep : Aurora.Text,
                    new Rectangle(x, e.Bounds.Y + 4, 330, 20), StringAlignment.Near, StringAlignment.Center);
                Aurora.DrawText(e.Graphics, r.Tag, Aurora.FontBold, Aurora.Accent,
                    new Rectangle(x + 330, e.Bounds.Y + 4, 140, 20), StringAlignment.Near, StringAlignment.Center);
                string sub = Aurora.FormatTime(r.PublishedAt) + "  ·  " + r.Assets.Count + " 个资产";
                Aurora.DrawText(e.Graphics, sub, Aurora.FontSmall, Aurora.SubText,
                    new Rectangle(x, e.Bounds.Y + 24, 460, 18), StringAlignment.Near, StringAlignment.Center);
            };
            _lbReleases.SelectedIndexChanged += delegate { ShowSelectedReleaseDetail(); };

            var detailBox = new Panel();
            detailBox.Dock = DockStyle.Fill;
            detailBox.BackColor = Aurora.BgPanel;
            detailBox.Padding = new Padding(14, 10, 14, 10);
            detailBox.Paint += delegate (object s, PaintEventArgs e) { Aurora.DrawRound(e.Graphics, new Rectangle(0, 0, detailBox.Width - 1, detailBox.Height - 1), 12, Aurora.Line, 1f); };
            _txtProjDetail = new TextBox();
            _txtProjDetail.Dock = DockStyle.Fill;
            _txtProjDetail.Multiline = true;
            _txtProjDetail.ReadOnly = true;
            _txtProjDetail.ScrollBars = ScrollBars.Vertical;
            _txtProjDetail.BorderStyle = BorderStyle.None;
            _txtProjDetail.BackColor = Aurora.BgPanel;
            _txtProjDetail.ForeColor = Aurora.SubText;
            _txtProjDetail.Font = Aurora.FontBase;
            _txtProjDetail.Text = "点击「刷新项目库」开始检查最新发布。";
            detailBox.Controls.Add(_txtProjDetail);

            page.Controls.Add(detailBox);
            page.Controls.Add(_lbReleases);
            page.Controls.Add(bar);
            page.Controls.Add(top);
            return page;
        }

        void LoadProjectLibrary(bool force)
        {
            if (_projBusy) return;
            _projBusy = true;
            UI(delegate { _txtProjDetail.Text = "正在检查 " + ProjectLibrary.Repos.Length + " 个仓库的最新 Release…"; });
            ThreadPool.QueueUserWorkItem(delegate
            {
                var rows = new List<RepoRelease>();
                var errors = new List<string>();
                foreach (var repo in ProjectLibrary.Repos)
                {
                    try
                    {
                        var list = ProjectLibrary.FetchReleases(repo, force);
                        if (list.Count > 0) rows.Add(list[0]);
                        else errors.Add(repo + "：暂无 Release");
                    }
                    catch (Exception ex) { errors.Add(repo + "：" + ex.Message); }
                }
                _projBusy = false;
                UI(delegate
                {
                    _releaseRows = rows;
                    _lbReleases.BeginUpdate();
                    _lbReleases.Items.Clear();
                    foreach (var r in rows) _lbReleases.Items.Add(r.Repo + " " + r.Tag);
                    _lbReleases.EndUpdate();
                    if (rows.Count > 0) _lbReleases.SelectedIndex = 0;
                    var sb = new StringBuilder();
                    foreach (var r in rows) sb.AppendLine(r.Repo + " → " + r.Tag + (r.IsNew ? "  [NEW]" : ""));
                    if (errors.Count > 0) { sb.AppendLine(); sb.AppendLine("部分仓库："); foreach (var e in errors) sb.AppendLine("  · " + e); }
                    _txtProjDetail.Text = sb.ToString().Replace("\n", "\r\n");
                });
            });
        }

        void ShowSelectedReleaseDetail()
        {
            int idx = _lbReleases.SelectedIndex;
            if (idx < 0 || idx >= _releaseRows.Count) return;
            var r = _releaseRows[idx];
            var sb = new StringBuilder();
            sb.AppendLine("项目：" + r.Repo);
            sb.AppendLine("版本：" + r.Tag + (string.IsNullOrEmpty(r.Name) ? "" : "  " + r.Name) + (r.IsNew ? "   【NEW 新发布】" : ""));
            sb.AppendLine("发布时间：" + Aurora.FormatTime(r.PublishedAt));
            sb.AppendLine("发布页：" + r.ReleasePageUrl);
            sb.AppendLine();
            sb.AppendLine("下载资产：");
            if (r.Assets.Count == 0) sb.AppendLine("  （该 Release 没有上传附件）");
            foreach (var a in r.Assets)
            {
                sb.AppendLine("  · " + AssetLabel(a));
                sb.AppendLine("      " + a.Url);
            }
            sb.AppendLine();
            sb.AppendLine("更新说明：");
            sb.AppendLine(string.IsNullOrEmpty(r.Notes) ? "（无）" : r.Notes);
            _txtProjDetail.Text = sb.ToString().Replace("\r\n", "\n").Replace("\n", "\r\n");
        }

        void MarkAllReleasesRead()
        {
            var updates = new Dictionary<string, string>();
            foreach (var r in _releaseRows) updates[r.Repo] = r.Tag;
            if (updates.Count == 0) return;
            ProjectLibrary.MarkSeen(updates);
            foreach (var r in _releaseRows) r.IsNew = false;
            _lbReleases.Invalidate();
            _txtProjDetail.Text = "已把全部项目标记为已读，之后只有新发布的版本才会显示 NEW。";
        }

        void OpenSelectedRelease()
        {
            int idx = _lbReleases.SelectedIndex;
            if (idx < 0 || idx >= _releaseRows.Count) return;
            var r = _releaseRows[idx];
            string url = r.ReleasePageUrl;
            foreach (var a in r.Assets)
                if (a.Name != null && (a.Name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) || a.Name.EndsWith(".zip", StringComparison.OrdinalIgnoreCase)))
                { url = a.Url; break; }
            Aurora.OpenUrl(url);
        }

        // ============================================================
        // 页面 4：精选插件
        // ============================================================
        static readonly string[,] CuratedPluginTable = new string[,]
        {
            { "dshmarket", "插件市场：浏览 / 搜索 / 一键安装社区插件" },
            { "dsh-update-checker", "更新检查：自动检查插件与内核更新" },
            { "dsh-session-manager", "会话管理器：历史会话搜索、归档、批量整理" },
            { "dsh-config-manager", "可视化配置管理：模型、通道、参数面板" },
            { "dsh-plugin-save-token", "Token 管家：统计 / 保存各平台 Token 用量" },
            { "dsh-tokenbank", "Token 银行：用量看板与消耗分析" },
            { "dsh-vision-router", "视觉路由：给纯文本模型接入识图能力" },
            { "dsh-context", "上下文管理：长对话压缩与上下文控制" },
            { "dsh-client-auto-continue", "自动继续：回复中断自动续写" },
            { "dsh-fish-memory", "记忆系统：跨会话长期记忆" },
            { "dsh-univer-office", "Office 文档：直接读写 Word / Excel / PPT" },
            { "dsh-nvidia-models-panel", "NVIDIA 模型面板：快速切换 NIM 模型" },
            { "dsh-tabbit", "Tabbit 模型接入面板" },
            { "dsh-doubao-image", "豆包生图：在对话里直接生成图片" },
            { "@ebony-vinyl/dsh-our-free-model", "免费模型聚合接入" },
            { "dsh-unlag", "流畅度优化：减少界面卡顿" },
            { "dsh-cost-meter", "费用统计：按会话 / 模型统计花费" },
            { "dsh-ops", "运维面板：服务状态、日志与诊断" },
            { "@michengai/dsh-skills-manager", "技能管理：安装 / 管理 Agent 技能" },
            { "dsh-connect-workbuddy", "连接 WorkBuddy 工作台" },
            { "ds-bot", "机器人连接：消息平台 Bot 接入" },
            { "@liustack/modlens", "模型透视镜：查看与对比模型能力" },
            { "@liustack/modsearch", "联网搜索增强：为模型提供搜索工具" },
        };

        Panel BuildPluginsPage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;

            var top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 82;
            top.Paint += delegate (object s, PaintEventArgs e)
            {
                var r = new Rectangle(0, 0, top.Width - 1, top.Height - 1);
                Aurora.DrawCard(e.Graphics, r, 18);
                Aurora.DrawText(e.Graphics, "精选插件  ·  官方自带之外，这些第三方插件特别有用", Aurora.FontH1, Aurora.Text,
                    new Rectangle(20, 8, 760, 28), StringAlignment.Near, StringAlignment.Center);
                Aurora.DrawText(e.Graphics, "勾选后点「安装所选插件」即可通过随包内置的 pnpm 装进当前 profile，装完自动重启服务生效。绿色 = 已安装。", Aurora.FontSmall, Aurora.SubText,
                    new Rectangle(20, 40, 900, 24), StringAlignment.Near, StringAlignment.Center);
            };

            var bar = new Panel();
            bar.Dock = DockStyle.Top;
            bar.Height = 52;
            var btnMissing = MakeButton("勾选缺失插件", "secondary", 128);
            btnMissing.Location = new Point(0, 10);
            btnMissing.Click += delegate { CheckAllMissingPlugins(); };
            var btnInstall = MakeButton("安装所选插件并重启", "primary", 176);
            btnInstall.Location = new Point(138, 10);
            btnInstall.Click += delegate { InstallCheckedPlugins(); };
            bar.Controls.Add(btnMissing);
            bar.Controls.Add(btnInstall);

            _clPlugins = new CheckedListBox();
            _clPlugins.Dock = DockStyle.Fill;
            _clPlugins.CheckOnClick = true;
            _clPlugins.BackColor = Aurora.BgDeep;
            _clPlugins.ForeColor = Aurora.Text;
            _clPlugins.BorderStyle = BorderStyle.None;
            _clPlugins.Font = Aurora.FontBase;
            _clPlugins.DrawMode = DrawMode.OwnerDrawFixed;
            _clPlugins.ItemHeight = 44;
            _clPlugins.DrawItem += delegate (object s, DrawItemEventArgs e)
            {
                if (e.Index < 0 || e.Index >= _clPlugins.Items.Count) return;
                var p = _clPlugins.Items[e.Index] as CuratedPlugin;
                if (p == null) return;
                bool sel = (e.State & DrawItemState.Selected) == DrawItemState.Selected;
                using (var bg = new SolidBrush(sel ? Aurora.SoftBlue : Aurora.BgDeep))
                    e.Graphics.FillRectangle(bg, e.Bounds);
                bool isChecked = _clPlugins.GetItemChecked(e.Index);
                var cb = new Rectangle(e.Bounds.X + 6, e.Bounds.Y + 13, 17, 17);
                CheckBoxRenderer.DrawCheckBox(e.Graphics, cb.Location,
                    isChecked ? System.Windows.Forms.VisualStyles.CheckBoxState.CheckedNormal : System.Windows.Forms.VisualStyles.CheckBoxState.UncheckedNormal);
                Aurora.DrawText(e.Graphics, p.Name, Aurora.FontBold, sel ? Aurora.AccentDeep : Aurora.Text,
                    new Rectangle(e.Bounds.X + 32, e.Bounds.Y + 4, 460, 20), StringAlignment.Near, StringAlignment.Center);
                Aurora.DrawText(e.Graphics, p.Desc, Aurora.FontSmall, Aurora.SubText,
                    new Rectangle(e.Bounds.X + 32, e.Bounds.Y + 23, 760, 18), StringAlignment.Near, StringAlignment.Center);
                var badge = new Rectangle(e.Bounds.Right - 84, e.Bounds.Y + 11, 68, 22);
                if (p.Installed)
                {
                    Aurora.FillRound(e.Graphics, badge, 11, Aurora.SoftGreen);
                    Aurora.DrawText(e.Graphics, "已安装", Aurora.FontTiny, Aurora.Green, badge, StringAlignment.Center, StringAlignment.Center);
                }
                else
                {
                    Aurora.FillRound(e.Graphics, badge, 11, Aurora.SoftBlue);
                    Aurora.DrawText(e.Graphics, "可安装", Aurora.FontTiny, Aurora.AccentDeep, badge, StringAlignment.Center, StringAlignment.Center);
                }
            };

            _lblPlugStatus = MakeLabel("就绪。建议先点「勾选缺失插件」再安装。", Aurora.FontSmall, Aurora.SubText);
            _lblPlugStatus.Dock = DockStyle.Bottom;
            _lblPlugStatus.Height = 30;

            page.Controls.Add(_clPlugins);
            page.Controls.Add(_lblPlugStatus);
            page.Controls.Add(bar);
            page.Controls.Add(top);
            return page;
        }

        string ProfileDir { get { return Path.Combine(Program.DataDir, "profiles", "web"); } }

        HashSet<string> ReadInstalledPlugins()
        {
            var set = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            try
            {
                string pkg = Path.Combine(ProfileDir, "package.json");
                if (!File.Exists(pkg)) return set;
                var ser = new JavaScriptSerializer();
                var root = ser.Deserialize<Dictionary<string, object>>(File.ReadAllText(pkg, Encoding.UTF8).TrimStart('\uFEFF'));
                object depsObj;
                var deps = root != null && root.TryGetValue("dependencies", out depsObj) ? depsObj as Dictionary<string, object> : null;
                if (deps != null) foreach (var k in deps.Keys) set.Add(k);
            }
            catch { }
            return set;
        }

        void ReloadPluginStates()
        {
            if (_plugBusy || _clPlugins == null) return;
            var installed = ReadInstalledPlugins();
            bool changed = _plugins.Count == 0;
            if (_plugins.Count == 0)
            {
                for (int i = 0; i < CuratedPluginTable.GetLength(0); i++)
                    _plugins.Add(new CuratedPlugin { Name = CuratedPluginTable[i, 0], Desc = CuratedPluginTable[i, 1] });
            }
            foreach (var p in _plugins) p.Installed = installed.Contains(p.Name);
            _clPlugins.BeginUpdate();
            _clPlugins.Items.Clear();
            foreach (var p in _plugins) { _clPlugins.Items.Add(p, false); }
            _clPlugins.EndUpdate();
            int inst = 0;
            foreach (var p in _plugins) if (p.Installed) inst++;
            _lblPlugStatus.Text = "共 " + _plugins.Count + " 个精选插件，已安装 " + inst + " 个。" + (changed ? "点「勾选缺失插件」可一键选中所有未安装的。" : "");
        }

        void CheckAllMissingPlugins()
        {
            for (int i = 0; i < _clPlugins.Items.Count; i++)
            {
                var p = _clPlugins.Items[i] as CuratedPlugin;
                _clPlugins.SetItemChecked(i, p != null && !p.Installed);
            }
            _lblPlugStatus.Text = "已勾选所有未安装的精选插件。点「安装所选插件并重启」开始安装。";
        }

        void InstallCheckedPlugins()
        {
            if (_plugBusy) return;
            // 内核 0.2.2 系列下，dsh-ops 与 dsh-univer-office 的最新版要求内核 0.3.x，
            // 安装时必须钉到最后一个兼容版本，否则装完反而让服务起不来。
            bool legacyKernel = Program.KernelVersion.StartsWith("0.2.2", StringComparison.Ordinal);
            var names = new List<string>();
            var specs = new List<string>();
            for (int i = 0; i < _clPlugins.Items.Count; i++)
            {
                if (!_clPlugins.GetItemChecked(i)) continue;
                var p = _clPlugins.Items[i] as CuratedPlugin;
                if (p == null) continue;
                names.Add(p.Name);
                string spec = p.Name;
                if (legacyKernel && p.Name == "dsh-ops") spec = "dsh-ops@0.5.7";
                else if (legacyKernel && p.Name == "dsh-univer-office") spec = "dsh-univer-office@0.7.1";
                specs.Add(spec);
            }
            if (names.Count == 0)
            {
                MessageBox.Show(this, "还没有勾选任何插件。", Program.AppName, MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }
            var confirm = MessageBox.Show(this,
                "即将安装 " + names.Count + " 个插件：\r\n\r\n" + string.Join("、", names.ToArray()) +
                (legacyKernel ? "\r\n\r\n（已自动锁定 dsh-ops@0.5.7 / dsh-univer-office@0.7.1 以兼容当前内核）" : "") +
                "\r\n\r\n安装完成后会自动重启服务让插件生效（会中断正在运行的任务），过程中界面可能短暂显示刷新，请稍候。继续吗？",
                "安装精选插件", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
            if (confirm != DialogResult.Yes) return;
            _plugBusy = true;
            string logFile = Path.Combine(Program.AppDir, ".kkgo", "plugin-install.log");
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    UI(delegate { _lblPlugStatus.Text = "正在安装插件（" + names.Count + " 个），可能需要 1-3 分钟…"; });
                    string node = Path.Combine(Program.AppDir, "runtime", "node.exe");
                    string pnpmCmd = Path.Combine(Program.AppDir, "tools", "pnpm", "pnpm.cmd");
                    if (!File.Exists(pnpmCmd) || !File.Exists(node))
                    {
                        UI(delegate { _lblPlugStatus.Text = "安装失败：安装包缺少内置 pnpm。"; });
                        return;
                    }
                    string quoted = "";
                    foreach (var s in specs) quoted += " \"" + s + "\"";
                    // 用户级环境变量 npm_config_store_dir 会压过 .npmrc，且随包 pnpm 11 只认新前缀
                    // pnpm_config_store_dir；必须清掉旧变量并把真实 store 路径传给 pnpm 11，否则报
                    // ERR_PNPM_UNEXPECTED_STORE 或 EPERM。
                    string storeBase = Program.GetProfileRealStoreBase(ProfileDir);
                    string lines =
                        "set \"NODE_OPTIONS=\"\r\n" +
                        "set \"NODE_PATH=\"\r\n" +
                        "set \"npm_config_store_dir=\"\r\n" +
                        (storeBase.Length > 0 ? "set \"pnpm_config_store_dir=" + storeBase + "\"\r\n" : "") +
                        "call \"" + pnpmCmd + "\" add" + quoted + " --dir \"" + ProfileDir + "\" --config.confirm-modules-purge=false > \"" + logFile + "\" 2>&1\r\n";
                    string tail;
                    int exit = ProcessRunner.RunCmd(lines, ProfileDir, logFile, 8 * 60 * 1000, out tail);
                    Program.Log("精选插件安装 exit=" + exit + " " + tail);
                    if (exit != 0)
                    {
                        UI(delegate { _lblPlugStatus.Text = "安装失败（exit=" + exit + "）：" + tail.Replace("\r", " ").Replace("\n", " "); });
                        return;
                    }
                    UI(delegate { _lblPlugStatus.Text = "插件已安装完成，正在重启服务使其生效…"; });
                    RestartServiceDelegate restart = Program.Tray != null ? new RestartServiceDelegate(Program.Tray.RestartServiceSync) : null;
                    bool ok = restart != null && restart(150);
                    _plugBusy = false;
                    UI(delegate
                    {
                        ReloadPluginStates();
                        _lblPlugStatus.Text = ok
                            ? "已安装 " + names.Count + " 个插件并重启服务，界面已刷新。"
                            : "插件已写入 profile，但服务重启未确认成功，请点「健康中心 → 一键修复」或稍后手动重启。";
                    });
                }
                catch (Exception ex)
                {
                    _plugBusy = false;
                    UI(delegate { _lblPlugStatus.Text = "安装异常：" + ex.Message; });
                }
                finally { _plugBusy = false; }
            });
        }

        // ============================================================
        // 页面 5：更新记录
        // ============================================================
        Panel BuildChangelogPage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;
            page.Paint += delegate (object s, PaintEventArgs e)
            {
                var r = new Rectangle(0, 0, page.Width - 1, page.Height - 1);
                Aurora.FillRound(e.Graphics, r, 14, Aurora.BgPanel);
                Aurora.DrawRound(e.Graphics, r, 14, Aurora.Line, 1f);
            };
            _txtChangelog = new TextBox();
            _txtChangelog.Multiline = true;
            _txtChangelog.ReadOnly = true;
            _txtChangelog.ScrollBars = ScrollBars.Vertical;
            _txtChangelog.BorderStyle = BorderStyle.None;
            _txtChangelog.BackColor = Aurora.BgPanel;
            _txtChangelog.ForeColor = Aurora.SubText;
            _txtChangelog.Font = Aurora.FontBase;
            _txtChangelog.SetBounds(18, 14, 800, 520);
            _txtChangelog.Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right;
            _txtChangelog.Text = "（正在加载更新记录…）";
            page.Controls.Add(_txtChangelog);
            page.VisibleChanged += delegate
            {
                if (!page.Visible || _changelogLoaded) return;
                _changelogLoaded = true;
                try
                {
                    string p = Path.Combine(Program.AppDir, "docs", "更新记录.md");
                    if (File.Exists(p)) _txtChangelog.Text = File.ReadAllText(p, Encoding.UTF8).Replace("\r\n", "\n").Replace("\n", "\r\n");
                    else _txtChangelog.Text = "未找到内置更新记录文件 docs\\更新记录.md";
                }
                catch (Exception ex) { _txtChangelog.Text = "读取更新记录失败：" + ex.Message; }
            };
            return page;
        }

        // ============================================================
        // 页面 6：健康中心（小白友好：体检 + 一键修复）
        // ============================================================
        Panel BuildHealthPage()
        {
            var page = new Panel();
            page.Dock = DockStyle.Fill;
            page.BackColor = Aurora.BgDeep;

            var top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 92;
            top.Paint += delegate (object s, PaintEventArgs e)
            {
                var r = new Rectangle(0, 0, top.Width - 1, top.Height - 1);
                Aurora.DrawCard(e.Graphics, r, 18);
                Aurora.DrawText(e.Graphics, "健康中心  ·  一键体检 + 一键修复", Aurora.FontH1, Aurora.Text,
                    new Rectangle(20, 12, 760, 28), StringAlignment.Near, StringAlignment.Center);
                Aurora.DrawText(e.Graphics, "自动检查内核 / 运行时 / 插件依赖 / js-yaml / pnpm store / 不兼容插件 / 服务端口；发现问题点「一键修复并重启」即可，无需懂命令行。", Aurora.FontSmall, Aurora.SubText,
                    new Rectangle(20, 46, 900, 34), StringAlignment.Near, StringAlignment.Center);
            };

            var bar = new Panel();
            bar.Dock = DockStyle.Top;
            bar.Height = 52;
            _btnHealthCheck = MakeButton("重新体检", "secondary", 108);
            _btnHealthCheck.Location = new Point(0, 10);
            _btnHealthCheck.Click += delegate { RunHealthCheck(); };
            _btnHealthFix = MakeButton("一键修复并重启", "primary", 160);
            _btnHealthFix.Location = new Point(118, 10);
            _btnHealthFix.Enabled = false;
            _btnHealthFix.Click += delegate { FixHealth(); };
            var tip = MakeLabel("修复前自动备份，完成后安全重启（会中断运行中的任务）。", Aurora.FontSmall, Aurora.SubText);
            tip.SetBounds(294, 19, 520, 22);
            bar.Controls.Add(_btnHealthCheck);
            bar.Controls.Add(_btnHealthFix);
            bar.Controls.Add(tip);

            var box = new Panel();
            box.Dock = DockStyle.Fill;
            box.BackColor = Aurora.BgPanel;
            box.Padding = new Padding(14, 10, 14, 10);
            box.Paint += delegate (object s, PaintEventArgs e) { Aurora.DrawRound(e.Graphics, new Rectangle(0, 0, box.Width - 1, box.Height - 1), 12, Aurora.Line, 1f); };
            _txtHealth = new TextBox();
            _txtHealth.Dock = DockStyle.Fill;
            _txtHealth.Multiline = true;
            _txtHealth.ReadOnly = true;
            _txtHealth.ScrollBars = ScrollBars.Vertical;
            _txtHealth.BorderStyle = BorderStyle.None;
            _txtHealth.BackColor = Aurora.BgPanel;
            _txtHealth.ForeColor = Aurora.Text;
            _txtHealth.Font = Aurora.FontBase;
            _txtHealth.Text = "正在准备体检…";
            box.Controls.Add(_txtHealth);

            page.Controls.Add(box);
            page.Controls.Add(bar);
            page.Controls.Add(top);
            return page;
        }

        static string ReadPkgVersion(string packageJsonPath)
        {
            try
            {
                if (!File.Exists(packageJsonPath)) return null;
                var m = Regex.Match(File.ReadAllText(packageJsonPath, Encoding.UTF8).TrimStart('\uFEFF'), "\"version\"\\s*:\\s*\"([^\"]+)\"");
                return m.Success ? m.Groups[1].Value : null;
            }
            catch { return null; }
        }

        static bool TcpPortOpen(int port)
        {
            try
            {
                using (var c = new System.Net.Sockets.TcpClient())
                {
                    var ar = c.BeginConnect("127.0.0.1", port, null, null);
                    if (!ar.AsyncWaitHandle.WaitOne(1500)) return false;
                    c.EndConnect(ar);
                    return c.Connected;
                }
            }
            catch { return false; }
        }

        static void AppendCheck(StringBuilder sb, string title, bool ok, bool warnOnly, string detail, ref int fails)
        {
            if (!ok && !warnOnly) fails++;
            sb.AppendLine((ok ? "  [正常] " : (warnOnly ? "  [提示] " : "  [需修复] ")) + title);
            if (!string.IsNullOrEmpty(detail)) sb.AppendLine("          " + detail);
        }

        string BuildHealthReport(out int fails)
        {
            int f = 0;
            var sb = new StringBuilder();
            sb.AppendLine("KK Go 健康体检报告  ·  " + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"));
            sb.AppendLine();
            sb.AppendLine("一、程序与运行时");
            sb.AppendLine("----------------------------------------");
            string node = Path.Combine(Program.AppDir, "runtime", "node.exe");
            AppendCheck(sb, "内置 Node.js 运行时", File.Exists(node), false, File.Exists(node) ? "runtime\\node.exe 正常" : "缺少 runtime\\node.exe，请重新安装 KK Go", ref f);
            string binJs = Path.Combine(Program.AppDir, "dsh", "lib", "bin.js");
            AppendCheck(sb, "DSH 内核文件", File.Exists(binJs), false, "当前内核版本：" + Program.CurrentKernelVersion, ref f);
            string pnpmCjs = Path.Combine(Program.AppDir, "tools", "pnpm", "bin", "pnpm.cjs");
            string pnpmVer = ReadPkgVersion(Path.Combine(Program.AppDir, "tools", "pnpm", "package.json"));
            int pmaj = 0;
            if (!string.IsNullOrEmpty(pnpmVer)) { try { pmaj = int.Parse(pnpmVer.Split('.')[0]); } catch { } }
            AppendCheck(sb, "内置 pnpm", File.Exists(pnpmCjs) && pmaj >= 11, false,
                pnpmVer == null ? "缺少内置 pnpm" : ("版本 " + pnpmVer + (pmaj >= 11 ? "（正常）" : "，版本过旧，插件安装会报 store/链接错误")), ref f);
            string bundledYaml = ReadPkgVersion(Path.Combine(Program.AppDir, "tools", "kkgo", "deps", "js-yaml", "package.json"));
            bool bundledYamlOk = bundledYaml != null && bundledYaml.StartsWith("5.");
            AppendCheck(sb, "随包 js-yaml 5.x（离线修复依赖）", bundledYamlOk, false, bundledYaml == null ? "缺少 tools\\kkgo\\deps\\js-yaml" : ("版本 " + bundledYaml), ref f);

            sb.AppendLine();
            sb.AppendLine("二、Profile 与插件依赖");
            sb.AppendLine("----------------------------------------");
            string profileDir = ProfileDir;
            string pkg = Path.Combine(profileDir, "package.json");
            string pkgText = "";
            try { if (File.Exists(pkg)) pkgText = File.ReadAllText(pkg, Encoding.UTF8); } catch { }
            AppendCheck(sb, "用户 Profile", File.Exists(pkg), false, profileDir, ref f);
            string yamlVer = ReadPkgVersion(Path.Combine(profileDir, "node_modules", "js-yaml", "package.json"));
            bool yamlOk = yamlVer != null && yamlVer.StartsWith("5.");
            AppendCheck(sb, "profile 的 js-yaml 版本", yamlOk, false,
                yamlVer == null ? "未找到 profile\\node_modules\\js-yaml（需要 5.x，修复会离线补齐）" : (yamlOk ? "版本 " + yamlVer + "（config-manager 可正常导入）" : "版本 " + yamlVer + "，config-manager 导入会失败，需要 5.x"), ref f);

            bool badPkgOverride = Regex.IsMatch(pkgText, "\"js-yaml\"\\s*:\\s*\"[34]\\.");
            string ws = Path.Combine(profileDir, "pnpm-workspace.yaml");
            bool badWsOverride = false;
            if (File.Exists(ws))
            {
                try { badWsOverride = Regex.IsMatch(File.ReadAllText(ws, Encoding.UTF8), "(?im)^[ \\t]+['\"]?js-yaml['\"]?[ \\t]*:[^\\r\\n]+"); } catch { }
            }
            bool badYamlOverride = badPkgOverride || badWsOverride;
            AppendCheck(sb, "js-yaml 错误覆写（3.x/4.x）", !badYamlOverride, false,
                badYamlOverride ? "发现坏的 js-yaml 覆写，会让配置管理插件崩溃" : "未发现坏覆写", ref f);

            bool hasOps = pkgText.Contains("\"dsh-ops\"");
            bool hasOffice = pkgText.Contains("\"dsh-univer-office\"");
            if (Program.KernelVersion.StartsWith("0.2.2", StringComparison.Ordinal))
            {
                bool opsBad = false, officeBad = false;
                var mo = Regex.Match(pkgText, "\"dsh-ops\"\\s*:\\s*\"([^\"]+)\"");
                if (mo.Success && mo.Groups[1].Value != "0.5.7") opsBad = true;
                var mu = Regex.Match(pkgText, "\"dsh-univer-office\"\\s*:\\s*\"([^\"]+)\"");
                if (mu.Success && mu.Groups[1].Value != "0.7.1") officeBad = true;
                if (hasOps) AppendCheck(sb, "dsh-ops 版本兼容当前内核 0.2.2", !opsBad, false, opsBad ? ("当前 " + mo.Groups[1].Value + " 需要内核 0.3.x，应钉到 0.5.7") : "0.5.7（兼容）", ref f);
                if (hasOffice) AppendCheck(sb, "dsh-univer-office 版本兼容当前内核 0.2.2", !officeBad, false, officeBad ? ("当前 " + mu.Groups[1].Value + " 需要内核 0.3.x，应钉到 0.7.1") : "0.7.1（兼容）", ref f);
            }

            string storeBase = Program.GetProfileRealStoreBase(profileDir);
            string npmrc = Path.Combine(profileDir, ".npmrc");
            string configured = null;
            try
            {
                if (File.Exists(npmrc))
                {
                    var cm = Regex.Match(File.ReadAllText(npmrc, Encoding.UTF8), "(?im)^\\s*store-dir\\s*=\\s*(.+?)\\s*$");
                    if (cm.Success) configured = cm.Groups[1].Value.Trim().Trim('"');
                }
            }
            catch { }
            bool storeOk = storeBase.Length == 0 || (configured != null && string.Equals(configured.TrimEnd('\\'), storeBase.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase));
            AppendCheck(sb, "pnpm store 与 node_modules 对齐", storeOk, storeBase.Length == 0,
                storeBase.Length == 0 ? "尚未记录 store（新安装可忽略）" : (storeOk ? "store-dir=" + configured : "node_modules 使用 " + storeBase + "，但 .npmrc 是 " + (configured ?? "未设置") + "，插件安装会报 Unexpected store"), ref f);

            bool modulesYaml = File.Exists(Path.Combine(profileDir, "node_modules", ".modules.yaml"));
            AppendCheck(sb, "插件依赖目录 node_modules", modulesYaml, false, modulesYaml ? "已安装依赖清单存在" : "缺少 node_modules\\.modules.yaml，一键修复会重新安装", ref f);

            sb.AppendLine();
            sb.AppendLine("三、服务状态");
            sb.AppendLine("----------------------------------------");
            bool portOk = TcpPortOpen(Program.Port);
            AppendCheck(sb, "本地服务端口 " + Program.Port, portOk, false, portOk ? "端口可连通，服务在线" : "端口未连通：服务可能正在启动/被防火墙拦截，可在修复后重启", ref f);

            sb.AppendLine();
            sb.AppendLine("----------------------------------------");
            sb.AppendLine(f == 0 ? "体检结果：一切正常，无需修复。" : ("体检结果：发现 " + f + " 项需要修复，点击「一键修复并重启」即可自动处理。"));
            fails = f;
            return sb.ToString();
        }

        void RunHealthCheck()
        {
            if (_healthBusy) return;
            _healthBusy = true;
            UI(delegate
            {
                if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = "正在体检，请稍候…";
                if (_btnHealthCheck != null) _btnHealthCheck.Enabled = false;
                if (_btnHealthFix != null) _btnHealthFix.Enabled = false;
            });
            ThreadPool.QueueUserWorkItem(delegate
            {
                int fails = 0;
                string report;
                try { report = BuildHealthReport(out fails); }
                catch (Exception ex) { report = "体检异常：" + ex.Message; fails = 1; }
                _healthBusy = false;
                UI(delegate
                {
                    if (_txtHealth == null || _txtHealth.IsDisposed) return;
                    _txtHealth.Text = report.Replace("\n", "\r\n").Replace("\r\r\n", "\r\n");
                    if (_btnHealthCheck != null) _btnHealthCheck.Enabled = true;
                    if (_btnHealthFix != null) _btnHealthFix.Enabled = fails > 0;
                });
            });
        }

        void FixHealth()
        {
            if (_healthBusy) return;
            var confirm = MessageBox.Show(this,
                "一键修复会自动完成：\r\n" +
                "  1) 清理坏掉的 js-yaml / cordis 覆写，补齐 js-yaml 5.x；\r\n" +
                "  2) 对齐 pnpm store，把不兼容当前内核的插件钉到兼容版本；\r\n" +
                "  3) 用随包 pnpm 重新同步插件依赖；\r\n" +
                "  4) 安全重启服务（会中断正在运行的任务）。\r\n\r\n" +
                "所有修改前都会自动备份配置。继续修复吗？",
                "健康中心 · 一键修复", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
            if (confirm != DialogResult.Yes) return;
            _healthBusy = true;
            UI(delegate
            {
                if (_btnHealthCheck != null) _btnHealthCheck.Enabled = false;
                if (_btnHealthFix != null) _btnHealthFix.Enabled = false;
                if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = "正在准备修复…";
            });
            ThreadPool.QueueUserWorkItem(delegate
            {
                string err = null;
                bool ok = false;
                Action<string> report = delegate (string msg)
                {
                    Program.Log("健康中心: " + msg);
                    UI(delegate { if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = msg; });
                };
                try
                {
                    ok = Program.Tray != null && Program.Tray.HealthFixSync(report, out err);
                }
                catch (Exception ex) { err = ex.Message; }
                if (!ok)
                {
                    _healthBusy = false;
                    string failMsg = "修复未完成：" + (err ?? "未知错误");
                    UI(delegate
                    {
                        if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = failMsg;
                        if (_btnHealthCheck != null) _btnHealthCheck.Enabled = true;
                        if (_btnHealthFix != null) _btnHealthFix.Enabled = true;
                    });
                    return;
                }
                UI(delegate { if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = "配置与依赖已修复，正在安全重启服务（可能需要 1-2 分钟）…"; });
                bool restarted = false;
                try { restarted = Program.Tray != null && Program.Tray.RestartServiceSync(150); }
                catch (Exception ex) { Program.Log("健康中心重启异常: " + ex.Message); }
                int fails = 0;
                string rep;
                try { rep = BuildHealthReport(out fails); }
                catch (Exception ex) { rep = "复检失败：" + ex.Message; fails = 1; }
                _healthBusy = false;
                string head = restarted ? "修复完成，服务已重启。\r\n\r\n" : "修复完成，但服务重启未确认成功，请手动关闭后重新打开 KK Go。\r\n\r\n";
                UI(delegate
                {
                    if (_txtHealth != null && !_txtHealth.IsDisposed) _txtHealth.Text = (head + rep).Replace("\n", "\r\n").Replace("\r\r\n", "\r\n");
                    if (_btnHealthCheck != null) _btnHealthCheck.Enabled = true;
                    if (_btnHealthFix != null) _btnHealthFix.Enabled = fails > 0;
                });
            });
        }
    }
}