// KK Go 桌面版 —— 原生客户端窗口 (WebView2) · Aurora 极光界面
// 编译：见 build.ps1。与 Launcher.cs 一起编译进 "KK Go.exe"。
// 职责：
//   * 承载 http://127.0.0.1:<port> 的原生窗口，统一 KK Go 新图标；
//   * 顶部「Aurora 工具条」：服务状态灯 / 刷新界面 / 重启服务 / 更新中心 / 项目库；
//   * 修复刷新失效：每次刷新都重新从 service.log 读取最新 token URL 再导航（不再用旧地址）；
//   * 支持 F5 / Ctrl+R 刷新、Ctrl+Shift+R 重启服务、F12 开发者工具；消息横幅提示。
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace DshGo
{
    internal static class DshClient
    {
        static Control _lastControl;
        static string _lastUrl;
        static MainForm _mainForm;
        static bool _serviceOnline;
        static string _serviceText = "服务连接中…";

        /// <summary>由 TrayApp 注入：返回 service.log 里最新的带 token 地址。</summary>
        internal static Func<string> UrlProvider;
        /// <summary>由 TrayApp 注入：重启服务（异步，自行刷新窗口）。</summary>
        internal static Action RestartHandler;
        /// <summary>由 TrayApp 注入：打开更新中心。</summary>
        internal static Action OpenUpdateCenterHandler;
        /// <summary>由 TrayApp 注入：直接打开更新中心的「我的项目库」页。</summary>
        internal static Action ProjectLibraryHandler;
        /// <summary>由 TrayApp 注入：打开「健康中心」（环境体检 + 一键修复）。</summary>
        internal static Action HealthCenterHandler;

        internal static bool HasWindow { get { return _mainForm != null && !_mainForm.IsDisposed; } }

        internal static void OpenWindow(string url, string title, Icon icon)
        {
            var existing = _mainForm;
            if (existing != null && !existing.IsDisposed)
            {
                try
                {
                    if (existing.WindowState == FormWindowState.Minimized) existing.WindowState = FormWindowState.Normal;
                    existing.Show();
                    existing.Activate();
                    existing.RefreshFromUrl(false);
                    return;
                }
                catch { }
            }

            try
            {
                if (WebView2Available())
                {
                    var f = new MainForm(url, title, icon);
                    _mainForm = f;
                    f.Show();
                    return;
                }
            }
            catch (Exception ex)
            {
                Program.Log("WebView2 初始化失败，回退浏览器: " + ex.Message);
            }
            FallbackToBrowser(url);
        }

        /// <summary>刷新界面：重新读取最新 token URL 后导航；地址未变则 Reload。</summary>
        internal static void Refresh()
        {
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.RefreshFromUrl(false); }));
                else f.RefreshFromUrl(false);
            }
            catch (Exception ex) { Program.Log("刷新界面异常: " + ex.Message); }
        }

        /// <summary>兼容旧调用：防火墙放行后把错误页刷掉。</summary>
        internal static void Reload() { Refresh(); }

        internal static void SetServiceState(bool online, string text)
        {
            _serviceOnline = online;
            _serviceText = text;
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.UpdateServiceState(online, text); }));
                else f.UpdateServiceState(online, text);
            }
            catch { }
        }

        internal static void ShowBanner(string text)
        {
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.ShowBanner(text, 5000); }));
                else f.ShowBanner(text, 5000);
            }
            catch { }
        }

        static bool WebView2Available()
        {
            try
            {
                using (var k = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\EdgeWebView\Application"))
                    if (k != null && k.GetSubKeyNames().Length > 0) return true;
                using (var k = Microsoft.Win32.Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\EdgeWebView\Application"))
                    if (k != null && k.GetSubKeyNames().Length > 0) return true;
                return File.Exists(Path.Combine(Program.AppDir, "WebView2Loader.dll"));
            }
            catch { return false; }
        }

        static void FallbackToBrowser(string url)
        {
            try
            {
                string edge = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
                    "Microsoft", "Edge", "Application", "msedge.exe");
                if (File.Exists(edge))
                {
                    System.Diagnostics.Process.Start(edge, "--app=\"" + url + "\"");
                    return;
                }
            }
            catch { }
            try { System.Diagnostics.Process.Start(url); }
            catch (Exception ex) { Program.Log("打开浏览器失败: " + ex.Message); }
        }

        // ============================================================
        // 顶部工具条（HyperOS 清爽风格，自绘）
        // ============================================================
        sealed class AuroraToolbar : Control
        {
            internal Action RefreshClicked;
            internal Action RestartClicked;
            internal Action UpdateCenterClicked;
            internal Action LibraryClicked;
            internal Action HealthClicked;
            internal Action SettingsClicked;
            internal bool Online;
            internal string StatusText = "服务连接中…";
            internal Icon AppIcon;
            Image _brandBmp;

            sealed class Btn { internal string Key; internal string Label; internal string Icon; internal Rectangle Rect; internal bool Hover; internal bool Down; internal bool Accent; }
            readonly Btn[] _btns = new Btn[]
            {
                new Btn { Key = "settings", Label = "设置", Icon = "settings" },
                new Btn { Key = "health",   Label = "健康中心", Icon = "health" },
                new Btn { Key = "library",  Label = "项目库", Icon = "projects" },
                new Btn { Key = "restart",  Label = "重启", Icon = "restart" },
                new Btn { Key = "refresh",  Label = "刷新", Icon = "refresh" },
                new Btn { Key = "update",   Label = "更新中心", Icon = null, Accent = true }
            };
            int _hotKey = -1;

            internal AuroraToolbar()
            {
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer
                    | ControlStyles.ResizeRedraw, true);
                Height = 58;
                Dock = DockStyle.Top;
                Cursor = Cursors.Default;
                try { _brandBmp = Aurora.LoadBrandBitmap(36); } catch { }
            }

            internal void SetState(bool online, string text)
            {
                Online = online;
                StatusText = text ?? "";
                Invalidate();
            }

            void LayoutButtons()
            {
                int right = Width - 16;
                int y = (Height - 32) / 2;
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    int w = TextRenderer.MeasureText(b.Label, Aurora.FontBold).Width + (string.IsNullOrEmpty(b.Icon) ? 24 : 44);
                    if (b.Accent) w += 8;
                    b.Rect = new Rectangle(right - w, y, w, 32);
                    right -= w + 6;
                }
            }

            protected override void OnResize(EventArgs e)
            {
                base.OnResize(e);
                LayoutButtons();
                Invalidate();
            }

            protected override void OnMouseMove(MouseEventArgs e)
            {
                base.OnMouseMove(e);
                int hit = HitTest(e.Location);
                if (hit != _hotKey)
                {
                    _hotKey = hit;
                    Cursor = hit >= 0 ? Cursors.Hand : Cursors.Default;
                    Invalidate();
                }
            }

            protected override void OnMouseLeave(EventArgs e)
            {
                base.OnMouseLeave(e);
                if (_hotKey != -1) { _hotKey = -1; Cursor = Cursors.Default; Invalidate(); }
            }

            int HitTest(Point p)
            {
                for (int i = 0; i < _btns.Length; i++)
                    if (_btns[i].Rect.Contains(p)) return i;
                return -1;
            }

            protected override void OnMouseDown(MouseEventArgs e)
            {
                base.OnMouseDown(e);
                int hit = HitTest(e.Location);
                if (hit >= 0 && e.Button == MouseButtons.Left) { _btns[hit].Down = true; Invalidate(); }
            }

            protected override void OnMouseUp(MouseEventArgs e)
            {
                base.OnMouseUp(e);
                int hit = HitTest(e.Location);
                for (int i = 0; i < _btns.Length; i++)
                {
                    bool was = _btns[i].Down;
                    _btns[i].Down = false;
                    if (was && i == hit) Fire(_btns[i].Key);
                }
                Invalidate();
            }

            void Fire(string key)
            {
                try
                {
                    if (key == "refresh" && RefreshClicked != null) RefreshClicked();
                    else if (key == "restart" && RestartClicked != null) RestartClicked();
                    else if (key == "update" && UpdateCenterClicked != null) UpdateCenterClicked();
                    else if (key == "library" && LibraryClicked != null) LibraryClicked();
                    else if (key == "health" && HealthClicked != null) HealthClicked();
                    else if (key == "settings" && SettingsClicked != null) SettingsClicked();
                }
                catch { }
            }

            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                using (var bg = new SolidBrush(Color.White)) g.FillRectangle(bg, 0, 0, Width, Height);
                using (var line = new Pen(Aurora.Line)) g.DrawLine(line, 0, Height - 1, Width, Height - 1);

                // 品牌区：圆角徽标 + KK Go + 版本胶囊 + 在线状态
                int x = 16;
                if (_brandBmp != null)
                {
                    g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                    g.DrawImage(_brandBmp, x, (Height - 36) / 2, 36, 36);
                }
                x += 46;
                Aurora.DrawText(g, "KK Go", Aurora.FontTitle, Aurora.Text, new Rectangle(x, 9, 108, 26), StringAlignment.Near, StringAlignment.Center);
                x += 88;
                string ver = "v" + Program.AppVersion;
                int vw = TextRenderer.MeasureText(ver, Aurora.FontTiny).Width + 16;
                var vr = new Rectangle(x, 17, vw, 22);
                Aurora.FillRound(g, vr, 11, Aurora.SoftBlue);
                Aurora.DrawText(g, ver, Aurora.FontTiny, Aurora.AccentDeep, vr, StringAlignment.Center, StringAlignment.Center);
                x += vw + 8;

                string st = Online ? "在线" : (StatusText != null && StatusText.Contains("启动") ? "启动中…" : "离线");
                int sw = TextRenderer.MeasureText(st, Aurora.FontTiny).Width + 30;
                var sr = new Rectangle(x, 17, sw, 22);
                Aurora.FillRound(g, sr, 11, Online ? Aurora.SoftGreen : Aurora.SoftAmber);
                using (var dot = new SolidBrush(Online ? Aurora.Green : Aurora.Amber))
                    g.FillEllipse(dot, sr.X + 9, sr.Y + 8, 6, 6);
                Aurora.DrawText(g, st, Aurora.FontTiny, Online ? Color.FromArgb(21, 132, 82) : Color.FromArgb(178, 112, 8),
                    new Rectangle(sr.X + 19, sr.Y, sr.Width - 22, sr.Height), StringAlignment.Center, StringAlignment.Center);

                // 右侧按钮
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    var r = b.Rect;
                    bool hover = i == _hotKey;
                    if (r.Width <= 0) continue;
                    if (b.Accent)
                    {
                        Color c1 = b.Down ? Color.FromArgb(21, 78, 182) : (hover ? Color.FromArgb(58, 138, 255) : Aurora.Accent);
                        Color c2 = b.Down ? Color.FromArgb(21, 78, 182) : (hover ? Color.FromArgb(65, 148, 255) : Aurora.AccentHover);
                        Aurora.FillRoundGradient(g, r, 10, c1, c2, 0f);
                        Aurora.DrawText(g, b.Label, Aurora.FontBold, Color.White, r, StringAlignment.Center, StringAlignment.Center);
                    }
                    else
                    {
                        Color bgc = b.Down ? Color.FromArgb(219, 234, 255) : (hover ? Aurora.SoftBlue : Color.FromArgb(246, 248, 252));
                        Aurora.FillRound(g, r, 10, bgc);
                        Aurora.DrawRound(g, r, 10, hover ? Color.FromArgb(184, 213, 255) : Aurora.Line, 1f);
                        Color tc = hover ? Aurora.AccentDeep : Aurora.Text;
                        if (!string.IsNullOrEmpty(b.Icon))
                        {
                            KKIcons.Draw(g, b.Icon, new RectangleF(r.X + 10, r.Y + (r.Height - 15) / 2f, 15, 15), hover ? Aurora.Accent : Aurora.SubText, 1.6f);
                            Aurora.DrawText(g, b.Label, Aurora.FontBold, tc, new Rectangle(r.X + 29, r.Y, r.Width - 34, r.Height), StringAlignment.Center, StringAlignment.Center);
                        }
                        else Aurora.DrawText(g, b.Label, Aurora.FontBold, tc, r, StringAlignment.Center, StringAlignment.Center);
                    }
                }
            }
        }

        // ============================================================
        // 主窗口
        // ============================================================
        sealed class MainForm : Form
        {
            readonly Control _webHost;
            readonly Panel _webHostPanel;
            readonly Label _banner;
            readonly Timer _bannerTimer;
            readonly AuroraToolbar _toolbar;
            Type _webViewType;
            Control _webCtl;
            bool _ready;

            internal MainForm(string url, string title, Icon icon)
            {
                Name = "DshWindow";
                Text = string.IsNullOrEmpty(title) ? "KK Go" : title;
                Icon = icon;
                BackColor = Aurora.BgDeep;
                StartPosition = FormStartPosition.CenterScreen;
                Width = 1380;
                Height = 880;
                MinimumSize = new Size(1000, 660);
                DoubleBuffered = true;

                _toolbar = new AuroraToolbar();
                _toolbar.AppIcon = icon;
                _toolbar.Online = _serviceOnline;
                _toolbar.StatusText = _serviceText;
                _toolbar.RefreshClicked = delegate { RefreshFromUrl(true); };
                _toolbar.RestartClicked = delegate { if (RestartHandler != null) RestartHandler(); };
                _toolbar.UpdateCenterClicked = delegate { if (OpenUpdateCenterHandler != null) OpenUpdateCenterHandler(); };
                _toolbar.LibraryClicked = delegate { if (ProjectLibraryHandler != null) ProjectLibraryHandler(); };
                _toolbar.HealthClicked = delegate { if (HealthCenterHandler != null) HealthCenterHandler(); };
                _toolbar.SettingsClicked = delegate { RunWebScript("window.__kkgoOpenSettings && window.__kkgoOpenSettings()"); };

                _banner = new Label();
                _banner.Dock = DockStyle.Top;
                _banner.Height = 0;
                _banner.Visible = false;
                _banner.BackColor = Aurora.SoftBlue;
                _banner.ForeColor = Aurora.AccentDeep;
                _banner.Font = Aurora.FontBold;
                _banner.TextAlign = ContentAlignment.MiddleLeft;
                _banner.Padding = new Padding(18, 0, 0, 0);
                _bannerTimer = new Timer();
                _bannerTimer.Interval = 5000;
                _bannerTimer.Tick += delegate { _bannerTimer.Stop(); _banner.Visible = false; };

                _webHostPanel = new Panel();
                _webHostPanel.Dock = DockStyle.Fill;
                _webHostPanel.BackColor = Aurora.BgDeep;

                Controls.Add(_webHostPanel);
                Controls.Add(_banner);
                Controls.Add(_toolbar);
                _webHostPanel.BringToFront();
                _webHost = _webHostPanel;

                _lastUrl = url;
                Load += delegate { InitializeWebView(); };
            }

            protected override void OnHandleCreated(EventArgs e)
            {
                base.OnHandleCreated(e);
                Aurora.ApplyHyperChrome(Handle);
            }

            void InitializeWebView()
            {
                try
                {
                    Type type = null;
                    foreach (var asm in AppDomain.CurrentDomain.GetAssemblies())
                    {
                        type = asm.GetType("Microsoft.Web.WebView2.WinForms.WebView2");
                        if (type != null) break;
                    }
                    if (type == null)
                        type = Type.GetType("Microsoft.Web.WebView2.WinForms.WebView2, Microsoft.Web.WebView2.WinForms", true);
                    _webViewType = type;
                    var ctl = (Control)Activator.CreateInstance(type);
                    ctl.Dock = DockStyle.Fill;
                    _webHost.Controls.Add(ctl);
                    _webCtl = ctl;
                    _lastControl = ctl;

                    MethodInfo ensure = null;
                    foreach (var m in type.GetMethods())
                    {
                        if (m.Name == "EnsureCoreWebView2Async" && m.GetParameters().Length == 1) { ensure = m; break; }
                    }
                    if (ensure == null)
                        throw new InvalidOperationException("WebView2 缺少 EnsureCoreWebView2Async(environment) 重载");

                    object env = CreateEnvironment();
                    var task = (System.Threading.Tasks.Task)ensure.Invoke(ctl, env == null ? new object[] { null } : new object[] { env });
                    System.Threading.Tasks.Task.Run((Action)delegate
                    {
                        try
                        {
                            task.Wait(30000);
                            Action navigate = delegate
                            {
                                if (IsDisposed) return;
                                _ready = true;
                                NavigateCore(_lastUrl);
                            };
                            if (ctl.InvokeRequired) ctl.BeginInvoke(navigate);
                            else navigate();
                        }
                        catch (Exception ex) { Program.Log("WebView2 导航失败: " + ex.Message); }
                    });
                }
                catch (Exception ex)
                {
                    Program.Log("WebView2 初始化失败，回退浏览器: " + ex.Message);
                    try { FallbackToBrowser(_lastUrl); } catch { }
                }
            }

            static object CreateEnvironment()
            {
                try
                {
                    string dir = Path.GetFullPath(Path.Combine(Program.DataDir, "WebView2"));
                    if (!Path.IsPathRooted(dir)) throw new InvalidOperationException("数据目录不是绝对路径: " + dir);
                    Directory.CreateDirectory(dir);

                    Type envType = null;
                    foreach (var asm in AppDomain.CurrentDomain.GetAssemblies())
                    {
                        envType = asm.GetType("Microsoft.Web.WebView2.Core.CoreWebView2Environment");
                        if (envType != null) break;
                    }
                    if (envType == null)
                        envType = Type.GetType("Microsoft.Web.WebView2.Core.CoreWebView2Environment, Microsoft.Web.WebView2.Core", true);

                    MethodInfo create = null;
                    foreach (var m in envType.GetMethods())
                    {
                        if (m.Name == "CreateAsync" && m.GetParameters().Length == 3) { create = m; break; }
                    }
                    if (create == null) throw new InvalidOperationException("CoreWebView2Environment.CreateAsync 重载缺失");

                    var created = (System.Threading.Tasks.Task)create.Invoke(null, new object[] { null, dir, null });
                    created.GetAwaiter().GetResult();
                    object result = created.GetType().GetProperty("Result").GetValue(created, null);
                    Program.Log("WebView2 用户数据目录: " + dir);
                    return result;
                }
                catch (Exception ex)
                {
                    Program.Log("创建 WebView2 环境失败，改用默认用户数据目录: " + ex.Message);
                    return null;
                }
            }

            /// <summary>用反射导航：优先 CoreWebView2.Navigate(url)，其次 Source 属性。</summary>
            void NavigateCore(string url)
            {
                var ctl = _webCtl;
                if (ctl == null || IsDisposed) return;
                try
                {
                    object core = null;
                    try
                    {
                        var p = ctl.GetType().GetProperty("CoreWebView2");
                        if (p != null) core = p.GetValue(ctl, null);
                    }
                    catch { }
                    if (core != null)
                    {
                        var nav = core.GetType().GetMethod("Navigate", new Type[] { typeof(string) });
                        if (nav != null) { nav.Invoke(core, new object[] { url }); return; }
                    }
                    var srcProp = ctl.GetType().GetProperty("Source");
                    if (srcProp != null && srcProp.PropertyType == typeof(Uri))
                        srcProp.SetValue(ctl, new Uri(url), null);
                }
                catch (Exception ex) { Program.Log("导航失败: " + ex.Message); }
            }

            void ReloadCore()
            {
                var ctl = _webCtl;
                if (ctl == null) return;
                try
                {
                    var p = ctl.GetType().GetProperty("CoreWebView2");
                    object core = p != null ? p.GetValue(ctl, null) : null;
                    if (core != null)
                    {
                        var m = core.GetType().GetMethod("Reload", Type.EmptyTypes);
                        if (m != null) { m.Invoke(core, null); return; }
                    }
                    var srcProp = ctl.GetType().GetProperty("Source");
                    if (srcProp != null) srcProp.SetValue(ctl, new Uri(_lastUrl), null);
                }
                catch (Exception ex) { Program.Log("刷新失败: " + ex.Message); }
            }

            /// <summary>核心刷新：重新读取最新 token URL；地址变了就导航到新地址，否则 Reload。</summary>
            internal void RefreshFromUrl(bool userInitiated)
            {
                if (IsDisposed) return;
                string fresh = _lastUrl;
                if (UrlProvider != null)
                {
                    try { string u = UrlProvider(); if (!string.IsNullOrEmpty(u)) fresh = u; }
                    catch { }
                }
                bool same = string.Equals(fresh, _lastUrl, StringComparison.Ordinal);
                _lastUrl = fresh;
                if (!_ready || _webCtl == null)
                {
                    Program.Log("刷新界面：WebView2 尚未就绪，稍后自动使用最新地址");
                    if (userInitiated) ShowBanner("界面正在初始化，稍候会自动加载最新地址…", 3000);
                    return;
                }
                if (same) ReloadCore();
                else NavigateCore(fresh);
                Program.Log("刷新界面" + (userInitiated ? "（手动）" : "") + (same ? "：Reload 当前地址" : "：已切换到最新 token 地址"));
                if (userInitiated) ShowBanner("界面已刷新 · " + DateTime.Now.ToString("HH:mm:ss"), 3000);
            }

            internal void UpdateServiceState(bool online, string text)
            {
                if (IsDisposed) return;
                _toolbar.SetState(online, text);
            }

            /// <summary>在 WebView2 页面里执行一段脚本（用于打开整合后的设置中心等）。</summary>
            internal void RunWebScript(string js)
            {
                try
                {
                    var ctl = _webCtl;
                    if (ctl == null) return;
                    var p = ctl.GetType().GetProperty("CoreWebView2");
                    object core = p != null ? p.GetValue(ctl, null) : null;
                    if (core == null) return;
                    var m = core.GetType().GetMethod("ExecuteScriptAsync", new Type[] { typeof(string) });
                    if (m != null) m.Invoke(core, new object[] { js });
                }
                catch { }
            }

            internal void ShowBanner(string text, int ms)
            {
                if (IsDisposed) return;
                try
                {
                    _banner.Text = "  " + text;
                    _banner.Height = 32;
                    _banner.Visible = true;
                    _banner.BringToFront();
                    _webHostPanel.BringToFront();
                    _bannerTimer.Stop();
                    _bannerTimer.Interval = ms;
                    _bannerTimer.Start();
                }
                catch { }
            }

            protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
            {
                if (keyData == Keys.F5 || keyData == (Keys.Control | Keys.R))
                {
                    RefreshFromUrl(true);
                    return true;
                }
                if (keyData == (Keys.Control | Keys.Shift | Keys.R))
                {
                    if (RestartHandler != null) RestartHandler();
                    return true;
                }
                if (keyData == Keys.F12 && _webCtl != null)
                {
                    try
                    {
                        var p = _webCtl.GetType().GetProperty("CoreWebView2");
                        object core = p != null ? p.GetValue(_webCtl, null) : null;
                        if (core != null)
                        {
                            var m = core.GetType().GetMethod("OpenDevToolsWindow", Type.EmptyTypes);
                            if (m != null) m.Invoke(core, null);
                        }
                    }
                    catch { }
                    return true;
                }
                return base.ProcessCmdKey(ref msg, keyData);
            }

            protected override void OnFormClosed(FormClosedEventArgs e)
            {
                base.OnFormClosed(e);
                if (_mainForm == this) { _mainForm = null; _lastControl = null; }
            }
        }
    }
}