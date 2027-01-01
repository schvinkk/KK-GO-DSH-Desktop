// KK Go 桌面版 —— 托盘启动器 + 服务监护 + 崩溃自愈
// 编译：见 build.ps1 第 4 步。目标 .NET Framework 4.x (csc.exe)。
// 职责（README 工作方式）：
//   * 单实例互斥（重复启动 → 通知已有实例打开窗口）
//   * 确保 %USERPROFILE%\.dsh\profiles\web 存在
//   * 若端口已有服务 → 接管；否则启动 runtime\node.exe dsh\lib\bin.js --profile web --port 18632
//   * 等待就绪 → 消息循环后弹出 WebView2 窗口（DshClient.OpenWindow）
//   * 托盘常驻：监护服务进程，崩溃/退出时自动重启（自愈），重启/停止/开机自启/退出
//   * 日志轮转：desktop.log 超 1MB 自动归档
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net.NetworkInformation;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;

namespace DshGo
{
    internal static class Program
    {
        internal const string AppName = "KK Go";
        // 版本信息：build.ps1 在出包前会把这一段同步为 build.config.json 的版本，
        // 供「关于」「检查更新」显示与比对，确保用户看到的就是实际安装的版本。
        internal const string AppVersion = "3.17.0";
        internal const string KernelVersion = "0.2.2-rc.5";
        /// <summary>当前托盘实例（更新中心 / 内核升级回调需要）。</summary>
        internal static TrayApp Tray;
        /// <summary>实际安装的内核版本：以 app\dsh\package.json 为准（内核升级后会变化）。</summary>
        internal static string CurrentKernelVersion
        {
            get
            {
                try
                {
                    string pkg = Path.Combine(AppDir, "dsh", "package.json");
                    if (File.Exists(pkg))
                    {
                        var m = Regex.Match(File.ReadAllText(pkg, Encoding.UTF8), "\"version\"\\s*:\\s*\"([^\"]+)\"");
                        if (m.Success) return m.Groups[1].Value;
                    }
                }
                catch { }
                return KernelVersion;
            }
        }
        internal static void ResetActualPort() { _actualPort = 0; }
        internal static void OverridePort(int p) { _actualPort = 0; _requestedPort = p; Log("切换服务端口到 " + p); }
        internal const string RepoLatestUrl = "https://api.github.com/repos/schvinkk/KK-GO-DSH-Desktop/releases/latest";
        internal const string RepoReleasesUrl = "https://github.com/schvinkk/KK-GO-DSH-Desktop/releases";
        // 单实例名与端口解耦：早期版本把端口号写进 Mutex 名，导致 DSH_PORT 一变
        // 就变成"多实例"，两个进程抢同一个端口，第二个的 webserver 插件起不来
        // （dsh: startup failed: required plugins did not activate）。
        // 单实例互斥名。构建期冒烟测试会设置 KKGO_MUTEX_SUFFIX 使用独立互斥名，
        // 避免用户已经开着 KK Go 时冒烟进程被单实例逻辑当成"重复启动"直接退出。
        internal static string MutexName
        {
            get
            {
                string suffix = Environment.GetEnvironmentVariable("KKGO_MUTEX_SUFFIX");
                return @"Local\KKGo-SingleInstance" + (suffix ?? string.Empty);
            }
        }
        internal const int DefaultPort = 18632;
        // 注意：build.ps1 用 .NET Framework 4.0 自带的 csc.exe（C# 5），
        // 不支持 C# 6 表达式体属性（=>），故一律写成传统 get 访问器。
        internal static string AppDir { get { return AppDomain.CurrentDomain.BaseDirectory; } }

        // ── Node.js 运行时（可独立升级 / 切换 / 回退，与 DSH 内核解耦）──────────────
        // 默认使用随安装包内置的 runtime\node.exe；用户在「更新中心 → 内核升级 → Node 运行时」
        // 下载新版后写入 .kkgo\node-runtime.txt（值为 runtime-versions 下的目录名），
        // 启动、健康修复、手机访问桥、内核升级全部走 NodeExe，不绑死某一个 Node 版本。
        internal static string NodeRuntimeRoot { get { return Path.Combine(AppDir, "runtime-versions"); } }
        internal static string NodeActiveFile { get { return Path.Combine(AppDir, ".kkgo", "node-runtime.txt"); } }
        internal static string NodeRuntimeDir
        {
            get
            {
                try
                {
                    if (File.Exists(NodeActiveFile))
                    {
                        string name = File.ReadAllText(NodeActiveFile).Trim();
                        if (name.Length > 0 && name.IndexOfAny(Path.GetInvalidFileNameChars()) < 0
                            && name.IndexOf("..", StringComparison.Ordinal) < 0)
                        {
                            string dir = Path.Combine(NodeRuntimeRoot, name);
                            if (File.Exists(Path.Combine(dir, "node.exe"))) return dir;
                        }
                    }
                }
                catch { }
                return Path.Combine(AppDir, "runtime");
            }
        }
        internal static string NodeExe { get { return Path.Combine(NodeRuntimeDir, "node.exe"); } }
        internal static string NpmCli
        {
            get
            {
                string p = Path.Combine(NodeRuntimeDir, "node_modules", "npm", "bin", "npm-cli.js");
                if (File.Exists(p)) return p;
                return Path.Combine(AppDir, "runtime", "node_modules", "npm", "bin", "npm-cli.js");
            }
        }
        internal static string GetProcessPathSafe(int pid)
        {
            try { var p = Process.GetProcessById(pid); if (p.HasExited) return ""; return p.MainModule.FileName; }
            catch { return ""; }
        }
        internal static bool IsOurNodePath(string path)
        {
            try
            {
                string full = Path.GetFullPath(path);
                if (string.Equals(full, Path.GetFullPath(Path.Combine(AppDir, "runtime", "node.exe")), StringComparison.OrdinalIgnoreCase))
                    return true;
                string root = Path.GetFullPath(NodeRuntimeRoot) + Path.DirectorySeparatorChar;
                return full.StartsWith(root, StringComparison.OrdinalIgnoreCase)
                    && string.Equals(Path.GetFileName(full), "node.exe", StringComparison.OrdinalIgnoreCase);
            }
            catch { return false; }
        }

        // 数据目录（DSH_HOME）解析，优先级从高到低：
        //   1) 安装目录下 .kkgo\datadir.txt 里用户自定义的路径（托盘"更改数据目录"写入）
        //   2) 默认：安装目录下已有的 KK Go Data（覆盖升级不丢数据）→ 非 C 盘根目录
        //      （D:\KK Go Data 等）→ %USERPROFILE%\KK Go Data 兜底。
        //   ★ 绝不读取外部 DSH_HOME 环境变量（详见下方注释）。
        // 日志与 PID 独立放在安装目录下 .kkgo，跟随程序安装位置、升级时不丢失。
        // 缓存 + 手动失效：避免每次调用都扫盘符/建目录；"更改数据目录"时清缓存让它重新解析。
        static string _dataDirCache = null;
        internal static string DataDir
        {
            get
            {
                if (!string.IsNullOrEmpty(_dataDirCache)) return _dataDirCache;
                try
                {
                    string cfg = Path.Combine(AppDir, ".kkgo", "datadir.txt");
                    if (File.Exists(cfg))
                    {
                        string v = File.ReadAllText(cfg).Trim();
                        // 必须是绝对路径：相对路径（如 "D:KK Go Data"）会让 WebView2
                        // 弹「无法创建数据目录」，直接废掉整个窗口。
                        if (!string.IsNullOrEmpty(v) && Path.IsPathRooted(v) && Directory.Exists(v))
                        {
                            _dataDirCache = Path.GetFullPath(v);
                            return _dataDirCache;
                        }
                    }
                }
                catch { }

                // ★ 绝不读取外部 DSH_HOME 环境变量 ★
                // DSH_HOME 是命令行 dsh / 其他 dsh 桌面产品的全局环境变量。
                // 曾因此把 KK Go 指向用户旧 dsh 的 profile（装满 auto-continue / codex /
                // dsh-pocket 等第三方插件），dsh 启动即崩溃 exit=259、token 丢失，
                // 窗口打开就是 "dsh web authentication required"——用户侧等于"装了用不了"。
                // KK Go 的数据只认：① .kkgo\datadir.txt（托盘自定义） ② 专属默认目录。
                // 注入给 dsh 子进程时由 NativeLauncher 显式覆盖 DSH_HOME 为本目录，
                // 因此子进程拿到的是干净的 KK Go 数据目录，与外部 DSH_HOME 完全隔离。
                _dataDirCache = PickDefaultDataDir();
                return _dataDirCache;
            }
        }
        // 用户改数据目录后调用，强制下次重新解析（读到最新的 datadir.txt）
        internal static void InvalidateDataDirCache() { _dataDirCache = null; }
        // 日志 / PID 放在安装目录的 .kkgo 子目录，与程序同寿命，升级保留、卸载可控
        internal static string CfgDir
        {
            get { return Path.Combine(AppDir, ".kkgo"); }
        }
        internal static string LogPath { get { return Path.Combine(CfgDir, "desktop.log"); } }
        internal static string PidPath { get { return Path.Combine(CfgDir, "desktop.pid"); } }
        // 外部 `KK Go.exe stop` 写入的短期停服标记：托盘据此退出，不把服务退出当崩溃自愈
        internal static bool TakeStopRequest()
        {
            try
            {
                string p = Path.Combine(CfgDir, "stop.requested");
                if (!File.Exists(p)) return false;
                bool fresh = (DateTime.UtcNow - File.GetLastWriteTimeUtc(p)).TotalSeconds < 20;
                try { File.Delete(p); } catch { }
                return fresh;
            }
            catch { return false; }
        }

        /// <summary>
        /// 选一个默认数据目录。三条硬规则，逐条都不能破：
        ///   1. 必须是【绝对路径】。RootDirectory.FullName 是 "D:\"，绝不能 TrimEnd('\\')
        ///      变成 "D:" —— Path.Combine("D:", "KK Go Data") 得到 "D:KK Go Data"
        ///      （驱动器相对路径），WebView2 拿它当 userDataFolder 会弹
        ///      「无法创建数据目录」，用户侧等于装了用不了（3.1.3 实测踩坑）。
        ///   2. 默认不占 C 盘。
        ///   3. 已存在的数据目录优先复用，保证覆盖升级不丢凭据/会话。
        /// </summary>
        static string PickDefaultDataDir()
        {
            // 0) 安装目录下的 KK Go Data：老版本把数据实际落在这里，
            //    覆盖升级必须先认它，否则用户配置"凭空消失"。且安装目录不在 C 盘时才用。
            try
            {
                string installRoot = new DirectoryInfo(AppDir).Root.FullName;
                if (char.ToUpperInvariant(installRoot[0]) != 'C')
                {
                    string existing = Path.GetFullPath(Path.Combine(AppDir, "KK Go Data"));
                    if (Directory.Exists(existing) && IsWritable(existing)) return existing;
                }
            }
            catch { }

            // 1) 第一个可用（存在且可写）的非 C 盘根目录
            try
            {
                foreach (var d in DriveInfo.GetDrives())
                {
                    if (!d.IsReady) continue;
                    string drive = d.Name;
                    if (string.IsNullOrEmpty(drive)) continue;
                    if (char.ToUpperInvariant(drive[0]) == 'C') continue;
                    string root = d.RootDirectory.FullName; // "D:\"，保留尾部反斜杠
                    // ★ 绝不 TrimEnd('\\')：D:\ -> D: 会退化成驱动器相对路径。
                    string cand = Path.GetFullPath(Path.Combine(root, "KK Go Data"));
                    try { Directory.CreateDirectory(cand); if (IsWritable(cand)) return cand; } catch { }
                }
            }
            catch { }

            // 2) 回退：用户 profile 下（一定在 C 盘，但至少是绝对路径、能用）
            return Path.GetFullPath(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "KK Go Data"));
        }

        /// <summary>目录是否可写：真实建删一个探针文件，不用 ACL 猜。</summary>
        static bool IsWritable(string dir)
        {
            try
            {
                string probe = Path.Combine(dir, ".kkgo-write-test-" + Guid.NewGuid().ToString("N"));
                File.WriteAllText(probe, "ok");
                File.Delete(probe);
                return true;
            }
            catch { return false; }
        }

        /// <summary>
        /// 是否已配置模型凭据（DeepSeek 账号或 API Key）。
        /// dsh 的凭据统一存在 $DSH_HOME/.credentials.yaml 的 refs / records 段里，
        /// 键名形如 DEEPSEEK_API_KEY、deepseek-account-platform/default。
        /// </summary>
        internal static bool HasModelCredential()
        {
            try
            {
                string p = Path.Combine(DataDir, ".credentials.yaml");
                if (!File.Exists(p)) return false;
                string text = File.ReadAllText(p);
                return text.IndexOf("deepseek", StringComparison.OrdinalIgnoreCase) >= 0;
            }
            catch { return true; } // 读不到就不打扰用户
        }
        internal static int Port
        {
            get
            {
                // 真实监听端口优先：从 service.log 解析出的 URL 才是权威值
                if (_actualPort > 0) return _actualPort;
                if (_requestedPort <= 0) _requestedPort = ResolvePort();
                return _requestedPort;
            }
        }
        static int _requestedPort = 0;
        static int _actualPort = 0;

        internal static void SetActualPort(int p) { if (p > 0 && p != _actualPort) { _actualPort = p; Log("实际监听端口 " + p); } }

        /// <summary>
        /// 端口解析：DSH_PORT 优先；否则用默认端口，若已被占用则自动换一个空闲端口。
        /// 直接用占用端口会让 dsh 的 webserver 插件绑定失败，服务起不来，
        /// 表现为"启动后什么都没有"——所以这里必须先探端口。
        /// </summary>
        static int ResolvePort()
        {
            int p = ParsePort(Environment.GetEnvironmentVariable("DSH_PORT"));
            if (p > 0) return p;
            // ★ 必须用 netstat 判断「端口是否被占用」（IsPortBound），而不是 TCP 连接探测：
            //   防火墙丢包时连接探测会超时返回 false，误以为 18632 空闲 → 启动后
            //   webserver 报 EADDRINUSE → "required plugins did not activate" 起不来。
            if (!IsPortBound(DefaultPort)) return DefaultPort;
            for (int c = 18700; c < 19000; c++)
            {
                if (!IsPortBound(c)) { Log("默认端口 " + DefaultPort + " 已被占用，自动改用 " + c); return c; }
            }
            return DefaultPort;
        }

        static readonly object NetstatLock = new object();
        static string _netstatCache = "";
        static DateTime _netstatAt = DateTime.MinValue;

        /// <summary>端口是否已有进程在 LISTEN（基于 netstat，不受防火墙影响）。</summary>
        internal static bool IsPortBound(int port)
        {
            try
            {
                string output;
                lock (NetstatLock)
                {
                    if ((DateTime.Now - _netstatAt).TotalMilliseconds > 400 || _netstatCache.Length == 0)
                    {
                        var psi = new ProcessStartInfo("netstat", "-ano -p tcp");
                        psi.UseShellExecute = false;
                        psi.CreateNoWindow = true;
                        psi.RedirectStandardOutput = true;
                        using (var p = Process.Start(psi))
                        {
                            if (p == null) return false;
                            output = p.StandardOutput.ReadToEnd();
                            p.WaitForExit(3000);
                        }
                        _netstatCache = output;
                        _netstatAt = DateTime.Now;
                    }
                    else output = _netstatCache;
                }
                string suffix = ":" + port;
                foreach (var raw in output.Split('\n'))
                {
                    string line = raw.Trim();
                    if (!line.StartsWith("TCP", StringComparison.OrdinalIgnoreCase)) continue;
                    if (line.IndexOf("LISTEN", StringComparison.OrdinalIgnoreCase) < 0) continue;
                    var parts = Regex.Split(line, "\\s+");
                    if (parts.Length < 2) continue;
                    if (parts[1].EndsWith(suffix, StringComparison.Ordinal)) return true;
                }
                return false;
            }
            catch { return false; }
        }

        /// <summary>找出监听该端口的进程 PID（找不到返回 0）。</summary>
        internal static int FindPortOwnerPid(int port)
        {
            try
            {
                var psi = new ProcessStartInfo("netstat", "-ano -p tcp");
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardOutput = true;
                using (var p = Process.Start(psi))
                {
                    if (p == null) return 0;
                    string output = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(3000);
                    string suffix = ":" + port;
                    foreach (var raw in output.Split('\n'))
                    {
                        string line = raw.Trim();
                        if (line.IndexOf("LISTEN", StringComparison.OrdinalIgnoreCase) < 0) continue;
                        var parts = Regex.Split(line, "\\s+");
                        if (parts.Length < 5) continue;
                        if (!parts[1].EndsWith(suffix, StringComparison.Ordinal)) continue;
                        int pid; if (int.TryParse(parts[parts.Length - 1], out pid)) return pid;
                    }
                }
            }
            catch { }
            return 0;
        }

        /// <summary>该端口上是否有进程在监听。</summary>
        internal static bool IsPortListening(int port)
        {
            try
            {
                using (var c = new System.Net.Sockets.TcpClient())
                {
                    var ar = c.BeginConnect("127.0.0.1", port, null, null);
                    if (!ar.AsyncWaitHandle.WaitOne(2500)) return false;
                    c.EndConnect(ar);
                    return c.Connected;
                }
            }
            catch { return false; }
        }
        internal static bool NoOpen { get { return Environment.GetEnvironmentVariable("DSH_NO_OPEN") == "1"; } }

        static int ParsePort(string s)
        {
            int p; return int.TryParse(s, out p) && p > 0 && p < 65536 ? p : 18632;
        }

        [STAThread]
        static void Main(string[] args)
        {
            // 命令行：stop = 停止服务并退出托盘
            if (args.Length > 0 && string.Equals(args[0], "stop", StringComparison.OrdinalIgnoreCase))
            {
                StopServiceAndExit();
                return;
            }

            // 命令行：--shutdown = 彻底关闭（安装器卸载前调用）
            //
            // 为什么必须有这个：dsh 服务是一个独立的 node.exe 子进程，它会一直
            // 持有 <安装目录>\runtime\node.exe 的文件句柄。直接卸载时 Inno 删不掉
            // 这个文件，用户的"卸载"就变成"卸载一半"——目录残留、93MB 核心留在磁盘上。
            // 必须在卸载前把「托盘主进程 + dsh 服务进程树」整棵树干掉。
            if (args.Length > 0 && string.Equals(args[0], "--shutdown", StringComparison.OrdinalIgnoreCase))
            {
                ShutdownEverything();
                return;
            }

            bool createdNew;
            using (var mutex = new Mutex(true, MutexName, out createdNew))
            {
                if (!createdNew)
                {
                    // 已有实例：发消息让它打开窗口，然后自己退出（单实例守护）
                    try { NativeMethods.PostNotifyMessage(); } catch { }
                    return;
                }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);

                // 日志/PID 放安装目录 .kkgo；用户数据（DSH_HOME）放 DataDir（可自选、默认非 C 盘）
                try { Directory.CreateDirectory(CfgDir); } catch { }
                Directory.CreateDirectory(DataDir);
                EnsureProfileTemplate();
                RepairProfileForPlugins();
                Log("启动 " + AppName + " port=" + Port + " args=" + string.Join(",", args));

                try { Program.TakeStopRequest(); } catch { } // 清掉上次异常残留的停服标记
                var tray = new TrayApp(args);
                Program.Tray = tray;
                tray.Startup();
                // 自定义消息：重复启动时已有实例收到后打开窗口
                Application.AddMessageFilter(new TrayApp.WindowMessageFilter(tray));
                tray.BeginWaitAndOpen();
                Application.Run(tray);
            }
        }

        // 停止服务：按 pid 杀进程树（校验为本安装目录的 node.exe），并通知托盘退出。
        internal static void StopServiceAndExit()
        {
            // 先写短期停服标记：托盘监控看到标记后会主动退出，不会把服务当“意外退出”自愈拉起
            try
            {
                Directory.CreateDirectory(CfgDir);
                File.WriteAllText(Path.Combine(CfgDir, "stop.requested"), DateTime.UtcNow.ToString("o"));
            }
            catch { }
            StopMobileBridgeFromPidFile();
            try
            {
                if (File.Exists(PidPath))
                {
                    int pid;
                    if (int.TryParse(File.ReadAllText(PidPath).Trim(), out pid) && pid > 0)
                    {
                        if (IsOurServicePid(pid))
                        {
                            // 必须杀整棵进程树：只杀 node 主进程会留下子进程继续占端口/文件句柄
                            KillProcessTree(pid);
                            Log("已停止服务进程树 pid=" + pid);
                        }
                        else
                        {
                            Log("stop: 跳过非 KK Go 进程 pid=" + pid + "（镜像校验不通过）");
                        }
                    }
                    try { File.Delete(PidPath); } catch { }
                }
            }
            catch (Exception ex) { Log("stop 失败: " + ex.Message); }
            // 等托盘主进程自行退出（最多 8 秒），超时则只结束与本程序同路径的托盘进程兜底
            try
            {
                int me = Process.GetCurrentProcess().Id;
                string selfExe = Path.GetFullPath(Process.GetCurrentProcess().MainModule.FileName);
                for (int i = 0; i < 32; i++)
                {
                    bool any = false;
                    foreach (var p in Process.GetProcessesByName(AppName))
                    {
                        try
                        {
                            if (p.Id == me) continue;
                            string exe = Path.GetFullPath(p.MainModule.FileName);
                            if (string.Equals(exe, selfExe, StringComparison.OrdinalIgnoreCase)) { any = true; break; }
                        }
                        catch { }
                    }
                    if (!any) break;
                    Thread.Sleep(250);
                }
                foreach (var p in Process.GetProcessesByName(AppName))
                {
                    try
                    {
                        if (p.Id == me) continue;
                        string exe = Path.GetFullPath(p.MainModule.FileName);
                        if (!string.Equals(exe, selfExe, StringComparison.OrdinalIgnoreCase)) continue;
                        p.Kill();
                        Log("stop: 托盘进程未按期退出，已结束 pid=" + p.Id);
                    }
                    catch { }
                }
            }
            catch { }
            try { if (File.Exists(Path.Combine(CfgDir, "stop.requested"))) File.Delete(Path.Combine(CfgDir, "stop.requested")); } catch { }
        }

        // 校验 PID 对应的进程确实是本安装目录内置 runtime\node.exe，避免 PID 复用时误杀其他程序
        static bool IsOurServicePid(int pid)
        {
            try
            {
                var p = Process.GetProcessById(pid);
                if (p.HasExited) return false;
                return Program.IsOurNodePath(p.MainModule.FileName);
            }
            catch { return false; }
        }

        // 彻底关闭：杀掉 dsh 服务进程树 + 所有 KK Go 主进程（卸载器调用）。
        // 顺序很重要：先杀服务（它锁着 runtime\node.exe），再杀主进程。
        internal static void ShutdownEverything()
        {
            try
            {
                Directory.CreateDirectory(CfgDir);
                File.WriteAllText(Path.Combine(CfgDir, "stop.requested"), DateTime.UtcNow.ToString("o"));
            }
            catch { }
            StopMobileBridgeFromPidFile();
            try
            {
                // 1) dsh 服务进程（独立 node.exe），校验镜像后连同其子孙一起杀
                if (File.Exists(PidPath))
                {
                    int pid;
                    if (int.TryParse(File.ReadAllText(PidPath).Trim(), out pid) && pid > 0 && IsOurServicePid(pid))
                        KillProcessTree(pid);
                    try { File.Delete(PidPath); } catch { }
                }

                // 2) 托盘主进程（可能开了多个安装实例），排除自己，且只结束与本程序同一路径的进程
                int me = Process.GetCurrentProcess().Id;
                string selfExe = "";
                try { selfExe = Path.GetFullPath(Process.GetCurrentProcess().MainModule.FileName); } catch { }
                foreach (var p in Process.GetProcessesByName(AppName))
                {
                    try
                    {
                        if (p.Id == me) continue;
                        string exe = Path.GetFullPath(p.MainModule.FileName);
                        if (!string.Equals(exe, selfExe, StringComparison.OrdinalIgnoreCase)) continue;
                        KillProcessTree(p.Id);
                    }
                    catch { }
                }
                try { File.Delete(Path.Combine(CfgDir, "stop.requested")); } catch { }
                Log("shutdown 完成");
            }
            catch (Exception ex) { Log("shutdown 失败: " + ex.Message); }
        }

        // 手机访问桥（mobile\kkgo-mobile-bridge.cjs）的 pid 文件清理：只杀本安装目录的 runtime\node.exe，
        // 避免 pid 被系统复用后误杀别的进程。
        internal static void StopMobileBridgeFromPidFile()
        {
            try
            {
                string pf = Path.Combine(AppDir, "mobile-bridge.pid");
                if (!File.Exists(pf)) return;
                int pid;
                if (int.TryParse(File.ReadAllText(pf).Trim(), out pid) && pid > 0)
                {
                    try
                    {
                        var p = Process.GetProcessById(pid);
                        string path = p.MainModule.FileName;
                        if (Program.IsOurNodePath(path))
                            KillProcessTree(pid);
                    }
                    catch { }
                }
                try { File.Delete(pf); } catch { }
            }
            catch { }
        }

        // 用 taskkill /T 杀整棵进程树：dsh 服务下面还可能挂着别的 node 子进程，
        // 只杀父进程的话子进程会变孤儿并继续占着文件句柄。
        internal static void KillProcessTree(int pid)
        {
            try
            {
                var psi = new ProcessStartInfo("taskkill", "/F /T /PID " + pid);
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardOutput = true;
                psi.RedirectStandardError = true;
                using (var p = Process.Start(psi))
                {
                    if (p != null) p.WaitForExit(15000);
                }
                Log("已结束进程树 pid=" + pid);
            }
            catch (Exception ex) { Log("KillProcessTree(" + pid + ") 失败: " + ex.Message); }
        }

        // 首次启动把内置 profile 模板复制到用户数据目录（不覆盖已有）
        internal static bool FirstRunTemplate;
        static void EnsureProfileTemplate()
        {
            string src = Path.Combine(AppDir, "profiles", "web");
            string zip = Path.Combine(AppDir, "profiles", "web.zip");
            string dst = Path.Combine(DataDir, "profiles", "web");
            if (Directory.Exists(dst)) return;
            if (!Directory.Exists(src) && !File.Exists(zip)) return;
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(dst));
                if (!Directory.Exists(src) && File.Exists(zip))
                {
                    // 安装包把 1.1 万个 profile 文件压成单个 web.zip（Inno 逐文件解压 1 万+ 小文件要十几分钟，
                    // 单文件解压只需 1-2 分钟），首次启动在这里用 .NET ZipFile 解压到用户数据目录。
                    string tmp = dst + ".extracting";
                    try { if (Directory.Exists(tmp)) Directory.Delete(tmp, true); } catch { }
                    ZipFile.ExtractToDirectory(zip, tmp);
                    string extracted = Path.Combine(tmp, "web");
                    if (!Directory.Exists(extracted)) throw new Exception("web.zip 结构不正确（缺少 web/ 根目录）");
                    Directory.Move(extracted, dst);
                    try { Directory.Delete(tmp, true); } catch { }
                }
                else
                {
                    CopyDir(src, dst);
                }
                FirstRunTemplate = true;
                Log("已初始化 profile 模板 -> " + dst);
            }
            catch (Exception ex) { Log("profile 复制失败: " + ex.Message); }
        }

        static void CopyDir(string src, string dst)
        {
            Directory.CreateDirectory(dst);
            foreach (var f in Directory.GetFiles(src))
                File.Copy(f, Path.Combine(dst, Path.GetFileName(f)), true);
            foreach (var d in Directory.GetDirectories(src))
                CopyDir(d, Path.Combine(dst, Path.GetFileName(d)));
        }

        // 插件安装/更新自愈（每次启动幂等执行，只修用户 profile，不动程序文件）：
        //  1) 老 profile 缺 pnpm.overrides(@deepseek-ai/cordis=4.1.0) 时补上，避免解析到 4.2.x 双实例；
        //  2) ERR_PNPM_UNEXPECTED_STORE：node_modules/.modules.yaml 记录的 pnpm store 与 profile .npmrc 的
        //     store-dir 不一致时（装了旧版 pnpm / 手工改过 store），把 .npmrc 的 store-dir 对齐到 node_modules
        //     已经链接的 store，插件安装/更新不会再报 Unexpected store location。
        internal static void RepairProfileForPlugins()
        {
            try
            {
                string profileDir = Path.Combine(DataDir, "profiles", "web");
                if (!Directory.Exists(profileDir)) return;
                RepairCordisOverride(profileDir);
                RepairJsYamlOverride(profileDir);
                RepairPnpmStore(profileDir);
                RepairIncompatiblePlugins(profileDir);
            }
            catch (Exception ex) { Log("profile 自愈失败（非致命）: " + ex.Message); }
        }

        // 与内置内核 0.2.2-rc.5 不兼容的已装插件：在 package.json 里钉到最后一个兼容版本。
        // 真正替换 node_modules 由「健康中心 → 一键修复」或随后的 pnpm install 完成
        // （不在启动路径上跑网络安装，避免断网时卡住启动）。
        internal static bool RepairIncompatiblePlugins(string profileDir)
        {
            try
            {
                if (!Program.KernelVersion.StartsWith("0.2.2", StringComparison.Ordinal)) return false;
                string pkg = Path.Combine(profileDir, "package.json");
                if (!File.Exists(pkg)) return false;
                string text = File.ReadAllText(pkg, new UTF8Encoding(false));
                string orig = text;
                text = Regex.Replace(text, "(\"dsh-ops\"\\s*:\\s*\")(?!0\\.5\\.7\")([^\"]*)(\")", "${1}0.5.7${3}");
                text = Regex.Replace(text, "(\"dsh-univer-office\"\\s*:\\s*\")(?!0\\.7\\.1\")([^\"]*)(\")", "${1}0.7.1${3}");
                if (text == orig) return false;
                string bak = pkg + ".bak-kkgo-compat";
                try { if (!File.Exists(bak)) File.WriteAllText(bak, orig, new UTF8Encoding(false)); } catch { }
                File.WriteAllText(pkg, text, new UTF8Encoding(false));
                Program.Log("profile 自愈: 钉住内核 0.2.2 兼容插件版本 dsh-ops=0.5.7 / dsh-univer-office=0.7.1（待健康中心一键修复完成安装）");
                return true;
            }
            catch (Exception ex) { Program.Log("插件兼容性钉版本失败（非致命）: " + ex.Message); return false; }
        }

        // 自愈：profile 的 pnpm.overrides 里曾有人把 js-yaml 钉成 3.14.1（见 package.json.bak-jsyaml），
        // 但 dsh-config-manager 需要新版 js-yaml（导出 NOT_RESOLVED），导致启动时
        // "config-manager failed to import: does not provide an export named 'NOT_RESOLVED'"。
        // 这里移除该条 override，并把 profile\node_modules\js-yaml 换成内核自带的新版。
        static void RepairJsYamlOverride(string profileDir)
        {
            try
            {
                string pkg = Path.Combine(profileDir, "package.json");
                if (File.Exists(pkg))
                {
                    string text = File.ReadAllText(pkg, new UTF8Encoding(false));
                    var m = Regex.Match(text, "\"js-yaml\"\\s*:\\s*\"[34]\\.[^\"]*\"\\s*,?");
                    if (m.Success)
                    {
                        int j = m.Index + m.Length;
                        while (j < text.Length && char.IsWhiteSpace(text[j])) j++;
                        if (j < text.Length && text[j] == '}')
                        {
                            int k = m.Index - 1;
                            while (k >= 0 && char.IsWhiteSpace(text[k])) k--;
                            if (k >= 0 && text[k] == ',') text = text.Remove(k, 1);
                            m = Regex.Match(text, "\"js-yaml\"\\s*:\\s*\"[34]\\.[^\"]*\"\\s*,?");
                        }
                        text = text.Remove(m.Index, m.Length);
                        File.WriteAllText(pkg, text, new UTF8Encoding(false));
                        Program.Log("profile 自愈: 移除 package.json 里坏掉的 js-yaml 3.x/4.x 覆写");
                    }
                }
            }
            catch (Exception ex) { Program.Log("js-yaml package.json 自愈失败（非致命）: " + ex.Message); }

            try
            {
                // pnpm 11 已不再读取 package.json 的 pnpm.overrides，配置统一迁到 pnpm-workspace.yaml。
                // 历史版本曾在 pnpm-workspace.yaml 的 overrides 里钉死 js-yaml: 3.14.1，
                // 会让 dsh-config-manager（需要 js-yaml 5.x，导出 NOT_RESOLVED）启动导入失败、侧栏插件入口消失。
                string ws = Path.Combine(profileDir, "pnpm-workspace.yaml");
                if (File.Exists(ws))
                {
                    string y = File.ReadAllText(ws, new UTF8Encoding(false));
                    string y2 = Regex.Replace(y, "(?im)^[ \\t]+['\"]?js-yaml['\"]?[ \\t]*:[^\\r\\n]*(?:\\r?\\n|$)", "");
                    if (y2 != y)
                    {
                        string bak = ws + ".bak-kkgo-jsyaml";
                        try { if (!File.Exists(bak)) File.WriteAllText(bak, y, new UTF8Encoding(false)); } catch { }
                        File.WriteAllText(ws, y2, new UTF8Encoding(false));
                        Program.Log("profile 自愈: 移除 pnpm-workspace.yaml 的 js-yaml 覆写（改用 5.x）");
                    }
                }
            }
            catch (Exception ex) { Program.Log("js-yaml workspace 自愈失败（非致命）: " + ex.Message); }

            try
            {
                // profile\node_modules\js-yaml 当前不是 5.x（常见是 3.14.1 / 内核自带的 4.3.3）时，
                // 用随包内置的 js-yaml 5.6.1 离线替换。config-manager 的 patch-yaml.js 需要 5.x 导出。
                string bundled = Path.Combine(Program.AppDir, "tools", "kkgo", "deps", "js-yaml");
                if (!Directory.Exists(bundled)) return;
                string profileYaml = Path.Combine(profileDir, "node_modules", "js-yaml");
                string curVer = null;
                string p1 = Path.Combine(profileYaml, "package.json");
                if (File.Exists(p1))
                {
                    var mv = Regex.Match(File.ReadAllText(p1), "\"version\"\\s*:\\s*\"([^\"]+)\"");
                    if (mv.Success) curVer = mv.Groups[1].Value;
                }
                if (curVer != null && curVer.StartsWith("5.")) return;
                // 只有 profile 装了 config-manager 才需要 5.x；其他情况也允许修复（新版内核可能同样要求 5.x）
                string backup = profileYaml + ".bak-kkgo";
                try { if (Directory.Exists(backup)) Directory.Delete(backup, true); } catch { }
                if (Directory.Exists(profileYaml)) Directory.Move(profileYaml, backup);
                CopyDir(bundled, profileYaml);
                Program.Log("profile 自愈: 替换 profile\\node_modules\\js-yaml " + (curVer == null ? "缺失" : curVer) + " -> 5.6.1（修复 config-manager）");
            }
            catch (Exception ex) { Program.Log("js-yaml 依赖自愈失败（非致命）: " + ex.Message); }
        }

        static void RepairCordisOverride(string profileDir)
        {
            try
            {
                // pnpm 11 不再读取 package.json 的 pnpm.overrides；把 cordis=4.1.0 锁定迁移到 pnpm-workspace.yaml。
                string ws = Path.Combine(profileDir, "pnpm-workspace.yaml");
                if (!File.Exists(ws))
                {
                    File.WriteAllText(ws, "packages:\r\n  - .\r\n\r\noverrides:\r\n  '@deepseek-ai/cordis': '4.1.0'\r\n", new UTF8Encoding(false));
                    Program.Log("profile 自愈: 新建 pnpm-workspace.yaml 并锁定 @deepseek-ai/cordis=4.1.0");
                    return;
                }
                string y = File.ReadAllText(ws, new UTF8Encoding(false));
                if (Regex.IsMatch(y, "(?m)^[ \\t]*['\"]?@deepseek-ai/cordis['\"]?[ \\t]*:")) return;
                string bak = ws + ".bak-kkgo-cordis";
                try { if (!File.Exists(bak)) File.WriteAllText(bak, y, new UTF8Encoding(false)); } catch { }
                string nl = y.Contains("\r\n") ? "\r\n" : "\n";
                var m = Regex.Match(y, "(?m)^overrides:[ \\t]*\\r?$");
                if (m.Success)
                {
                    int insert = m.Index + m.Length;
                    y = y.Insert(insert, nl + "  '@deepseek-ai/cordis': '4.1.0'");
                }
                else
                {
                    y = y.TrimEnd() + nl + "overrides:" + nl + "  '@deepseek-ai/cordis': '4.1.0'" + nl;
                }
                File.WriteAllText(ws, y, new UTF8Encoding(false));
                Program.Log("profile 自愈: pnpm-workspace.yaml 锁定 @deepseek-ai/cordis=4.1.0（避免双实例）");
            }
            catch (Exception ex) { Program.Log("cordis override 自愈失败（非致命）: " + ex.Message); }
        }

        // 解析目录 junction / symlink 的真实路径（Windows 7+）。例：
        // C:\Users\x\AppData\Local\pnpm\store -> D:\pnpm-store。
        // 必须用真实路径：经 junction 访问 pnpm store 时，Windows 上删除目录/链接会遇到
        // EPERM/静默失败，pnpm 11 注册 projects 链接就会直接报错，插件安装失败。
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern IntPtr CreateFileW(string lpFileName, uint dwDesiredAccess, uint dwShareMode, IntPtr lpSecurityAttributes, uint dwCreationDisposition, uint dwFlagsAndAttributes, IntPtr hTemplateFile);
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern uint GetFinalPathNameByHandleW(IntPtr hFile, StringBuilder lpszFilePath, uint cchFilePath, uint dwFlags);
        [DllImport("kernel32.dll", SetLastError = true)]
        static extern bool CloseHandle(IntPtr hObject);

        internal static string ResolveRealDirPath(string path)
        {
            try
            {
                if (string.IsNullOrEmpty(path)) return path;
                string full = Path.GetFullPath(path).TrimEnd('\\');
                if (!Directory.Exists(full)) return full;
                IntPtr h = CreateFileW(full, 0, 7, IntPtr.Zero, 3, 0x02000000, IntPtr.Zero);
                if (h == IntPtr.Zero || h == new IntPtr(-1)) return full;
                try
                {
                    StringBuilder sb = new StringBuilder(1024);
                    uint n = GetFinalPathNameByHandleW(h, sb, (uint)sb.Capacity, 0);
                    if (n > 0 && n < sb.Capacity)
                    {
                        string r = sb.ToString();
                        if (r.StartsWith(@"\\?\UNC\")) r = @"\\" + r.Substring(8);
                        else if (r.StartsWith(@"\\?\")) r = r.Substring(4);
                        return r.TrimEnd('\\');
                    }
                }
                finally { CloseHandle(h); }
            }
            catch { }
            return path;
        }

        // 读取 profile\node_modules\.modules.yaml 记录的 storeDir，返回去掉 vN 且解析 junction 后的真实 store 根。
        internal static string GetProfileRealStoreBase(string profileDir)
        {
            try
            {
                string modulesYaml = Path.Combine(profileDir, "node_modules", ".modules.yaml");
                if (!File.Exists(modulesYaml)) return "";
                string yml = File.ReadAllText(modulesYaml, new UTF8Encoding(false));
                var m = Regex.Match(yml, "\"storeDir\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
                if (!m.Success) return "";
                string recorded = Regex.Unescape(m.Groups[1].Value).Replace('/', '\\').TrimEnd('\\');
                if (recorded.Length == 0) return "";
                string leaf = Path.GetFileName(recorded);
                string parent = Path.GetDirectoryName(recorded);
                string baseDir = recorded;
                if (Regex.IsMatch(leaf, "^v\\d+$") && !string.IsNullOrEmpty(parent)) baseDir = parent;
                return ResolveRealDirPath(baseDir);
            }
            catch { return ""; }
        }

        static void RepairPnpmStore(string profileDir)
        {
            try
            {
                string storeBase = GetProfileRealStoreBase(profileDir);
                if (storeBase.Length == 0) return;
                string npmrc = Path.Combine(profileDir, ".npmrc");
                string rc = File.Exists(npmrc) ? File.ReadAllText(npmrc, new UTF8Encoding(false)) : "";
                var cm = Regex.Match(rc, "(?im)^\\s*store-dir\\s*=\\s*(.+?)\\s*$");
                if (cm.Success)
                {
                    string configured = cm.Groups[1].Value.Trim().Trim('"').Replace('/', '\\').TrimEnd('\\');
                    string configuredReal = ResolveRealDirPath(configured);
                    if (string.Equals(configuredReal, storeBase, StringComparison.OrdinalIgnoreCase)
                        && string.Equals(configured, storeBase, StringComparison.OrdinalIgnoreCase)) return;
                    string updated = rc.Remove(cm.Index, cm.Length).Insert(cm.Index, "store-dir=" + storeBase);
                    File.WriteAllText(npmrc, updated, new UTF8Encoding(false));
                }
                else
                {
                    string add = "store-dir=" + storeBase;
                    string updated = rc.Length > 0 ? (rc.TrimEnd() + "\r\n" + add + "\r\n") : (add + "\r\n");
                    File.WriteAllText(npmrc, updated, new UTF8Encoding(false));
                }
                Program.Log("profile 自愈: .npmrc store-dir 对齐 node_modules 真实 store -> " + storeBase);
            }
            catch (Exception ex) { Program.Log("pnpm store 自愈失败（非致命）: " + ex.Message); }
        }

        // 日志轮转：超过 1MB 归档为 desktop.log.1（最多保留 3 份）
        internal static void Log(string msg)
        {
            try
            {
                if (File.Exists(LogPath) && new FileInfo(LogPath).Length > 1024 * 1024)
                    RotateLogs();
                File.AppendAllText(LogPath,
                    DateTime.Now.ToString("[yyyy-MM-dd HH:mm:ss] ") + msg + Environment.NewLine,
                    Encoding.UTF8);
            }
            catch { /* 日志失败绝不影响主流程 */ }
        }

        static void RotateLogs()
        {
            for (int i = 3; i >= 1; i--)
            {
                string from = LogPath + "." + i;
                string to = LogPath + "." + (i + 1);
                if (File.Exists(from)) { try { File.Delete(to); } catch { } try { File.Move(from, to); } catch { } }
            }
            try { File.Move(LogPath, LogPath + ".1"); } catch { }
        }
    }

    // 启动进度窗：DSH 插件多时冷启动要 1~3 分钟，以前双击后长时间没有任何界面，
    // 用户会以为「打开就卡死」。这里在等待服务就绪期间显示一个轻量进度窗，实时告诉用户当前阶段。
    internal sealed class StartupSplash : Form
    {
        readonly System.Windows.Forms.Timer _timer;
        string _status = "正在启动本地服务…";
        float _phase;

        internal StartupSplash()
        {
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            StartPosition = FormStartPosition.CenterScreen;
            Width = 470;
            Height = 196;
            BackColor = Color.White;
            DoubleBuffered = true;
            TopMost = true;
            Text = "KK Go 正在启动";
            try { Icon = Aurora.LoadAppIcon(); } catch { }
            _timer = new System.Windows.Forms.Timer();
            _timer.Interval = 40;
            _timer.Tick += delegate
            {
                _phase += 0.022f;
                if (_phase > 1f) _phase -= 1f;
                Invalidate();
            };
            _timer.Start();
        }

        internal void SetStatus(string s)
        {
            if (string.IsNullOrEmpty(s) || s == _status) return;
            _status = s;
            try { if (!IsDisposed) Invalidate(); } catch { }
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics;
            g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
            g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;
            using (var bg = new SolidBrush(Color.White)) g.FillRectangle(bg, 0, 0, Width, Height);
            var card = new Rectangle(0, 0, Width - 1, Height - 1);
            Aurora.DrawRound(g, card, 16, Aurora.Line, 1f);
            try
            {
                using (var bmp = Aurora.LoadBrandBitmap(44))
                    if (bmp != null) g.DrawImage(bmp, 28, 26, 44, 44);
            }
            catch { }
            Aurora.DrawText(g, "KK Go", Aurora.FontTitle, Aurora.Text, new Rectangle(86, 24, 240, 30), StringAlignment.Near, StringAlignment.Center);
            Aurora.DrawText(g, "v" + Program.AppVersion + "  ·  内核 " + Program.CurrentKernelVersion, Aurora.FontTiny, Aurora.Muted,
                new Rectangle(87, 52, 320, 18), StringAlignment.Near, StringAlignment.Center);
            Aurora.DrawText(g, _status, Aurora.FontBold, Aurora.Text, new Rectangle(28, 96, Width - 56, 26), StringAlignment.Near, StringAlignment.Center);
            var track = new Rectangle(28, 146, Width - 57, 8);
            Aurora.FillRound(g, track, 4, Aurora.SoftBlue);
            int segW = 96;
            int travel = track.Width - segW;
            int sx = track.X + (int)(Math.Max(0, travel) * (0.5f - 0.5f * (float)Math.Cos(_phase * Math.PI * 2)));
            Aurora.FillRoundGradient(g, new Rectangle(sx, track.Y, segW, track.Height), 4, Aurora.Accent, Aurora.AccentHover, 0f);
            Aurora.DrawText(g, "正在准备本地服务与界面，就绪后会自动打开主窗口", Aurora.FontSmall, Aurora.SubText,
                new Rectangle(28, 162, Width - 56, 22), StringAlignment.Near, StringAlignment.Center);
        }

        protected override void OnFormClosed(FormClosedEventArgs e)
        {
            try { _timer.Stop(); _timer.Dispose(); } catch { }
            base.OnFormClosed(e);
        }
    }

    // 托盘应用：服务进程监护 + 自愈重启 + WebView2 窗口
    internal sealed class TrayApp : ApplicationContext
    {
        readonly NotifyIcon _tray;
        readonly bool _startupOnly;
        // UI 线程锚点：在 STA 主线程构造，OpenWindow 从后台线程经它切回 UI 线程，
        // 保证 WebView2/WinForms 控件始终在 STA 线程创建（否则 MTA 线程建窗体失败或空白）。
        readonly Control _uiAnchor;
        internal Control UiAnchor { get { return _uiAnchor; } }
        StartupSplash _splash;
        NativeLauncher.ServiceProcess _service;
        internal bool IsServiceOnline
        {
            get { try { return _service != null && !_service.HasExited; } catch { return false; } }
        }
        volatile bool _stopping;
        volatile bool _manualRestart;
        volatile bool _adopted;
        readonly object _svcLock = new object();
        long _logOffset;
        string _prevClientUrl = "";
        int _restartFailures;
        bool _startupFailed;
        int _autoUpdateCheckStarted;
        const int MaxRestartFailures = 5;
        const int RestartDelayMs = 1500;
        // 手机访问：局域网透明转发桥（监听 0.0.0.0，转发到本机 127.0.0.1:Program.Port）
        const int MobileBridgeBasePort = 18633;
        Process _mobileBridge;
        int _mobileBridgePort;
        int _mobileBridgeTargetPort;
        string _mobileBridgeBindHost = "";

        internal TrayApp(string[] args)
        {
            _startupOnly = args.Length > 0 && args[0] == "--startup";
            _tray = new NotifyIcon();
            _tray.Text = Program.AppName + " v" + Program.AppVersion + " · HyperOS";
            _tray.Icon = LoadIcon();
            _tray.Visible = true;

            var menu = new ContextMenuStrip();
            menu.Renderer = new AuroraMenuRenderer();
            menu.Font = Aurora.FontBase;
            menu.ShowImageMargin = false;
            menu.BackColor = Aurora.BgPanel;
            menu.ForeColor = Aurora.Text;
            menu.Padding = new Padding(4, 6, 4, 6);
            var openItem = new ToolStripMenuItem("打开 KK Go 主窗口", null, (s, e) => OpenWindow());
            openItem.Font = new Font(Aurora.UiFont, 9.2F, FontStyle.Bold);
            menu.Items.Add(openItem);
            menu.Items.Add("刷新界面（F5）", null, (s, e) => RefreshUi());
            menu.Items.Add("重启服务（Ctrl+Shift+R）", null, (s, e) => RestartService());
            menu.Items.Add("停止服务（释放内存）", null, (s, e) => StopService());
            menu.Items.Add(new ToolStripSeparator());
            var healthItem = new ToolStripMenuItem("健康中心（体检 / 一键修复）…", null, (s, e) => OpenUpdateCenter("health"));
            healthItem.Font = new Font(Aurora.UiFont, 9.2F, FontStyle.Bold);
            healthItem.ForeColor = Aurora.AccentDeep;
            menu.Items.Add(healthItem);
            var updateItem = new ToolStripMenuItem("更新中心…", null, (s, e) => OpenUpdateCenter("software"));
            updateItem.Font = new Font(Aurora.UiFont, 9.2F, FontStyle.Bold);
            menu.Items.Add(updateItem);
            menu.Items.Add("检查软件更新", null, (s, e) => OpenUpdateCenter("software", true));
            menu.Items.Add("内核升级…", null, (s, e) => OpenUpdateCenter("kernel"));
            menu.Items.Add("我的项目库 / 新包", null, (s, e) => OpenUpdateCenter("projects"));
            menu.Items.Add("精选插件…", null, (s, e) => OpenUpdateCenter("plugins"));
            menu.Items.Add("手机访问（连接 KK Go 手机版）…", null, (s, e) => ShowMobileAccess());
            menu.Items.Add(new ToolStripSeparator());
            var dataDirItem = new ToolStripMenuItem("更改数据目录", null, (s, e) => ChangeDataDir());
            dataDirItem.ToolTipText = "把会话/配置/插件等数据存到别的盘（不占 C 盘），重启服务后生效";
            menu.Items.Add(dataDirItem);
            menu.Items.Add("打开数据目录", null, (s, e) => OpenDataDir());
            var autostart = new ToolStripMenuItem("开机自启", null, (s, e) => ToggleAutostart());
            autostart.Checked = IsAutostartEnabled();
            menu.Items.Add(autostart);
            menu.Items.Add("查看日志", null, (s, e) => OpenLogFile());
            menu.Items.Add("关于 KK Go", null, (s, e) => ShowAbout());
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("退出 KK Go", null, (s, e) => ExitApp());
            menu.Opening += delegate { autostart.Checked = IsAutostartEnabled(); };
            _tray.ContextMenuStrip = menu;
            _tray.DoubleClick += (s, e) => OpenWindow();
            _tray.BalloonTipClicked += (s, e) => OpenUpdateCenter("software");
            // 锚点控件在 STA 主线程创建，供后台线程 Invoke 回 UI 线程开窗
            _uiAnchor = new Control();
            _uiAnchor.CreateControl();

            // 注入原生窗口（工具条）所需回调
            DshClient.UrlProvider = delegate { return ClientUrl(); };
            DshClient.RestartHandler = delegate { RestartService(); };
            DshClient.OpenUpdateCenterHandler = delegate { OpenUpdateCenter("software"); };
            DshClient.ProjectLibraryHandler = delegate { OpenUpdateCenter("projects"); };
            DshClient.HealthCenterHandler = delegate { OpenUpdateCenter("health"); };
        }

        void OpenUpdateCenter(string tab, bool forceCheck = false)
        {
            ShowOnUi(delegate
            {
                try { UpdateCenterForm.Open(tab, forceCheck); }
                catch (Exception ex) { Program.Log("打开更新中心失败: " + ex.Message); }
            });
        }

        static Icon LoadIcon()
        {
            string ico = Path.Combine(Program.AppDir, "whale.ico");
            if (File.Exists(ico)) { try { return new Icon(ico); } catch { } }
            return SystemIcons.Application;
        }

        internal void Startup()
        {
            // BelowNormal 优先级，不抢资源
            try { Process.GetCurrentProcess().PriorityClass = ProcessPriorityClass.BelowNormal; } catch { }
            // 让桌面/开始菜单/任务栏尽快显示新图标（安装或覆盖升级后缓存可能还是旧的）
            ShellRefresh.Notify();
            StartService();
            StartAutoUpdateCheck();
        }

        // 启动后静默检查更新：发现新版本用托盘气泡提示一次（同一版本不重复打扰），
        // 点击气泡直接打开「更新中心 → 软件更新」。检查失败完全静默，不影响正常使用。
        void StartAutoUpdateCheck()
        {
            if (Interlocked.Exchange(ref _autoUpdateCheckStarted, 1) != 0) return;
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    Thread.Sleep(7000);
                    string notified = ReadUpdateNotifiedTag();
                    var list = ProjectLibrary.FetchReleases("KK-GO-DSH-Desktop", false);
                    if (list == null || list.Count == 0) return;
                    var rel = list[0];
                    string latest = (rel.Tag ?? "").TrimStart('v', 'V');
                    Version lv, cv;
                    if (!Version.TryParse(latest, out lv) || !Version.TryParse(Program.AppVersion, out cv) || lv <= cv) return;
                    if (string.Equals(notified, latest, StringComparison.OrdinalIgnoreCase)) return;
                    WriteUpdateNotifiedTag(latest);
                    Program.Log("自动检查更新: 发现新版本 v" + latest);
                    ShowOnUi(delegate
                    {
                        try
                        {
                            _tray.BalloonTipTitle = "KK Go 有新版本 v" + latest;
                            _tray.BalloonTipText = "点击这里打开更新中心，一键下载安装（会话、配置、插件都会保留）。";
                            _tray.BalloonTipIcon = ToolTipIcon.Info;
                            _tray.ShowBalloonTip(7000);
                        }
                        catch { }
                    });
                }
                catch (Exception ex)
                {
                    Program.Log("自动检查更新未命中/失败: " + ex.Message);
                }
            });
        }

        static string UpdateNotifyFile
        {
            get
            {
                string d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "KKGo");
                try { Directory.CreateDirectory(d); } catch { }
                return Path.Combine(d, "update-notified.txt");
            }
        }

        static string ReadUpdateNotifiedTag()
        {
            try { if (File.Exists(UpdateNotifyFile)) return File.ReadAllText(UpdateNotifyFile).Trim(); } catch { }
            return "";
        }

        static void WriteUpdateNotifiedTag(string tag)
        {
            try { File.WriteAllText(UpdateNotifyFile, tag ?? ""); } catch { }
        }

        // 服务是否已在监听（TCP 连接探测，比 ping HTTP 更轻）
        bool IsPortOpen()
        {
            try
            {
                using (var c = new System.Net.Sockets.TcpClient())
                {
                    var ar = c.BeginConnect("127.0.0.1", Program.Port, null, null);
                    // 被防火墙静默丢弃时 SYN 无响应，WaitOne 会超时返回 false；
                    // 端口未监听时 WaitOne 返回 true 但 EndConnect 抛异常。
                    // 两种都要判为"不通"，否则会把"端口没人听"误判成"已有服务"而放弃启动。
                    if (!ar.AsyncWaitHandle.WaitOne(2500)) return false;
                    c.EndConnect(ar);
                    return c.Connected;
                }
            }
            catch { return false; }
        }

        // 等待本地端口真正可连通（最多 seconds 秒）
        bool WaitPortReachable(int seconds)
        {
            for (int i = 0; i < seconds * 2; i++)
            {
                if (IsPortOpen()) return true;
                Thread.Sleep(500);
            }
            return IsPortOpen();
        }

        // ============================================================
        // 本机防火墙拦截回环的自愈
        // ------------------------------------------------------------
        // 现象：dsh 服务进程正常启动、端口也确实 LISTENING，但任何对本机
        // 127.0.0.1:<port> 的连接都会超时。原因不是 dsh，而是 Windows Defender
        // 防火墙按"程序"过滤入站包：内置的便携 node.exe 不在任何放行规则里，
        // 于是它监听的回环端口被静默丢包（对照实验：有放行规则的 node 0.03s
        // 连通，无规则的便携 node 6s 超时）。
        // 用户侧表现：托盘图标有了、进程也起来了，但界面永远是一张空白/错误页。
        //
        // 防火墙规则必须管理员权限才能加，所以这里在发现被拦截时弹窗征询，
        // 由用户点一次"修复"，触发 UAC 放行；随后重新探测并继续开窗。
        // ============================================================

        // 服务已报出可用地址，但端口连不上 —— 典型的被防火墙丢包
        bool IsLocalAccessBlocked()
        {
            return HasClientUrl() && !IsPortOpen();
        }

        // 以管理员权限添加内置 node 的入站放行规则（复用安装器同款脚本，规则按回环/局域网分离）
        bool AddFirewallRuleElevated()
        {
            try
            {
                string node = Program.NodeExe;
                if (!File.Exists(node)) { Program.Log("找不到内置 node.exe，跳过防火墙修复"); return false; }
                string script = Path.Combine(Program.AppDir, "tools", "add-firewall-rule.ps1");
                if (!File.Exists(script)) { Program.Log("找不到 add-firewall-rule.ps1，跳过防火墙修复"); return false; }
                var psi = new ProcessStartInfo("powershell.exe",
                    "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File \"" + script + "\"");
                // 必须 UseShellExecute=true：Verb="runas" 只有走 ShellExecute 才能触发 UAC。
                psi.UseShellExecute = true;
                psi.Verb = "runas";
                psi.WindowStyle = ProcessWindowStyle.Hidden;
                using (var p = Process.Start(psi))
                {
                    if (p != null) p.WaitForExit(30000);
                }
                Program.Log("已请求添加防火墙放行规则（UAC）");
                return true;
            }
            catch (Exception ex)
            {
                // 用户取消 UAC 时抛 Win32Exception(1223)，属正常路径
                Program.Log("添加防火墙规则失败: " + ex.Message);
                return false;
            }
        }

        // 弹窗征询用户是否修复（必须在 UI 线程）
        bool AskFixFirewallUi()
        {
            try
            {
                DialogResult r = KkDialog.Show(_uiAnchor, "Windows 防火墙拦截了本地服务",
                    "Windows 防火墙拦截了 KK Go 的本地服务端口（127.0.0.1:" + Program.Port + "），\n" +
                    "服务已经在运行，但界面无法加载。\n\n" +
                    "是否立即添加放行规则？需要管理员权限（会弹出一次 UAC 确认）。",
                    "立即放行", "暂不处理", KkKind.Warning, null);
                return r == DialogResult.Yes;
            }
            catch (Exception ex)
            {
                Program.Log("防火墙提示失败: " + ex.Message);
                return false;
            }
        }

        // 在任意线程调用：自动切到 UI 线程弹窗
        bool AskFixFirewall()
        {
            if (_uiAnchor != null && _uiAnchor.InvokeRequired)
            {
                bool res = false;
                try { _uiAnchor.Invoke(new Action(() => { res = AskFixFirewallUi(); })); }
                catch (Exception ex) { Program.Log("防火墙提示切线程失败: " + ex.Message); return false; }
                return res;
            }
            return AskFixFirewallUi();
        }

        // 保证界面能加载：必要时修复防火墙。返回 true 表示本地可访问
        bool EnsureLocalAccess()
        {
            // 给服务一点自举时间：进程刚起来时监听可能还没就绪
            if (WaitPortReachable(10)) return true;
            if (!IsLocalAccessBlocked())
            {
                // 不是被拦截（服务可能还在启动），再给一段宽限时间
                return WaitPortReachable(20);
            }
            Program.Log("服务已就绪但本地端口不可达，判定被本机防火墙拦截");
            if (!AskFixFirewall()) return false;
            if (!AddFirewallRuleElevated()) return false;
            // 规则生效后新的连接即可通过
            bool ok = WaitPortReachable(20);
            if (ok)
            {
                Program.Log("防火墙规则生效，本地端口已可达");
                // 若窗口已经开着（托盘里再次点开），把之前加载失败的错误页刷掉
                try { DshClient.Reload(); } catch { }
            }
            return ok;
        }

        void StartService()
        {
            StartServiceCore();
        }

        int FindFreePort(int from, int to)
        {
            for (int c = Math.Max(from, 1024); c < to; c++)
            {
                if (!Program.IsPortBound(c) && !Program.IsPortListening(c)) return c;
            }
            return 0;
        }

        bool StartServiceCore()
        {
            Program.RepairProfileForPlugins();
            _adopted = false;
            if (IsPortOpen())
            {
                Program.Log("端口已有服务，接管");
                _adopted = true;
                DshClient.SetServiceState(true, "服务在线 · :" + Program.Port);
                EnsureMobileBridge();
                return true;
            }
            // 端口被占用（netstat 判断，不受防火墙影响）→ 自动换空闲端口，避免 EADDRINUSE 起不来
            if (Program.IsPortBound(Program.Port))
            {
                int owner = Program.FindPortOwnerPid(Program.Port);
                Program.Log("端口 " + Program.Port + " 已被 pid=" + owner + " 占用，自动改用空闲端口");
                int alt = FindFreePort(Program.Port + 1, 19000);
                if (alt > 0) Program.OverridePort(alt);
            }
            string node = Program.NodeExe;
            string bin = Path.Combine(Program.AppDir, "dsh", "lib", "bin.js");
            if (!File.Exists(node) || !File.Exists(bin))
            {
                Program.Log("缺少 node.exe 或 bin.js，无法启动服务");
                ShowOnUi(delegate
                {
                    KkDialog.Error(_uiAnchor, Program.AppName + " · 安装不完整",
                        "安装不完整：缺少内置运行时或 DSH 内核，请重新安装 KK Go。", null);
                });
                return false;
            }
            try
            {
                // 启动前清掉上次崩溃留下的写锁（只删属主进程已不在的锁）。
                CleanStaleLocks(Program.DataDir);
                // 记录本次启动前的日志长度：只认这之后新打印的 token URL，
                // 避免把上一次启动残留的旧 token 当成"已就绪"。
                _logOffset = GetServiceLogLength();
                // 记住启动前日志里的旧 token 地址：新服务一定会打印不同的新 token，
                // 以「地址发生变化」作为就绪判据（service.log 每次启动都会重写，按字节 offset 不可靠）。
                string prevUrl = null; int prevPort;
                TryParseClientUrl(out prevUrl, out prevPort);
                _prevClientUrl = prevUrl ?? "";
                string nodePath = Path.Combine(Program.AppDir, "dsh", "node_modules");
                string dshHome = Program.DataDir;
                string args = "\"" + bin + "\" --profile web";
                string brandPatch = Path.Combine(Program.AppDir, "profiles", "kkgo.patch.yml");
                if (File.Exists(brandPatch)) args += " --patch \"" + brandPatch + "\"";
                args += " --no-open --port " + Program.Port;
                var svc = NativeLauncher.Start(node, args, Program.AppDir, nodePath, dshHome);
                _service = svc;
                File.WriteAllText(Program.PidPath, svc.ProcessId.ToString());
                Program.Log("服务已启动 pid=" + svc.ProcessId + " port=" + Program.Port);
                DshClient.SetServiceState(false, "正在启动服务…");
                // 监控线程：检测服务意外退出并触发自愈重启
                StartWatch(svc);
                // 启动看护：进程起来了不等于服务起来了（webserver 可能绑定失败直接退出）
                WatchStartup(svc);
                return true;
            }
            catch (Exception ex) { Program.Log("启动服务失败: " + ex.Message); return false; }
        }

        static long GetServiceLogLength()
        {
            try
            {
                string p = Path.Combine(Program.AppDir, "service.log");
                if (!File.Exists(p)) return 0;
                using (var fs = new FileStream(p, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                    return fs.Length;
            }
            catch { return 0; }
        }

        // 启动看护：插件多、磁盘慢时首次冷启动可能要 3~5 分钟。
        // 只有「token 地址已打印 + 本地端口确实可连」才算就绪；进程还活着就继续等，绝不误报防火墙拦截。
        void WatchStartup(NativeLauncher.ServiceProcess svc)
        {
            ThreadPool.QueueUserWorkItem(_ =>
            {
                try
                {
                    for (int i = 0; i < 600; i++)
                    {
                        // 手动重启期间也要继续看护：以前这里遇到 _manualRestart 直接 return，
                        // 一旦冷启动超过等待阈值就再也没人把界面切回新地址，用户只能看到“卡死”。
                        if (_stopping) return;
                        if (!ReferenceEquals(svc, _service)) return;
                        string u; int port;
                        if (TryParseClientUrl(out u, out port) && !string.IsNullOrEmpty(u) && IsPortOpen())
                        {
                            Program.Log("服务启动完成 url=" + u);
                            _startupFailed = false;
                            DshClient.HideRestarting();
                            DshClient.SetServiceState(true, "服务在线 · :" + Program.Port);
                            // 服务就绪后顺带拉起手机访问桥：手机 App 连上即可用，无需用户手动开任何开关
                            EnsureMobileBridge();
                            if (DshClient.HasWindow) DshClient.Refresh();
                            return;
                        }
                        if (svc.HasExited) { if (!_manualRestart) ReportStartupFailure(svc); return; }
                        if (i == 180)
                        {
                            Program.Log("启动看护等待已超过 180 秒，进程仍在运行（pid=" + svc.ProcessId + "），继续等待…");
                            if (_manualRestart) DshClient.UpdateRestartingStatus("插件仍在加载，请继续稍候（进程运行正常）…");
                            else DshClient.SetServiceState(false, "仍在启动，请稍候…");
                        }
                        if (i > 0 && i % 5 == 0)
                        {
                            if (_manualRestart)
                            {
                                if (i >= 30) DshClient.UpdateRestartingStatus("正在加载插件与界面资源（冷启动可能较慢）…");
                            }
                            else
                            {
                                string tip = i < 15 ? "正在启动服务（" + i + "s）…" : "正在加载插件（" + i + "s）…";
                                DshClient.SetServiceState(false, tip);
                            }
                        }
                        Thread.Sleep(1000);
                    }
                    if (ReferenceEquals(svc, _service) && !svc.HasExited)
                        Program.Log("启动看护等待已超过 600 秒，进程仍在运行（pid=" + svc.ProcessId + "），继续由服务监控接管…");
                }
                catch (Exception ex) { Program.Log("启动看护异常: " + ex.Message); }
            });
        }

        // 启动失败：把 dsh 真正打印的原因挖出来，用原生对话框告诉用户
        void ReportStartupFailure(NativeLauncher.ServiceProcess svc)
        {
            if (_startupFailed) return;
            _startupFailed = true;
            int code = -1;
            try { code = svc.ExitCode; } catch { }
            string tail = ReadServiceLogTail();
            Program.Log("服务启动失败 exit=" + code + " 日志: " + tail);

            string reason;
            if (tail.IndexOf("timed out waiting for the writer lock", StringComparison.OrdinalIgnoreCase) >= 0)
                reason = "上次退出留下了没清掉的写锁，导致服务起不来。已尝试自动清理，请关闭 KK Go 后重新打开。";
            else if (tail.IndexOf("required plugins did not activate", StringComparison.OrdinalIgnoreCase) >= 0)
                reason = "本地端口被占用或服务组件启动失败（dsh 报 required plugins did not activate）。";
            else if (tail.IndexOf("EADDRINUSE", StringComparison.OrdinalIgnoreCase) >= 0)
                reason = "本地端口被其他程序占用。";
            else if (tail.IndexOf("Cannot find module", StringComparison.OrdinalIgnoreCase) >= 0)
                reason = "内置运行时文件不完整（缺少模块），请重新安装。";
            else
                reason = "内置服务未能正常启动。";

            try
            {
                ShowOnUi(delegate
                {
                    KkDialog.Error(_uiAnchor, Program.AppName + " · 服务启动失败",
                        reason + "\n\n端口：" + Program.Port + "\n\n详细信息（service.log 末尾）已显示在下方，可选中复制。",
                        tail);
                });
            }
            catch { }
        }

        // 读取 service.log 末尾（dsh 服务进程会长期持有该文件的写句柄，
        // 必须用 FileShare.ReadWrite 打开，否则抛共享冲突）
        static string ReadServiceLogTail()
        {
            try
            {
                string p = Path.Combine(Program.AppDir, "service.log");
                if (!File.Exists(p)) return "(service.log 不存在)";
                using (var fs = new FileStream(p, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                {
                    int len = (int)Math.Min(fs.Length, 4000);
                    fs.Seek(-len, SeekOrigin.End);
                    byte[] buf = new byte[len];
                    fs.Read(buf, 0, len);
                    string s = Encoding.UTF8.GetString(buf);
                    if (s.Length > 1200) s = s.Substring(s.Length - 1200);
                    return s.Trim();
                }
            }
            catch (Exception ex) { return "(读取失败: " + ex.Message + ")"; }
        }

        /// <summary>
        /// 清理上次异常退出留下的 DSH 写锁。
        ///
        /// DSH 的 @deepseek-ai/dsh-atomic-write 用 `&lt;文件&gt;.lock` 做写锁，锁文件里写的是
        /// 占用的进程 pid，正常结束会删掉。但进程被强杀、或删除动作被宿主环境拦截时，
        /// 锁会留在盘上；下一次启动就永远卡在
        /// "atomic-write: timed out waiting for the writer lock at ..."，
        /// 表现为服务起不来、界面只有 404，而真正原因埋在日志里。
        ///
        /// 判定规则（宁可漏删，绝不误删）：
        ///   · 锁文件里必须是一个能解析成 pid 的整数；
        ///   · 该 pid 必须已经不在运行（否则是活着的实例在持锁，碰它就是数据竞争）。
        ///   · `.lock.takeover-*` 是 DSH 接管锁时的中间态，主人也是同一个 pid，一并清。
        /// </summary>
        static void CleanStaleLocks(string dataDir)
        {
            try
            {
                if (string.IsNullOrEmpty(dataDir) || !Directory.Exists(dataDir)) return;
                string[] locks = Directory.GetFiles(dataDir, "*.lock", SearchOption.TopDirectoryOnly);
                string[] takeovers = Directory.GetFiles(dataDir, "*.lock.takeover-*", SearchOption.TopDirectoryOnly);
                var all = new List<string>(locks);
                all.AddRange(takeovers);
                foreach (string path in all)
                {
                    string owner;
                    try
                    {
                        using (var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                        {
                            byte[] buf = new byte[64];
                            int n = fs.Read(buf, 0, buf.Length);
                            owner = Encoding.UTF8.GetString(buf, 0, n).Trim();
                        }
                    }
                    catch { continue; }

                    int pid;
                    if (!int.TryParse(owner, out pid) || pid <= 0) continue;   // 认不出主人 → 不碰
                    if (IsProcessAlive(pid)) continue;                        // 主人还活着 → 不碰
                    try
                    {
                        File.Delete(path);
                        Program.Log("清理残留锁: " + Path.GetFileName(path) + " (pid " + pid + " 已退出)");
                    }
                    catch { }
                }
            }
            catch (Exception ex) { Program.Log("清理残留锁异常: " + ex.Message); }
        }

        /// <summary>进程是否还在跑。开了 PROCESS_QUERY_LIMITED_INFORMATION 就够。</summary>
        static bool IsProcessAlive(int pid)
        {
            try
            {
                using (var p = System.Diagnostics.Process.GetProcessById(pid))
                    return !p.HasExited;
            }
            catch (ArgumentException) { return false; }   // pid 不存在 → 已退出
            catch { return true; }                          // 查不到就保守当活着，别误删
        }

        // 在 UI 线程执行（托盘应用必须从 STA 线程弹窗）
        void ShowOnUi(Action action)
        {
            try
            {
                if (_uiAnchor != null && _uiAnchor.InvokeRequired)
                {
                    _uiAnchor.BeginInvoke(action);
                }
                else action();
            }
            catch { }
        }

        // 首次运行引导：尚未配置 DeepSeek 凭据时，web 界面会弹一个挡住全部功能的
        // 「开始使用」弹窗。用户看到的是"整个应用都不能用"，而不是"还没登录"。
        // 这里先用原生对话框把原因讲清楚，并且只提示一次。
        void ShowOnboardingIfNeeded()
        {
            try
            {
                string marker = Path.Combine(Program.DataDir, "onboarding.done");
                if (File.Exists(marker)) return;
                if (!Program.HasModelCredential())
                {
                    Program.Log("未检测到 DeepSeek 凭据，显示首次运行引导");
                    ShowOnUi(delegate
                    {
                        KkDialog.Info(_uiAnchor, "欢迎使用 KK Go",
                            "KK Go 还没有连接你的 DeepSeek 账号。\n\n" +
                            "本安装包已内置免费模型插件（TokenBank、Our Free Model、XD Pool、WorkBuddy、" +
                            "NVIDIA NIM、灵犀 / Tabbit、小开 Token 银行 等）：可在侧栏打开对应插件，登录账号后" +
                            "直接用免费额度模型；也可以点窗口中央的「登录」连接 DeepSeek 账号（或填 API Key）。\n\n" +
                            "你的项目和文件始终保存在本机。");
                    });
                }
                File.WriteAllText(marker, DateTime.Now.ToString("s"));
            }
            catch (Exception ex) { Program.Log("首次运行引导失败: " + ex.Message); }
        }

        // 监控服务进程：退出即触发自愈重启（用轮询替代 Process.Exited 事件，
        // 因为原生句柄不走 .NET 的进程事件机制）。
        void StartWatch(NativeLauncher.ServiceProcess svc)
        {
            ThreadPool.QueueUserWorkItem(_ =>
            {
                try
                {
                    while (!_stopping)
                    {
                        if (svc.WaitForExit(2000)) { ServiceExited(svc); return; }
                    }
                }
                catch { }
            });
        }

        // 崩溃自愈核心：服务意外退出 → 延迟自动重启；连续失败则提示用户
        void ServiceExited(NativeLauncher.ServiceProcess svc)
        {
            // 命令行 `KK Go.exe stop` 请求：停止服务并退出托盘，绝不触发自愈重启
            if (Program.TakeStopRequest())
            {
                _stopping = true;
                _adopted = false;
                Program.Log("收到外部 stop 请求：服务已停止，托盘退出");
                ShowOnUi(delegate
                {
                    try { _tray.Visible = false; } catch { }
                    try { _tray.Dispose(); } catch { }
                    Application.Exit();
                });
                return;
            }
            if (_stopping || _manualRestart) return;
            if (_adopted) return; // 接管的外部服务没有本进程 watcher；防御性返回
            if (!ReferenceEquals(svc, _service)) return; // 已被手动重启/替换的旧进程，忽略
            // 启动阶段就已经失败并报过错：不再自愈重启，避免无限重启刷屏
            if (_startupFailed) { Program.Log("启动已失败，跳过自愈重启"); return; }
            int code = -1;
            try { code = svc.ExitCode; } catch { }
            DshClient.SetServiceState(false, "服务已退出，正在自愈…");
            Program.Log("服务意外退出 exit=" + code + "，准备自愈重启");
            ThreadPool.QueueUserWorkItem(_ =>
            {
                Thread.Sleep(RestartDelayMs);
                if (_stopping || _manualRestart) return;
                if (IsPortOpen()) return; // 已被别的实例接管
                _restartFailures++;
                if (_restartFailures > MaxRestartFailures)
                {
                    Program.Log("连续重启失败，停止自动重启并提示用户");
                    DshClient.SetServiceState(false, "服务离线");
                    _tray.ShowBalloonTip(5000, "服务反复崩溃",
                        "已连续重启失败，请打开更新中心或查看 desktop.log。", ToolTipIcon.Warning);
                    return;
                }
                StartService();
                if (IsPortOpen()) _restartFailures = 0;
            });
        }

        /// <summary>托盘/工具条「重启服务」：先二次确认（会打断正在跑的任务），再后台执行。</summary>
        internal void RestartService()
        {
            if (DshClient.RestartingLocked)
            {
                DshClient.ShowBanner("服务正在重启中，完成后会自动进入界面…");
                return;
            }
            if (!ConfirmRestart()) return;
            RestartServiceConfirmed();
        }

        /// <summary>已获用户确认后的实际重启流程（数据目录切换等明确提示过的场景可直接调用）。</summary>
        internal void RestartServiceConfirmed()
        {
            if (DshClient.RestartingLocked)
            {
                DshClient.ShowBanner("服务正在重启中，完成后会自动进入界面…");
                return;
            }
            // 立刻盖住已失效的旧页面：显示 Aurora 进度卡片（旋转环 + 实时阶段 + 已等待秒数），
            // 不再让用户对着无响应的 WebView 以为程序卡死。
            DshClient.ShowRestarting("正在停止旧服务并释放端口…");
            DshClient.SetServiceState(false, "服务重启中…");
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    bool ok = RestartServiceSync(420);
                    if (ok)
                    {
                        DshClient.HideRestarting();
                        _tray.ShowBalloonTip(2500, "KK Go", "服务已重启，界面已刷新。", ToolTipIcon.Info);
                    }
                    else
                    {
                        DshClient.HideRestarting();
                        Program.Log("手动重启服务失败");
                        DshClient.SetServiceState(false, "服务重启失败");
                        _tray.ShowBalloonTip(4000, "重启服务失败", "请到「健康中心 → 一键修复」处理，或查看 desktop.log。", ToolTipIcon.Warning);
                        string detail = ReadServiceLogTail();
                        KkDialog.Show(_uiAnchor, "服务重启失败",
                            "KK Go 本地服务未能在预期时间内就绪。\n\n可以点「重试」再启动一次，或打开「更新中心 → 健康中心 → 一键修复」自动修复依赖与端口。\n\n当前端口：" + Program.Port,
                            "重试", "关闭", KkKind.Error, detail);
                    }
                }
                catch (Exception ex)
                {
                    DshClient.HideRestarting();
                    Program.Log("重启服务异常: " + ex.Message);
                }
            });
        }

        bool ConfirmRestart()
        {
            bool confirmed = false;
            Action ask = delegate
            {
                try
                {
                    var r = KkDialog.Show(_uiAnchor, "重启 KK Go 服务",
                        "重启服务会中断当前正在运行的任务 / 会话（正在生成的回答会被停止）。\n\n确定要立即重启吗？",
                        "立即重启", "取消", KkKind.Warning, null);
                    confirmed = r == DialogResult.Yes;
                }
                catch { confirmed = false; }
            };
            try
            {
                if (_uiAnchor.InvokeRequired) _uiAnchor.Invoke(ask);
                else ask();
            }
            catch { confirmed = false; }
            return confirmed;
        }

        /// <summary>刷新界面：重新读取最新 token URL 并导航；窗口没开就先打开。</summary>
        internal void RefreshUi()
        {
            if (!DshClient.HasWindow)
            {
                OpenWindow();
                return;
            }
            DshClient.Refresh();
            if (HasClientUrl()) DshClient.ShowBanner("界面已刷新 · " + DateTime.Now.ToString("HH:mm:ss"));
        }

        /// <summary>
        /// 同步重启服务：杀整棵进程树 → 等端口释放 → 启动 → 等新 token URL 与端口可达 → 刷新窗口。
        /// 修复旧版三个致命竞态：只杀主进程导致 EADDRINUSE、没等新 token 就用旧 URL 刷新、并发重启。
        /// </summary>
        internal bool RestartServiceSync(int timeoutSeconds)
        {
            if (!Monitor.TryEnter(_svcLock, 1000)) { Program.Log("已有重启/切换在进行，忽略本次重启请求"); return false; }
            _manualRestart = true;
            try
            {
                Program.Log("开始重启服务…");
                StopServiceTree();
                _startupFailed = false;
                _restartFailures = 0;
                bool started = StartServiceCore();
                if (!started) return false;
                string u; int port;
                bool ok = WaitForNewClientUrl(timeoutSeconds, out u, out port, delegate(int elapsed)
                {
                    // 过渡卡片上实时显示阶段文字；本地计时由 RestartOverlay 自己每秒刷新
                    string phase;
                    if (elapsed < 8) phase = "正在停止旧服务并释放端口…";
                    else if (elapsed < 30) phase = "正在拉起本地服务…";
                    else phase = "正在加载插件与界面资源（冷启动可能较慢）…";
                    DshClient.UpdateRestartingStatus(phase);
                });
                if (ok)
                {
                    // 界面切回新地址由 WatchStartup 在服务真正就绪时统一负责（隐藏过渡层 + Refresh）。
                    // 这里不再重复 Refresh：否则同一时刻先 Navigate 新 token 地址、马上又 Reload 一次，既拖慢又可能打断首次加载。
                    DshClient.SetServiceState(true, "服务在线 · :" + Program.Port);
                    Program.Log("重启服务成功 url=" + u);
                }
                else
                {
                    DshClient.SetServiceState(false, "服务重启失败");
                    Program.Log("重启服务失败：" + ReadServiceLogTail());
                }
                return ok;
            }
            catch (Exception ex)
            {
                Program.Log("重启服务异常: " + ex.Message);
                return false;
            }
            finally
            {
                _manualRestart = false;
                Monitor.Exit(_svcLock);
            }
        }

        /// <summary>
        /// 健康中心「一键修复」：修 profile 配置（js-yaml / cordis / store / 插件钉版本）→
        /// 用随包 node + pnpm 11 重新同步依赖。修完由调用方安全重启服务。
        /// </summary>
        internal bool HealthFixSync(Action<string> report, out string error)
        {
            error = null;
            try
            {
                string profileDir = Path.Combine(Program.DataDir, "profiles", "web");
                if (!Directory.Exists(profileDir)) { error = "找不到 profile 目录：" + profileDir; return false; }
                report("① 正在修复 profile 配置（js-yaml / cordis / pnpm store / 插件兼容版本）…");
                Program.RepairProfileForPlugins();
                string storeBase = Program.GetProfileRealStoreBase(profileDir);
                if (storeBase.Length > 0)
                {
                    string npmrc = Path.Combine(profileDir, ".npmrc");
                    string rc = File.Exists(npmrc) ? File.ReadAllText(npmrc, new UTF8Encoding(false)) : "";
                    var cm = Regex.Match(rc, "(?im)^\\s*store-dir\\s*=\\s*(.+?)\\s*$");
                    if (cm.Success)
                    {
                        if (!string.Equals(cm.Groups[1].Value.Trim(), storeBase, StringComparison.OrdinalIgnoreCase))
                            rc = rc.Remove(cm.Index, cm.Length).Insert(cm.Index, "store-dir=" + storeBase);
                    }
                    else
                    {
                        rc = rc.Length > 0 ? (rc.TrimEnd() + "\r\nstore-dir=" + storeBase + "\r\n") : ("store-dir=" + storeBase + "\r\n");
                    }
                    File.WriteAllText(npmrc, rc, new UTF8Encoding(false));
                }

                string node = Program.NodeExe;
                string pnpmCjs = Path.Combine(Program.AppDir, "tools", "pnpm", "bin", "pnpm.cjs");
                if (!File.Exists(node) || !File.Exists(pnpmCjs))
                {
                    error = "安装不完整：缺少内置 node.exe 或 pnpm，请重新安装 KK Go。";
                    return false;
                }
                report("② 正在同步插件依赖（pnpm install，可能需要 1-3 分钟，请勿关闭）…");
                string logDir = Path.Combine(Program.AppDir, ".kkgo");
                try { Directory.CreateDirectory(logDir); } catch { }
                string logFile = Path.Combine(logDir, "health-fix.log");
                string lines =
                    "set \"NODE_OPTIONS=\"\r\n" +
                    "set \"NODE_PATH=\"\r\n" +
                    "set \"npm_config_store_dir=\"\r\n" +
                    "set \"pnpm_config_confirm_modules_purge=false\"\r\n" +
                    "set \"npm_config_confirm_modules_purge=false\"\r\n" +
                    (storeBase.Length > 0 ? "set \"pnpm_config_store_dir=" + storeBase + "\"\r\n" : "") +
                    "\"" + node + "\" \"" + pnpmCjs + "\" install --dir \"" + profileDir + "\" --no-frozen-lockfile --config.confirm-modules-purge=false > \"" + logFile + "\" 2>&1\r\n";
                string tail;
                int exit = ProcessRunner.RunCmd(lines, profileDir, logFile, 12 * 60 * 1000, out tail);
                Program.Log("健康中心一键修复 pnpm install exit=" + exit + " " + tail);
                if (exit != 0)
                {
                    error = "pnpm install 失败（exit=" + exit + "）：" + tail;
                    return false;
                }
                report("③ 依赖已同步完成。");
                return true;
            }
            catch (Exception ex) { error = ex.Message; return false; }
        }

        bool WaitForNewClientUrl(int timeoutSeconds, out string url, out int port, Action<int> progress = null)
        {
            url = null; port = 0;
            int loops = Math.Max(1, timeoutSeconds * 2);
            bool sawToken = false;
            for (int i = 0; i < loops; i++)
            {
                string u; int p;
                if (TryParseClientUrl(out u, out p) && !string.IsNullOrEmpty(u) && u != _prevClientUrl)
                {
                    url = u; port = p; sawToken = true;
                    if (IsPortOpen()) return true;
                }
                if (_service != null && _service.HasExited && !sawToken) return false;
                if (progress != null && (i % 4) == 0)
                {
                    try { progress(i / 2); } catch { }
                }
                Thread.Sleep(500);
            }
            // token 已出现但端口仍不可达：多半是防火墙，后续 EnsureLocalAccess 会引导放行
            return sawToken;
        }

        /// <summary>停止服务整棵进程树并等端口释放（不改变 _manualRestart）。</summary>
        void StopServiceTree()
        {
            StopMobileBridge();
            _stopping = true;
            try
            {
                int pid = 0;
                bool knownProcess = _service != null;
                if (_service != null) { try { pid = _service.ProcessId; } catch { } }
                if (pid <= 0)
                {
                    try
                    {
                        if (File.Exists(Program.PidPath))
                            int.TryParse(File.ReadAllText(Program.PidPath).Trim(), out pid);
                    }
                    catch { }
                }
                // PID 文件可能过期并被系统复用：只有确认是本安装目录 node.exe 才结束进程树
                bool pidOurs = pid > 0 && (knownProcess || Program.IsOurNodePath(Program.GetProcessPathSafe(pid)));
                if (pidOurs) Program.KillProcessTree(pid);
                else if (pid > 0) Program.Log("跳过非 KK Go 的 PID=" + pid + "（不结束其他程序）");
                _adopted = false;
                if (_service != null)
                {
                    try { _service.Kill(); } catch { }
                    try { _service.Dispose(); } catch { }
                    _service = null;
                }
                try { if (File.Exists(Program.PidPath)) File.Delete(Program.PidPath); } catch { }
                // 还有残留进程占着端口？只清理指向本安装目录 runtime\node.exe 的进程，绝不误杀其他程序
                int owner = Program.FindPortOwnerPid(Program.Port);
                if (owner > 0)
                {
                    bool ours = false;
                    try
                    {
                        var p = Process.GetProcessById(owner);
                        string path = p.MainModule.FileName;
                        ours = Program.IsOurNodePath(path);
                    }
                    catch { }
                    if (ours)
                    {
                        Program.Log("端口 " + Program.Port + " 仍被本程序残留进程 pid=" + owner + " 占用，结束其进程树");
                        Program.KillProcessTree(owner);
                    }
                }
                for (int i = 0; i < 16; i++)
                {
                    if (!Program.IsPortBound(Program.Port) && !IsPortOpen()) break;
                    Thread.Sleep(500);
                }
                Program.ResetActualPort();
            }
            finally { _adopted = false; _stopping = false; }
        }

        /// <summary>内核升级：停服务 → 备份旧 dsh → 换入新 dsh → 启动验证；失败自动回滚。</summary>
        internal bool ApplyKernelDirectory(string preparedDshDir, Action<string> report, out string error)
        {
            error = null;
            if (!Monitor.TryEnter(_svcLock, 1000)) { error = "另一个重启/升级任务正在进行，请稍后再试。"; return false; }
            _manualRestart = true;
            try
            {
                string dsh = Path.Combine(Program.AppDir, "dsh");
                string backup = Path.Combine(Program.AppDir, "dsh.rollback-" + DateTime.Now.ToString("yyyyMMdd-HHmmss"));
                report("正在停止当前服务…");
                StopServiceTree();
                report("正在备份旧内核（约 1-2 秒）…");
                try
                {
                    if (!Directory.Exists(preparedDshDir)) { error = "准备好的新内核目录不存在：" + preparedDshDir; return false; }
                    Directory.Move(dsh, backup);
                }
                catch (Exception ex) { error = "备份旧内核失败（文件被占用？）：" + ex.Message; return false; }
                try
                {
                    Directory.Move(preparedDshDir, dsh);
                }
                catch (Exception ex)
                {
                    error = "切换新内核失败：" + ex.Message;
                    try { Directory.Move(backup, dsh); } catch { }
                    return false;
                }
                report("新内核已就位，正在启动服务并验证…");
                _startupFailed = false;
                _restartFailures = 0;
                bool started = StartServiceCore();
                string u; int port;
                bool ok = started && WaitForNewClientUrl(150, out u, out port);
                if (!ok)
                {
                    string tail = ReadServiceLogTail();
                    report("新内核启动失败，正在自动回滚到旧内核…");
                    StopServiceTree();
                    try { if (Directory.Exists(dsh)) Directory.Delete(dsh, true); } catch { }
                    try { Directory.Move(backup, dsh); }
                    catch (Exception ex) { error = "回滚重命名失败：" + ex.Message; return false; }
                    _startupFailed = false;
                    bool startedBack = StartServiceCore();
                    string u2; int port2;
                    bool back = startedBack && WaitForNewClientUrl(120, out u2, out port2);
                    if (DshClient.HasWindow) DshClient.Refresh();
                    error = "新内核启动失败，已自动回滚到旧内核" + (back ? "并恢复服务。" : "，但旧内核也未能重新启动，请查看日志。") +
                            "\r\n\r\n新内核失败日志（service.log 末尾）：\r\n" + tail;
                    Program.Log("内核升级回滚: " + (back ? "旧内核已恢复" : "旧内核恢复失败"));
                    return false;
                }
                report("新内核启动成功，正在刷新界面…");
                DshClient.SetServiceState(true, "服务在线 · :" + Program.Port);
                if (DshClient.HasWindow) DshClient.Refresh();
                // 后台清理备份与暂存目录
                string staging = KernelUpgradeEngine.StagingRoot;
                ThreadPool.QueueUserWorkItem(delegate
                {
                    try { Directory.Delete(backup, true); } catch { }
                    try { if (Directory.Exists(staging)) Directory.Delete(staging, true); } catch { }
                });
                return true;
            }
            catch (Exception ex)
            {
                error = ex.Message;
                return false;
            }
            finally
            {
                _manualRestart = false;
                Monitor.Exit(_svcLock);
            }
        }

        // 更改数据目录：让用户把会话/配置/插件数据挪到自选的盘（不占 C 盘）。
        // 写入 安装目录\.kkgo\datadir.txt，重启服务后生效（DSH_HOME 随服务进程注入）。
        void ChangeDataDir()
        {
            try
            {
                using (var dlg = new FolderBrowserDialog())
                {
                    string init = Program.DataDir;
                    try { dlg.SelectedPath = Directory.GetParent(init) != null ? Directory.GetParent(init).FullName : init; } catch { }
                    dlg.Description = "选择 KK Go 的数据存放位置（会话、配置、插件、凭据等）";
                    if (dlg.ShowDialog() != DialogResult.OK) return;
                    string chosen = dlg.SelectedPath;
                    if (string.IsNullOrEmpty(chosen)) return;
                    Directory.CreateDirectory(chosen);
                    string cfg = Path.Combine(Program.AppDir, ".kkgo", "datadir.txt");
                    Directory.CreateDirectory(Path.GetDirectoryName(cfg));
                    File.WriteAllText(cfg, chosen);
                    Program.InvalidateDataDirCache(); // 让紧接着的 RestartService→StartService 读到新路径
                    Program.Log("数据目录已更改为 " + chosen + "，重启服务生效");
                    KkDialog.Info(_uiAnchor, "数据目录已更新",
                        "已把数据目录设为：\n" + chosen +
                        "\n\n正在重启服务使其生效，请稍候…");
                    RestartServiceConfirmed();
                }
            }
            catch (Exception ex) { Program.Log("更改数据目录失败: " + ex.Message); }
        }

        void StopService()
        {
            _manualRestart = true;
            try
            {
                StopServiceTree();
                DshClient.SetServiceState(false, "服务已停止");
                Program.Log("手动停止服务（已释放端口）");
                _tray.ShowBalloonTip(2000, "KK Go", "服务已停止。再次打开窗口或点「重启服务」即可恢复。", ToolTipIcon.Info);
            }
            catch (Exception ex) { Program.Log("停止服务异常: " + ex.Message); }
            finally { _manualRestart = false; }
        }

        // 等待服务就绪（不设硬超时：插件多、磁盘慢时首次冷启动可能 3~5 分钟；就绪即开窗）
        internal void BeginWaitAndOpen()
        {
            if (_startupOnly || Program.NoOpen) return;
            // 立刻给出可见反馈，避免用户双击后长时间看不到任何东西而误以为卡死
            try
            {
                _splash = new StartupSplash();
                _splash.Show();
            }
            catch (Exception ex) { Program.Log("显示启动进度窗失败: " + ex.Message); _splash = null; }
            ThreadPool.QueueUserWorkItem(_ =>
            {
                int waited = 0;
                while (!_stopping && (_adopted || (_service != null && !_service.HasExited)))
                {
                    // 必须等 token 地址出现：dsh 根路径不带 token 会拒绝，
                    // 只探端口通会导致窗口打开是一片空白/错误页。
                    if (HasClientUrl() && IsPortOpen())
                    {
                        Program.Log("服务就绪，打开客户端窗口");
                        if (!DshClient.HasWindow) OpenWindow();
                        return;
                    }
                    // 接管已有服务但本机日志里拿不到访问 token：给出明确处置入口，避免启动窗一直转圈
                    if (_adopted && waited >= 15)
                    {
                        Program.Log("接管已有端口服务，但无法解析带 token 的访问地址");
                        ShowOnUi(delegate
                        {
                            try { if (_splash != null && !_splash.IsDisposed) _splash.Close(); _splash = null; } catch { }
                            var r = KkDialog.Show(_uiAnchor, "端口已有服务，但无法自动打开",
                                "检测到端口 " + Program.Port + " 上已有 KK Go 服务在运行，但读不到它的访问令牌。\n\n" +
                                "可以点「重启服务」让 KK Go 重新拉起并接管界面；如果该端口是其他程序占用的，请到健康中心检查。",
                                "重启服务", "关闭", KkKind.Warning, null);
                            if (r == DialogResult.Yes) RestartServiceConfirmed();
                        });
                        return;
                    }
                    // 根据启动阶段更新进度窗文案
                    try
                    {
                        string st;
                        bool portUp = IsPortOpen();
                        if (portUp) st = waited >= 60 ? "服务已启动，仍在加载插件（首次较慢，请再稍候）…" : "服务已启动，正在加载插件…";
                        else if (waited >= 45) st = "正在启动 DSH 内核（插件较多，首次可能需要 1~3 分钟）…";
                        else if (waited >= 12) st = "正在启动本地服务进程…";
                        else st = "正在启动本地服务…";
                        ShowOnUi(delegate { try { if (_splash != null && !_splash.IsDisposed) _splash.SetStatus(st); } catch { } });
                    }
                    catch { }
                    if (waited == 150 || waited == 300)
                    {
                        Program.Log("服务仍在启动（已等待 " + waited + " 秒，进程仍在运行），继续等待…");
                        _tray.ShowBalloonTip(4000, "KK Go 正在启动", "首次加载插件较慢，服务仍在启动，就绪后会自动打开窗口。", ToolTipIcon.Info);
                    }
                    waited++;
                    Thread.Sleep(1000);
                }
                // 服务在等待期间退出：关闭进度窗（托盘/日志中已有错误提示）
                ShowOnUi(delegate { try { if (_splash != null && !_splash.IsDisposed) _splash.Close(); _splash = null; } catch { } });
            });
        }

        // service.log 里是否已出现带 token 的访问地址
        // 注意：DSH 登录 token 会持久化在 profile 中，重启/覆盖升级后 token 可能不变，
        // 因此不能要求「地址与上次不同」——否则端口已就绪也会被判为旧日志而永远不开窗。
        bool HasClientUrl()
        {
            string u; int p;
            return TryParseClientUrl(out u, out p) && !string.IsNullOrEmpty(u);
        }

        // 从 service.log 末尾解析 dsh 打印的访问地址，并记录真实监听端口
        bool TryParseClientUrl(out string url, out int port)
        {
            return TryParseClientUrlAfter(-1, out url, out port);
        }

        /// <summary>
        /// 解析带 token 的访问地址。offset >= 0 时只读取该字节偏移之后的新日志
        /// （重启/升级后必须用新 token，旧 token 已失效）。
        /// </summary>
        bool TryParseClientUrlAfter(long offset, out string url, out int port)
        {
            url = null; port = 0;
            try
            {
                string logPath = Path.Combine(Program.AppDir, "service.log");
                if (!File.Exists(logPath)) return false;
                using (var fs = new FileStream(logPath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                {
                    long start, len;
                    if (offset >= 0)
                    {
                        // service.log 每次启动都会被重写（截断）；若文件比记录的 offset 还短，
                        // 说明已换了一份新日志，必须从头读，否则永远解析不到新 token（会误报启动失败）。
                        if (fs.Length < offset) offset = 0;
                        start = offset;
                        len = fs.Length - start;
                        if (len <= 0) return false;
                        if (len > 4 * 1024 * 1024) { start = fs.Length - 4 * 1024 * 1024; len = 4 * 1024 * 1024; }
                    }
                    else
                    {
                        // dsh 启动时会把带 token 的访问地址打印在日志最开头；随后插件日志可能瞬间把文件撑到数 MB。
                        // 旧版只读末尾 256KB，会漏掉启动地址，表现为「等待服务超时（150s）」或接管已有服务后长时间不开窗。
                        // 因此未指定 offset 时从头读取前 1MB（兼容极长日志时再退化为读末尾 512KB）。
                        len = Math.Min(fs.Length, 1024 * 1024);
                        start = 0;
                    }
                    fs.Seek(start, SeekOrigin.Begin);
                    byte[] buf = new byte[len];
                    int read = 0;
                    while (read < len)
                    {
                        int n = fs.Read(buf, read, (int)len - read);
                        if (n <= 0) break;
                        read += n;
                    }
                    string text = Encoding.UTF8.GetString(buf, 0, read);
                    var matches = Regex.Matches(text, @"http://127\.0\.0\.1:(\d+)/\?token=[A-Za-z0-9_\-]+");
                    if (matches.Count == 0) return false;
                    var m = matches[matches.Count - 1];
                    url = m.Value;
                    int parsed;
                    if (int.TryParse(m.Groups[1].Value, out parsed)) port = parsed;
                    Program.SetActualPort(port);
                    return true;
                }
            }
            catch { return false; }
        }

        void OpenWindow()
        {
            // 开窗前必须确认本地端口真的连得上（可能被本机防火墙拦截）。
            // 这一步含等待与 UAC 弹窗，绝不能占用 UI 线程，所以整体丢到后台线程，
            // 真正建窗时再切回 UI 线程。
            ThreadPool.QueueUserWorkItem(_ =>
            {
                try
                {
                    bool reachable = EnsureLocalAccess();
                    // 端口不通也要开窗。
                    // 以前这里是直接 return —— 用户看到的现象是"双击了图标，什么都没发生"，
                    // 既没有界面也没有提示，最难排查。现在至少有个窗口 + 一条明确出路。
                    OpenWindowNow();
                    if (!reachable)
                    {
                        Program.Log("本地端口仍不可达，已开窗并给出处理办法");
                        ShowOnUi(delegate
                        {
                            KkDialog.Error(_uiAnchor, Program.AppName + " · 本地端口不可达",
                                "Windows 防火墙仍在拦截 KK Go 的本地服务端口（127.0.0.1:" + Program.Port + "）。\n" +
                                "服务已经在运行，但界面暂时无法加载。\n\n" +
                                "处理办法：打开「Windows 安全中心 → 防火墙和网络保护 → 允许应用通过防火墙」，" +
                                "允许「KK Go」通过专用网络；或在安全软件中放行本程序目录下的 runtime\\node.exe。\n\n" +
                                "放行后关闭并重新启动 KK Go 即可正常使用。", null);
                        });
                        return;
                    }
                    // 先把"还没登录"这件事讲清楚（窗口已经打开，弹窗会盖在应用之上）
                    ShowOnboardingIfNeeded();
                }
                catch (Exception ex) { Program.Log("开窗流程异常: " + ex.Message); }
            });
        }
        // 真正开窗：WebView2/WinForms 窗体必须在 STA UI 线程创建。
        void OpenWindowNow()
        {
            try
            {
                if (_uiAnchor != null && _uiAnchor.InvokeRequired)
                {
                    try { _uiAnchor.BeginInvoke(new Action(OpenWindowOnUiThread)); }
                    catch (Exception ex) { Program.Log("切回UI线程失败，尝试直接开窗: " + ex.Message); OpenWindowOnUiThread(); }
                    return;
                }
                OpenWindowOnUiThread();
            }
            catch (Exception ex) { Program.Log("打开窗口失败: " + ex.Message); }
        }

        void OpenWindowOnUiThread()
        {
            try
            {
                try { if (_splash != null && !_splash.IsDisposed) _splash.Close(); _splash = null; } catch { }
                bool online = IsPortOpen();
                DshClient.SetServiceState(online, online ? "服务在线 · :" + Program.Port : "服务启动中…");
                DshClient.OpenWindow(ClientUrl(), Program.AppName, LoadIcon());
                if (Program.FirstRunTemplate)
                {
                    Program.FirstRunTemplate = false;
                    // 全新安装首次打开：弹出更新中心「精选插件」页，一键补装推荐第三方插件
                    OpenUpdateCenter("plugins");
                }
            }
            catch (Exception ex) { Program.Log("打开窗口失败: " + ex.Message); }
        }

        // dsh 启动后会打印带 token 的访问地址（http://127.0.0.1:<port>/?token=xxx），
        // 根路径不带 token 会被拒绝，所以必须从 service.log 里解析出真实地址再开窗。
        internal string ClientUrl()
        {
            string baseUrl = "http://127.0.0.1:" + Program.Port;
            string u; int p;
            if (TryParseClientUrl(out u, out p) && !string.IsNullOrEmpty(u)) return u;
            return baseUrl;
        }

        // 开机自启：写 HKCU\Software\Microsoft\Windows\CurrentVersion\Run
        static readonly string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        static bool IsAutostartEnabled()
        {
            try
            {
                using (var k = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(RunKey))
                    return k != null && k.GetValue(Program.AppName) != null;
            }
            catch { return false; }
        }
        void ToggleAutostart()
        {
            try
            {
                using (var k = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(RunKey, true))
                {
                    if (k == null) return;
                    if (IsAutostartEnabled()) k.DeleteValue(Program.AppName, false);
                    else
                    {
                        string exe = Path.Combine(Program.AppDir, "KK Go.exe");
                        k.SetValue(Program.AppName, "\"" + exe + "\" --startup");
                    }
                }
            }
            catch (Exception ex) { Program.Log("自启开关失败: " + ex.Message); }
        }

        // 检查更新：统一走「更新中心」窗口（内置软件更新 + 内核升级 + 项目库 + 精选插件）。
        void CheckForUpdates()
        {
            OpenUpdateCenter("software");
        }

        // 打开数据目录（会话/配置/插件数据所在位置）
        void OpenDataDir()
        {
            try
            {
                string dir = Program.DataDir;
                Directory.CreateDirectory(dir);
                System.Diagnostics.Process.Start("explorer.exe", "\"" + dir + "\"");
            }
            catch (Exception ex) { Program.Log("打开数据目录失败: " + ex.Message); }
        }

        // 查看运行日志
        void OpenLogFile()
        {
            try
            {
                string log = Program.LogPath;
                if (!File.Exists(log)) { File.WriteAllText(log, "(暂无日志)"); }
                System.Diagnostics.Process.Start("notepad.exe", "\"" + log + "\"");
            }
            catch (Exception ex) { Program.Log("打开日志失败: " + ex.Message); }
        }

        // ---------- 手机访问（局域网转发桥） ----------
        // 为什么要有桥：DSH 只监听 127.0.0.1，手机在局域网里连不上；又不想改 DSH 的监听地址
        // （Launcher/信任围栏/插件都按 127.0.0.1 写死）。所以用内置 Node 起一个只做转发的桥，
        // 监听 0.0.0.0:<手机端口>，把 Host/Origin/Referer 重写回 127.0.0.1:<服务端口> 后转发，
        // 包含 WebSocket 升级。安装器已经为本目录的 runtime\node.exe 放行防火墙，任意端口都可入站。
        void EnsureMobileBridge()
        {
            try
            {
                if (_mobileBridge != null && !_mobileBridge.HasExited && _mobileBridgeTargetPort == Program.Port
                    && string.Equals(_mobileBridgeBindHost, GetLanIp(), StringComparison.OrdinalIgnoreCase)) return;
                StopMobileBridge();
                string script = Path.Combine(Program.AppDir, "mobile", "kkgo-mobile-bridge.cjs");
                string node = Program.NodeExe;
                if (!File.Exists(script) || !File.Exists(node))
                {
                    Program.Log("手机访问桥缺少文件: " + script);
                    return;
                }
                int port = 0;
                for (int p = MobileBridgeBasePort; p < MobileBridgeBasePort + 20; p++)
                {
                    if (!Program.IsPortBound(p)) { port = p; break; }
                }
                if (port == 0) { Program.Log("手机访问桥找不到空闲端口"); return; }
                // 只绑定当前局域网 IP（无局域网地址时退回 127.0.0.1，不暴露到所有网卡）
                string bindHost = GetLanIp();
                if (string.IsNullOrEmpty(bindHost)) bindHost = "127.0.0.1";
                var psi = new ProcessStartInfo(node, "\"" + script + "\" " + port + " " + Program.Port + " " + bindHost);
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.WindowStyle = ProcessWindowStyle.Hidden;
                psi.WorkingDirectory = Program.AppDir;
                var p2 = Process.Start(psi);
                if (p2 == null) return;
                _mobileBridge = p2;
                _mobileBridgePort = port;
                _mobileBridgeTargetPort = Program.Port;
                _mobileBridgeBindHost = bindHost;
                try { File.WriteAllText(Path.Combine(Program.AppDir, "mobile-bridge.pid"), p2.Id.ToString()); } catch { }
                Program.Log("手机访问桥已启动 pid=" + p2.Id + " 监听=" + bindHost + ":" + port + " -> 127.0.0.1:" + Program.Port);
            }
            catch (Exception ex) { Program.Log("启动手机访问桥失败: " + ex.Message); }
        }

        void StopMobileBridge()
        {
            try { if (_mobileBridge != null && !_mobileBridge.HasExited) _mobileBridge.Kill(); } catch { }
            _mobileBridge = null;
            _mobileBridgePort = 0;
            _mobileBridgeTargetPort = 0;
            _mobileBridgeBindHost = "";
            Program.StopMobileBridgeFromPidFile();
        }

        static string GetLanIp()
        {
            try
            {
                string fallback = null;
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback || ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel) continue;
                    foreach (var ua in ni.GetIPProperties().UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != System.Net.Sockets.AddressFamily.InterNetwork) continue;
                        string ip = ua.Address.ToString();
                        if (ip.StartsWith("169.254.")) continue;
                        if (ip.StartsWith("192.168.") || ip.StartsWith("10.") || ip.StartsWith("172.")) return ip;
                        if (fallback == null) fallback = ip;
                    }
                }
                return fallback ?? "";
            }
            catch { return ""; }
        }

        internal string BuildMobileUrl()
        {
            EnsureMobileBridge();
            int mp = _mobileBridgePort > 0 ? _mobileBridgePort : MobileBridgeBasePort;
            string ip = GetLanIp();
            if (string.IsNullOrEmpty(ip)) ip = "127.0.0.1";
            string token = "";
            var m = Regex.Match(ClientUrl(), "[?&]token=([^&#]+)");
            if (m.Success) token = m.Groups[1].Value;
            string url = "http://" + ip + ":" + mp + "/";
            if (!string.IsNullOrEmpty(token)) url += "?token=" + token;
            return url;
        }

        void ShowMobileAccess()
        {
            ShowOnUi(delegate
            {
                try
                {
                    string url = BuildMobileUrl();
                    bool bridgeOk = _mobileBridge != null && !_mobileBridge.HasExited;
                    string apkDir = Path.Combine(Program.AppDir, "mobile");
                    string apkPath = "";
                    try
                    {
                        var apks = Directory.GetFiles(apkDir, "KKGo-Mobile-*.apk");
                        if (apks.Length > 0) { Array.Sort(apks); apkPath = apks[apks.Length - 1]; }
                    }
                    catch { }

                    using (var f = new Form())
                    {
                        f.Text = "手机访问 · KK Go 手机版";
                        f.StartPosition = FormStartPosition.CenterScreen;
                        f.FormBorderStyle = FormBorderStyle.FixedDialog;
                        f.MaximizeBox = false;
                        f.MinimizeBox = false;
                        f.ShowInTaskbar = false;
                        f.BackColor = Aurora.BgPanel;
                        f.ForeColor = Aurora.Text;
                        f.Font = Aurora.FontBase;
                        f.ClientSize = new Size(600, 430);
                        f.TopMost = true;

                        var title = new Label();
                        title.Text = "📱 手机连接 KK Go（同一个 Wi-Fi 即可）";
                        title.Font = new Font(Aurora.UiFont, 12F, FontStyle.Bold);
                        title.ForeColor = Aurora.Text;
                        title.AutoSize = true;
                        title.Location = new Point(20, 18);
                        f.Controls.Add(title);

                        var tip = new Label();
                        tip.Text = "电脑端已经自动开启手机访问。手机安装 KK Go 手机版 APK 后，把下面地址粘贴进 App（或复制后发到手机粘贴）：";
                        tip.ForeColor = Color.FromArgb(170, 180, 200);
                        tip.Location = new Point(20, 58);
                        tip.Size = new Size(560, 40);
                        f.Controls.Add(tip);

                        var urlBox = new TextBox();
                        urlBox.Text = url;
                        urlBox.ReadOnly = true;
                        urlBox.Multiline = true;
                        urlBox.WordWrap = true;
                        urlBox.BackColor = Color.FromArgb(18, 24, 44);
                        urlBox.ForeColor = Color.FromArgb(125, 211, 252);
                        urlBox.BorderStyle = BorderStyle.FixedSingle;
                        urlBox.Font = new Font("Consolas", 10.5F);
                        urlBox.Location = new Point(20, 102);
                        urlBox.Size = new Size(560, 56);
                        urlBox.Click += delegate { try { urlBox.SelectAll(); } catch { } };
                        f.Controls.Add(urlBox);

                        var info = new Label();
                        info.Text = "手机 App 已内置：选择手机文件/相册上传、下载保存到「下载/KKGo」、复制与分享、录音授权、扫码或粘贴地址连接。";
                        info.ForeColor = Color.FromArgb(170, 180, 200);
                        info.Location = new Point(20, 170);
                        info.Size = new Size(560, 36);
                        f.Controls.Add(info);

                        var steps = new Label();
                        steps.Text = "三步开始：① 手机和电脑连同一个 Wi-Fi   ② 安装 APK   ③ 粘贴地址点「连接」";
                        steps.ForeColor = Aurora.Text;
                        steps.Location = new Point(20, 212);
                        steps.Size = new Size(560, 24);
                        f.Controls.Add(steps);

                        var apkLabel = new Label();
                        apkLabel.Text = apkPath.Length > 0
                            ? "APK 已在电脑上：" + apkPath
                            : "APK 下载：GitHub Release（schvinkk/KK-GO-DSH-Desktop）";
                        apkLabel.ForeColor = Color.FromArgb(140, 150, 170);
                        apkLabel.Location = new Point(20, 242);
                        apkLabel.Size = new Size(560, 36);
                        f.Controls.Add(apkLabel);

                        var warn = new Label();
                        if (!bridgeOk)
                        {
                            warn.Text = "⚠ 手机访问桥未启动：请确认安装完整（mobile\\kkgo-mobile-bridge.cjs）后重启 KK Go。";
                            warn.ForeColor = Color.FromArgb(248, 113, 113);
                            warn.Location = new Point(20, 282);
                            warn.Size = new Size(560, 34);
                            f.Controls.Add(warn);
                        }
                        else
                        {
                            warn.Text = "打不开时：确认手机与电脑同一 Wi-Fi，且路由器未开启「AP 隔离」；电脑首次可能弹防火墙提示，请点允许。";
                            warn.ForeColor = Color.FromArgb(140, 150, 170);
                            warn.Location = new Point(20, 282);
                            warn.Size = new Size(560, 34);
                            f.Controls.Add(warn);
                        }

                        var copyBtn = new Button();
                        copyBtn.Text = "复制手机连接地址";
                        copyBtn.FlatStyle = FlatStyle.Flat;
                        copyBtn.FlatAppearance.BorderSize = 0;
                        copyBtn.BackColor = Aurora.AccentDeep;
                        copyBtn.ForeColor = Color.White;
                        copyBtn.Font = new Font(Aurora.UiFont, 9.5F, FontStyle.Bold);
                        copyBtn.Location = new Point(20, 340);
                        copyBtn.Size = new Size(170, 38);
                        copyBtn.Click += delegate
                        {
                            try { Clipboard.SetText(url); } catch { }
                            copyBtn.Text = "已复制 ✓";
                        };
                        f.Controls.Add(copyBtn);

                        var openBtn = new Button();
                        openBtn.Text = "在本机浏览器预览";
                        openBtn.FlatStyle = FlatStyle.Flat;
                        openBtn.FlatAppearance.BorderColor = Color.FromArgb(70, 80, 110);
                        openBtn.BackColor = Color.FromArgb(28, 36, 62);
                        openBtn.ForeColor = Aurora.Text;
                        openBtn.Location = new Point(200, 340);
                        openBtn.Size = new Size(160, 38);
                        openBtn.Click += delegate { try { Process.Start(url); } catch { } };
                        f.Controls.Add(openBtn);

                        var folderBtn = new Button();
                        folderBtn.Text = "打开 APK 目录";
                        folderBtn.FlatStyle = FlatStyle.Flat;
                        folderBtn.FlatAppearance.BorderColor = Color.FromArgb(70, 80, 110);
                        folderBtn.BackColor = Color.FromArgb(28, 36, 62);
                        folderBtn.ForeColor = Aurora.Text;
                        folderBtn.Location = new Point(370, 340);
                        folderBtn.Size = new Size(120, 38);
                        folderBtn.Click += delegate { try { if (Directory.Exists(apkDir)) Process.Start("explorer.exe", "\"" + apkDir + "\""); } catch { } };
                        f.Controls.Add(folderBtn);

                        var closeBtn = new Button();
                        closeBtn.Text = "关闭";
                        closeBtn.FlatStyle = FlatStyle.Flat;
                        closeBtn.FlatAppearance.BorderColor = Color.FromArgb(70, 80, 110);
                        closeBtn.BackColor = Color.FromArgb(28, 36, 62);
                        closeBtn.ForeColor = Aurora.Text;
                        closeBtn.Location = new Point(500, 340);
                        closeBtn.Size = new Size(80, 38);
                        closeBtn.Click += delegate { f.Close(); };
                        f.Controls.Add(closeBtn);
                        f.CancelButton = closeBtn;

                        f.ShowDialog();
                    }
                }
                catch (Exception ex)
                {
                    Program.Log("打开手机访问窗口失败: " + ex.Message);
                    KkDialog.Error(_uiAnchor, "手机访问窗口", "打开手机访问窗口失败：" + ex.Message, null);
                }
            });
        }

        // 关于：显示版本、内核、数据目录、端口
        void ShowAbout()
        {
            ShowOnUi(delegate
            {
                KkDialog.Info(_uiAnchor, "关于 " + Program.AppName,
                    Program.AppName + " 桌面版  v" + Program.AppVersion + "\n" +
                    "内核 @deepseek-ai/dsh  " + Program.CurrentKernelVersion + "\n\n" +
                    "数据目录：" + Program.DataDir + "\n" +
                    "服务端口：" + Program.Port + "\n" +
                    "安装目录：" + Program.AppDir + "\n\n" +
                    "托盘右键可检查更新、打开数据目录、查看日志。");
            });
        }

        void ExitApp()
        {
            _stopping = true;
            StopService();
            _tray.Visible = false;
            _tray.Dispose();
            ExitThread();
        }

        // 处理重复启动实例发来的「打开窗口」自定义消息
        internal sealed class WindowMessageFilter : IMessageFilter
        {
            readonly TrayApp _app;
            internal WindowMessageFilter(TrayApp app) { _app = app; }
            public bool PreFilterMessage(ref Message m)
            {
                if (m.Msg == NativeMethods.WM_SHOW_APP) { _app.OpenWindow(); return true; }
                return false;
            }
        }
    }

    internal static class NativeMethods
    {
        internal const int WM_SHOW_APP = 0x0400 + 42;
        [DllImport("user32.dll", CharSet = CharSet.Auto)]
        static extern IntPtr SendMessageTimeout(IntPtr hWnd, uint Msg, IntPtr wParam, IntPtr lParam,
            uint flags, uint timeout, out IntPtr result);
        // 广播给所有顶层窗口；已有实例的消息过滤器会响应
        internal static void PostNotifyMessage()
        {
            IntPtr res;
            SendMessageTimeout((IntPtr)0xffff, WM_SHOW_APP, IntPtr.Zero, IntPtr.Zero, 2, 1000, out res);
        }

        [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
        internal static extern IntPtr CreateFile(string lpFileName, uint dwDesiredAccess, uint dwShareMode,
            IntPtr lpSecurityAttributes, uint dwCreationDisposition, uint dwFlagsAndAttributes, IntPtr hTemplateFile);

        [DllImport("kernel32.dll")]
        internal static extern IntPtr GetStdHandle(int nStdHandle);

        [DllImport("dwmapi.dll")]
        internal static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);
    }
}

