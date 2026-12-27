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
            internal bool Online;
            internal string StatusText = "服务连接中…";
            internal Icon AppIcon;
            Image _iconBmp;

            sealed class Btn { internal string Key; internal string Label; internal Rectangle Rect; internal bool Hover; internal bool Down; internal bool Accent; }
            readonly Btn[] _btns = new Btn[]
            {
                new Btn { Key = "health",  Label = "健康中心" },
                new Btn { Key = "library", Label = "项目库" },
                new Btn { Key = "restart", Label = "重启" },
                new Btn { Key = "refresh", Label = "刷新" },
                new Btn { Key = "update",  Label = "更新中心", Accent = true }
            };
            int _hotKey = -1;

            internal AuroraToolbar()
            {
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer
                    | ControlStyles.ResizeRedraw, true);
                Height = 64;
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
                int right = Width - 16;
                int y = (Height - 34) / 2;
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    int w = TextRenderer.MeasureText(b.Label, Aurora.FontBold).Width + 26;
                    if (b.Accent) w += 8;
                    b.Rect = new Rectangle(right - w, y, w, 34);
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
                }
                catch (Exception ex) { Program.Log("工具条按钮异常: " + ex.Message); }
            }

            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;
                // HyperOS 纯白顶栏 + 极细描边，不再用压暗的紫蓝渐变
                using (var bg = new SolidBrush(Color.FromArgb(255, 255, 255))) g.FillRectangle(bg, 0, 0, Width, Height);
                using (var wash = new LinearGradientBrush(new Rectangle(0, 0, Math.Max(1, Width), Height + 1),
                    Color.FromArgb(0, 52, 130, 255), Color.FromArgb(12, 52, 130, 255), 90f))
                    g.FillRectangle(wash, 0, 0, Width, Height);
                using (var line = new Pen(Aurora.Line)) g.DrawLine(line, 0, Height - 1, Width, Height - 1);

                // 品牌图标（清晰的二次元半身徽标，高质量缩放）
                try
                {
                    if (_iconBmp == null) _iconBmp = Aurora.LoadBrandBitmap(36);
                    if (_iconBmp == null && AppIcon != null) _iconBmp = AppIcon.ToBitmap();
                    if (_iconBmp != null)
                    {
                        var ir = new Rectangle(16, (Height - 36) / 2, 36, 36);
                        using (var path = Aurora.Round(ir, 10)) g.SetClip(path);
                        g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                        g.DrawImage(_iconBmp, ir);
                        g.ResetClip();
                    }
                }
                catch { }

                // 标题
                var titleFont = new Font(Aurora.UiFont, 14.5F, FontStyle.Bold);
                string title = "KK Go";
                using (var titleFontDispose = titleFont)
                {
                    int titleW = TextRenderer.MeasureText(title, titleFont).Width;
                    Aurora.DrawText(g, title, titleFont, Aurora.Text, new Rectangle(64, 11, 120, 24), StringAlignment.Near, StringAlignment.Center);

                    // 状态胶囊：严格排在标题之后，不再与副标题重叠
                    int chipX = 64 + titleW + 10;
                    int chipTextW = Math.Min(230, TextRenderer.MeasureText(StatusText, Aurora.FontSmall).Width);
                    var chip = new Rectangle(chipX, 10, chipTextW + 34, 26);
                    Color chipBg, chipFg, dot;
                    if (Online) { chipBg = Aurora.SoftGreen; chipFg = Color.FromArgb(21, 122, 69); dot = Color.FromArgb(36, 196, 106); }
                    else if (StatusText != null && (StatusText.IndexOf("失败") >= 0 || StatusText.IndexOf("错误") >= 0 || StatusText.IndexOf("已停止") >= 0))
                    { chipBg = Aurora.SoftRed; chipFg = Color.FromArgb(190, 48, 38); dot = Aurora.Red; }
                    else { chipBg = Aurora.SoftAmber; chipFg = Color.FromArgb(158, 92, 0); dot = Aurora.Amber; }
                    Aurora.FillRound(g, chip, 13, chipBg);
                    using (var db = new SolidBrush(dot)) g.FillEllipse(db, chip.X + 10, chip.Y + 9, 8, 8);
                    Aurora.DrawText(g, StatusText, Aurora.FontSmall, chipFg,
                        new Rectangle(chip.X + 24, chip.Y, chip.Width - 30, chip.Height), StringAlignment.Near, StringAlignment.Center);

                    string sub = "HyperOS 清爽设计 · v" + Program.AppVersion + " · 内核 " + Program.CurrentKernelVersion;
                    int subW = Math.Max(60, chip.X - 64 - 12);
                    Aurora.DrawText(g, sub, Aurora.FontTiny, Aurora.SubText,
                        new Rectangle(64, 37, subW, 16), StringAlignment.Near, StringAlignment.Center);
                }

                // 右侧按钮
                LayoutButtons();
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    bool hover = i == _hotKey;
                    var r = b.Rect;
                    if (b.Accent)
                    {
                        Color c1 = b.Down ? Aurora.AccentDeep : (hover ? Aurora.IndigoLight : Aurora.Accent);
                        Color c2 = b.Down ? Color.FromArgb(21, 78, 182) : (hover ? Color.FromArgb(58, 138, 255) : Aurora.AccentHover);
                        Aurora.FillRoundGradient(g, r, 12, c1, c2, 0f);
                        Aurora.DrawText(g, b.Label, Aurora.FontBold, Color.White, r, StringAlignment.Center, StringAlignment.Center);
                    }
                    else
                    {
                        Color bgc = b.Down ? Color.FromArgb(225, 237, 255) : (hover ? Aurora.SoftBlue : Color.FromArgb(246, 248, 251));
                        Aurora.FillRound(g, r, 12, bgc);
                        Aurora.DrawRound(g, r, 12, hover ? Color.FromArgb(186, 214, 255) : Aurora.Line, 1f);
                        Aurora.DrawText(g, b.Label, Aurora.FontBold, hover ? Aurora.AccentDeep : Aurora.Text, r, StringAlignment.Center, StringAlignment.Center);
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
                Text = title + " · KK Go";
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