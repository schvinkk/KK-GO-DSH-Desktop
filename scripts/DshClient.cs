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
        // 顶部 Aurora 工具条（自绘）
        // ============================================================
        sealed class AuroraToolbar : Control
        {
            internal Action RefreshClicked;
            internal Action RestartClicked;
            internal Action UpdateCenterClicked;
            internal Action LibraryClicked;
            internal bool Online;
            internal string StatusText = "服务连接中…";
            internal Icon AppIcon;
            Image _iconBmp;

            sealed class Btn { internal string Key; internal string Label; internal Rectangle Rect; internal bool Hover; internal bool Down; internal bool Accent; }
            readonly Btn[] _btns = new Btn[]
            {
                new Btn { Key = "library", Label = "我的项目库" },
                new Btn { Key = "update",  Label = "更新中心", Accent = true },
                new Btn { Key = "restart", Label = "重启服务" },
                new Btn { Key = "refresh", Label = "刷新界面" }
            };
            int _hotKey = -1;

            internal AuroraToolbar()
            {
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer
                    | ControlStyles.ResizeRedraw, true);
                Height = 58;
                Dock = DockStyle.Top;
                Cursor = Cursors.Default;
            }

            internal void SetState(bool online, string text)
            {
                Online = online;
                StatusText = text ?? "";
                Invalidate();
            }

            void LayoutButtons()
            {
                int right = Width - 14;
                int y = (Height - 32) / 2;
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    int w = TextRenderer.MeasureText(b.Label, Aurora.FontBold).Width + 26;
                    if (b.Accent) w += 6;
                    b.Rect = new Rectangle(right - w, y, w, 32);
                    right -= w + 8;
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
                }
                catch (Exception ex) { Program.Log("工具条按钮异常: " + ex.Message); }
            }

            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                // 极光渐变背景
                using (var bg = new LinearGradientBrush(new Rectangle(0, 0, Math.Max(1, Width), Height + 1),
                    Color.FromArgb(11, 17, 42), Color.FromArgb(28, 24, 78), 0f))
                    g.FillRectangle(bg, 0, 0, Width, Height);
                using (var glow = new LinearGradientBrush(new Rectangle(0, 0, Math.Max(1, Width), Height + 1),
                    Color.FromArgb(0, 34, 211, 238), Color.FromArgb(70, 34, 211, 238), 0f))
                {
                    var blend = new ColorBlend(3);
                    blend.Colors = new Color[] { Color.FromArgb(0, 34, 211, 238), Color.FromArgb(55, 99, 102, 241), Color.FromArgb(0, 139, 92, 246) };
                    blend.Positions = new float[] { 0f, 0.55f, 1f };
                    glow.InterpolationColors = blend;
                    g.FillRectangle(glow, 0, 0, Width, Height);
                }
                using (var line = new Pen(Color.FromArgb(70, 110, 130, 230)))
                    g.DrawLine(line, 0, Height - 1, Width, Height - 1);

                // 图标
                try
                {
                    if (_iconBmp == null && AppIcon != null) _iconBmp = AppIcon.ToBitmap();
                    if (_iconBmp != null)
                    {
                        var ir = new Rectangle(14, (Height - 34) / 2, 34, 34);
                        using (var path = Aurora.Round(ir, 9)) g.SetClip(path);
                        g.DrawImage(_iconBmp, ir);
                        g.ResetClip();
                    }
                }
                catch { }

                // 标题 + 副标题
                Aurora.DrawText(g, "KK Go", new Font(Aurora.UiFont, 13F, FontStyle.Bold), Color.White,
                    new Rectangle(58, 10, 110, 22), StringAlignment.Near, StringAlignment.Center);
                string sub = "AURORA · v" + Program.AppVersion + " · 内核 " + Program.CurrentKernelVersion;
                Aurora.DrawText(g, sub, Aurora.FontTiny, Color.FromArgb(180, 196, 255),
                    new Rectangle(58, 30, 330, 18), StringAlignment.Near, StringAlignment.Center);

                // 状态胶囊
                int titleW = TextRenderer.MeasureText("KK Go", new Font(Aurora.UiFont, 13F, FontStyle.Bold)).Width;
                var chip = new Rectangle(58 + 76, (Height - 24) / 2, 176, 24);
                Aurora.FillRound(g, chip, 12, Color.FromArgb(60, 14, 22, 50));
                Aurora.DrawRound(g, chip, 12, Color.FromArgb(90, 120, 140, 230), 1f);
                Color dot = Online ? Color.FromArgb(52, 211, 153) : Color.FromArgb(251, 191, 36);
                using (var db = new SolidBrush(dot))
                    g.FillEllipse(db, chip.X + 10, chip.Y + 8, 8, 8);
                Aurora.DrawText(g, StatusText, Aurora.FontSmall, Color.FromArgb(226, 232, 255),
                    new Rectangle(chip.X + 24, chip.Y, chip.Width - 28, chip.Height), StringAlignment.Near, StringAlignment.Center);

                // 右侧按钮
                LayoutButtons();
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    bool hover = i == _hotKey;
                    var r = b.Rect;
                    Color c1, c2, tc;
                    if (b.Accent)
                    {
                        c1 = b.Down ? Color.FromArgb(67, 56, 202) : (hover ? Color.FromArgb(129, 140, 248) : Color.FromArgb(99, 102, 241));
                        c2 = b.Down ? Color.FromArgb(109, 64, 230) : (hover ? Color.FromArgb(167, 139, 250) : Color.FromArgb(139, 92, 246));
                        tc = Color.White;
                    }
                    else
                    {
                        c1 = b.Down ? Color.FromArgb(38, 51, 96) : (hover ? Color.FromArgb(60, 76, 140) : Color.FromArgb(34, 46, 92));
                        c2 = c1; tc = hover ? Color.White : Color.FromArgb(220, 230, 255);
                    }
                    if (c1 == c2) Aurora.FillRound(g, r, 9, c1);
                    else Aurora.FillRoundGradient(g, r, 9, c1, c2, 0f);
                    Aurora.DrawRound(g, r, 9, Color.FromArgb(110, 150, 170, 255), 1f);
                    Aurora.DrawText(g, b.Label, Aurora.FontBold, tc, r, StringAlignment.Center, StringAlignment.Center);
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
                Text = title + " · Aurora";
                Icon = icon;
                BackColor = Aurora.BgDeep;
                StartPosition = FormStartPosition.CenterScreen;
                Width = 1360;
                Height = 860;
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

                _banner = new Label();
                _banner.Dock = DockStyle.Top;
                _banner.Height = 0;
                _banner.Visible = false;
                _banner.BackColor = Color.FromArgb(55, 48, 163);
                _banner.ForeColor = Color.White;
                _banner.Font = Aurora.FontBold;
                _banner.TextAlign = ContentAlignment.MiddleLeft;
                _banner.Padding = new Padding(16, 0, 0, 0);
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
                try
                {
                    int one = 1;
                    NativeMethods.DwmSetWindowAttribute(Handle, 20, ref one, sizeof(int));
                }
                catch { }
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

            internal void ShowBanner(string text, int ms)
            {
                if (IsDisposed) return;
                try
                {
                    _banner.Text = "  ✦  " + text;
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