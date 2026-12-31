// KK Go 桌面版 —— 原生客户端窗口 (WebView2) · Aurora 极光界面
// 编译：见 build.ps1。与 Launcher.cs 一起编译进 "KK Go.exe"。
// 职责：
//   * 承载 http://127.0.0.1:<port> 的原生窗口，统一 KK Go 新图标；
//   * 顶部「Aurora 工具条」：服务状态灯 / 刷新界面 / 重启服务 / 更新中心 / 项目库；
//   * 修复刷新失效：每次刷新都重新从 service.log 读取最新 token URL 再导航（不再用旧地址）；
//   * 支持 F5 / Ctrl+R 刷新、Ctrl+Shift+R 重启服务、F12 开发者工具；消息横幅提示。
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;

namespace DshGo
{
    internal static class DshClient
    {
        static Control _lastControl;
        static string _lastUrl;
        static MainForm _mainForm;
        static bool _serviceOnline;
        static string _serviceText = "服务连接中…";
        static string _workspace = LoadWorkspace();
        // 工作区记忆（沿用历史文件名，保证老用户配置不丢）
        static string WorkspaceFile { get { return Path.Combine(Program.DataDir, "fusion-workspace.txt"); } }
        static string LoadWorkspace()
        {
            try
            {
                string p = WorkspaceFile;
                if (File.Exists(p))
                {
                    string d = File.ReadAllText(p, Encoding.UTF8).Trim();
                    if (!string.IsNullOrEmpty(d) && Directory.Exists(d)) return d;
                }
            }
            catch { }
            return "";
        }
        static void SaveWorkspace(string dir)
        {
            try
            {
                Directory.CreateDirectory(Program.DataDir);
                File.WriteAllText(WorkspaceFile, dir ?? "", new UTF8Encoding(false));
            }
            catch { }
        }
        static string _oauthResult = "";
        static TcpListener _oauthListener;
        static readonly object _oauthLock = new object();
        static readonly Color ShellBg = Color.FromArgb(238, 242, 247);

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

        // ============================================================
        // 重启服务过渡层：重启/冷启动期间不再让 WebView 停在已失效的旧页面（看起来像卡死），
        // 而是显示 Aurora 风格的进度卡片（旋转指示 + 实时阶段 + 已等待秒数），服务就绪后自动进入界面。
        // ============================================================
        static volatile bool _restartingLock;
        internal static bool RestartingLocked { get { return _restartingLock; } }

        internal static void ShowRestarting(string status)
        {
            _restartingLock = true;
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.ShowRestartOverlay(status); }));
                else f.ShowRestartOverlay(status);
            }
            catch { }
        }

        internal static void UpdateRestartingStatus(string status)
        {
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.UpdateRestartOverlay(status); }));
                else f.UpdateRestartOverlay(status);
            }
            catch { }
        }

        internal static void HideRestarting()
        {
            _restartingLock = false;
            var f = _mainForm;
            if (f == null || f.IsDisposed) return;
            try
            {
                if (f.InvokeRequired) f.BeginInvoke(new Action(delegate { f.HideRestartOverlay(); }));
                else f.HideRestartOverlay();
            }
            catch { }
        }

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
            internal Action MinimizeClicked;
            internal Action MaximizeClicked;
            internal Action CloseClicked;
            internal bool IsMaximized;
            internal bool Online;
            internal string StatusText = "服务连接中…";
            internal Icon AppIcon;
            Image _brandBmp;

            sealed class Btn { internal string Key; internal string Label; internal string Icon; internal Rectangle Rect; internal bool Hover; internal bool Down; internal bool Accent; }
            readonly Btn[] _btns = new Btn[]
            {
                new Btn { Key = "settings", Label = "设置", Icon = "settings" },
                new Btn { Key = "health",   Label = "健康", Icon = "health" },
                new Btn { Key = "library",  Label = "项目库", Icon = "projects" },
                new Btn { Key = "restart",  Label = "重启", Icon = "restart" },
                new Btn { Key = "refresh",  Label = "刷新", Icon = "refresh" },
                new Btn { Key = "update",   Label = "更新中心", Icon = null, Accent = true }
            };
            int _hotKey = -1;
            int _hotCap = -1;
            int _downCap = -1;
            bool _compact;
            bool _layoutLogged;
            readonly Rectangle[] _capRects = new Rectangle[3];
            readonly float _s = 1f;

            int CapW { get { return S(132); } }
            int S(float v) { return (int)Math.Round(v * _s); }
            float Sf(float v) { return v * _s; }

            [DllImport("user32.dll")] static extern bool ReleaseCapture();
            [DllImport("user32.dll")] static extern IntPtr SendMessage(IntPtr hWnd, int msg, int wParam, IntPtr lParam);
            const int WM_NCLBUTTONDOWN = 0xA1;
            const int HTCAPTION = 2;

            internal AuroraToolbar()
            {
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer
                    | ControlStyles.ResizeRedraw, true);
                try
                {
                    using (var g = Graphics.FromHwnd(IntPtr.Zero)) { _s = Math.Max(1f, Math.Min(2.25f, g.DpiX / 96f)); }
                }
                catch { _s = 1f; }
                Height = S(52);
                Dock = DockStyle.Top;
                BackColor = ShellBg;
                Cursor = Cursors.Default;
                try { _brandBmp = Aurora.LoadBrandBitmap(S(32)); } catch { }
            }

            internal void SetState(bool online, string text)
            {
                Online = online;
                StatusText = text ?? "";
                Invalidate();
            }

            void LayoutButtons()
            {
                // 最右侧预留给自绘的最小化 / 最大化 / 关闭按钮（与标题栏融为一体），所有尺寸随系统 DPI 缩放
                int capLeft = Width - CapW;
                int capBtnW = S(44);
                for (int i = 0; i < 3; i++)
                    _capRects[i] = new Rectangle(capLeft + i * capBtnW, 0, capBtnW, Height);
                int right = capLeft - S(8);
                int btnH = S(32);
                int y = (Height - btnH) / 2;
                int gap = S(5);
                // 先按「图标 + 文字」计算总宽；极端窄窗口（如 1366 屏 + 150% 缩放）放不下时
                // 自动切换为图标模式，保证「设置 / 健康」等功能按钮与窗口控制按钮永不被挤出屏幕。
                if (!_layoutLogged)
                {
                    _layoutLogged = true;
                    try { Program.Log("[toolbar] Width=" + Width + " Height=" + Height + " s=" + _s + " capLeft=" + capLeft + " dpi=" + (int)Math.Round(_s * 96)); } catch { }
                }
                int total = 0;
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    total += TextRenderer.MeasureText(b.Label, Aurora.FontBold).Width + (string.IsNullOrEmpty(b.Icon) ? S(22) : S(34)) + (b.Accent ? S(8) : 0) + (i > 0 ? gap : 0);
                }
                _compact = total > Math.Max(0, (capLeft - S(8) - S(8)));
                for (int i = 0; i < _btns.Length; i++)
                {
                    var b = _btns[i];
                    int w;
                    if (_compact && !string.IsNullOrEmpty(b.Icon))
                        w = S(34);
                    else
                    {
                        w = TextRenderer.MeasureText(b.Label, Aurora.FontBold).Width + (string.IsNullOrEmpty(b.Icon) ? S(22) : S(34));
                        if (b.Accent) w += S(8);
                    }
                    b.Rect = new Rectangle(right - w, y, w, btnH);
                    right -= w + gap;
                }
                if (capLeft < S(132)) { /* 窗口极窄时窗口控制区仍保留在右上角，允许覆盖空白品牌区 */ }
                try { if (Environment.GetEnvironmentVariable("KKGO_UI_DEBUG") == "1") { var sb = new System.Text.StringBuilder(); sb.Append("[toolbar-btn] W=" + Width + " capLeft=" + capLeft + " s=" + _s + " compact=" + _compact); foreach (var bb in _btns) sb.Append(" " + bb.Key + "=" + bb.Rect.X + ".." + bb.Rect.Right); Program.Log(sb.ToString()); } } catch { }
            }

            protected override void OnHandleCreated(EventArgs e)
            {
                base.OnHandleCreated(e);
                LayoutButtons();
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
                int cap = CapHit(e.Location);
                if (hit != _hotKey || cap != _hotCap)
                {
                    _hotKey = hit; _hotCap = cap;
                    Cursor = (hit >= 0 || cap >= 0) ? Cursors.Hand : Cursors.Default;
                    Invalidate();
                }
            }

            protected override void OnMouseLeave(EventArgs e)
            {
                base.OnMouseLeave(e);
                if (_hotKey != -1 || _hotCap != -1)
                {
                    _hotKey = -1; _hotCap = -1; Cursor = Cursors.Default; Invalidate();
                }
            }

            int HitTest(Point p)
            {
                for (int i = 0; i < _btns.Length; i++)
                    if (_btns[i].Rect.Contains(p)) return i;
                return -1;
            }

            int CapHit(Point p)
            {
                for (int i = 0; i < 3; i++)
                    if (_capRects[i].Contains(p)) return i;
                return -1;
            }

            protected override void OnMouseDown(MouseEventArgs e)
            {
                base.OnMouseDown(e);
                if (e.Button != MouseButtons.Left) return;
                int cap = CapHit(e.Location);
                if (cap >= 0) { _downCap = cap; Invalidate(); return; }
                int hit = HitTest(e.Location);
                if (hit >= 0) { _btns[hit].Down = true; Invalidate(); return; }
                // 空白区域 = 窗口标题栏：拖动窗口
                try
                {
                    var form = FindForm();
                    if (form != null)
                    {
                        ReleaseCapture();
                        SendMessage(form.Handle, WM_NCLBUTTONDOWN, HTCAPTION, IntPtr.Zero);
                    }
                }
                catch { }
            }

            protected override void OnMouseDoubleClick(MouseEventArgs e)
            {
                base.OnMouseDoubleClick(e);
                if (e.Button == MouseButtons.Left && HitTest(e.Location) < 0 && CapHit(e.Location) < 0)
                {
                    try { if (MaximizeClicked != null) MaximizeClicked(); } catch { }
                }
            }

            protected override void OnMouseUp(MouseEventArgs e)
            {
                base.OnMouseUp(e);
                if (_downCap >= 0)
                {
                    int cap = CapHit(e.Location);
                    int down = _downCap;
                    _downCap = -1; Invalidate();
                    if (cap == down && e.Button == MouseButtons.Left)
                    {
                        try
                        {
                            if (down == 0 && MinimizeClicked != null) MinimizeClicked();
                            else if (down == 1 && MaximizeClicked != null) MaximizeClicked();
                            else if (down == 2 && CloseClicked != null) CloseClicked();
                        }
                        catch { }
                    }
                    return;
                }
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
                g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;
                using (var bg = new SolidBrush(ShellBg)) g.FillRectangle(bg, 0, 0, Width, Height);

                // 品牌区：圆角徽标 + KK Go + 版本胶囊 + 在线状态（随 DPI 缩放）
                int x = S(14);
                int brandSize = S(32);
                if (_brandBmp != null)
                {
                    g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                    g.DrawImage(_brandBmp, x, (Height - brandSize) / 2, brandSize, brandSize);
                }
                x += S(42);
                int brandW = TextRenderer.MeasureText("KK Go", Aurora.FontTitle).Width + S(6);
                Aurora.DrawText(g, "KK Go", Aurora.FontTitle, Aurora.Text, new Rectangle(x, S(6), brandW, S(28)), StringAlignment.Near, StringAlignment.Center);
                x += brandW;
                string ver = "v" + Program.AppVersion;
                int vw = TextRenderer.MeasureText(ver, Aurora.FontTiny).Width + S(16);
                var vr = new Rectangle(x, S(15), vw, S(22));
                Aurora.FillRound(g, vr, S(11), Aurora.SoftBlue);
                Aurora.DrawText(g, ver, Aurora.FontTiny, Aurora.AccentDeep, vr, StringAlignment.Center, StringAlignment.Center);
                x += vw + S(7);

                string st = Online ? "在线" : (StatusText != null && StatusText.Contains("启动") ? "启动中…" : "离线");
                int sw = TextRenderer.MeasureText(st, Aurora.FontTiny).Width + S(28);
                var sr = new Rectangle(x, S(15), sw, S(22));
                Aurora.FillRound(g, sr, S(11), Online ? Aurora.SoftGreen : Aurora.SoftAmber);
                using (var dot = new SolidBrush(Online ? Aurora.Green : Aurora.Amber))
                    g.FillEllipse(dot, sr.X + S(8), sr.Y + S(8), S(6), S(6));
                Aurora.DrawText(g, st, Aurora.FontTiny, Online ? Color.FromArgb(21, 132, 82) : Color.FromArgb(178, 112, 8),
                    new Rectangle(sr.X + S(17), sr.Y, sr.Width - S(20), sr.Height), StringAlignment.Center, StringAlignment.Center);

                // 右侧功能按钮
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
                        Aurora.FillRoundGradient(g, r, S(10), c1, c2, 0f);
                        Aurora.DrawText(g, b.Label, Aurora.FontBold, Color.White, r, StringAlignment.Center, StringAlignment.Center);
                    }
                    else
                    {
                        Color bgc = b.Down ? Color.FromArgb(214, 231, 255) : (hover ? Aurora.SoftBlue : Color.White);
                        Aurora.FillRound(g, r, S(10), bgc);
                        Aurora.DrawRound(g, r, S(10), hover ? Color.FromArgb(184, 213, 255) : Color.FromArgb(225, 231, 241), Sf(1f));
                        Color tc = hover ? Aurora.AccentDeep : Aurora.Text;
                        if (!string.IsNullOrEmpty(b.Icon))
                        {
                            if (_compact)
                            {
                                float isz = S(16);
                                KKIcons.Draw(g, b.Icon, new RectangleF(r.X + (r.Width - isz) / 2f, r.Y + (r.Height - isz) / 2f, isz, isz), hover ? Aurora.Accent : Aurora.SubText, Sf(1.6f));
                            }
                            else
                            {
                                KKIcons.Draw(g, b.Icon, new RectangleF(r.X + S(9), r.Y + (r.Height - S(15)) / 2f, S(15), S(15)), hover ? Aurora.Accent : Aurora.SubText, Sf(1.6f));
                                Aurora.DrawText(g, b.Label, Aurora.FontBold, tc, new Rectangle(r.X + S(27), r.Y, r.Width - S(31), r.Height), StringAlignment.Center, StringAlignment.Center);
                            }
                        }
                        else Aurora.DrawText(g, b.Label, Aurora.FontBold, tc, r, StringAlignment.Center, StringAlignment.Center);
                    }
                }

                // 自绘窗口控制按钮（最小化 / 最大化·还原 / 关闭）
                for (int i = 0; i < 3; i++)
                {
                    var cr = _capRects[i];
                    bool hover = _hotCap == i || _downCap == i;
                    Color ic = Aurora.Text;
                    if (i == 2 && hover)
                    {
                        using (var rb = new SolidBrush(Color.FromArgb(232, 17, 35))) g.FillRectangle(rb, cr);
                        ic = Color.White;
                    }
                    else if (hover)
                    {
                        using (var hb = new SolidBrush(Color.FromArgb(220, 226, 236))) g.FillRectangle(hb, cr);
                    }
                    float cx = cr.X + cr.Width / 2f, cy = cr.Y + cr.Height / 2f;
                    using (var pen = new Pen(ic, Sf(1.25f)))
                    {
                        pen.StartCap = LineCap.Round; pen.EndCap = LineCap.Round; pen.LineJoin = LineJoin.Round;
                        if (i == 0) g.DrawLine(pen, cx - Sf(5f), cy, cx + Sf(5f), cy);
                        else if (i == 1)
                        {
                            if (IsMaximized)
                            {
                                g.DrawRectangle(pen, cx - Sf(5f), cy - Sf(3.5f), Sf(8f), Sf(8f));
                                g.DrawLines(pen, new PointF[] { new PointF(cx - Sf(3f), cy - Sf(4.5f)), new PointF(cx + Sf(4.5f), cy - Sf(4.5f)), new PointF(cx + Sf(4.5f), cy + Sf(3f)) });
                            }
                            else g.DrawRectangle(pen, cx - Sf(5f), cy - Sf(5f), Sf(10f), Sf(10f));
                        }
                        else
                        {
                            g.DrawLine(pen, cx - Sf(5f), cy - Sf(5f), cx + Sf(5f), cy + Sf(5f));
                            g.DrawLine(pen, cx - Sf(5f), cy + Sf(5f), cx + Sf(5f), cy - Sf(5f));
                        }
                    }
                }
            }
        }

        // ============================================================
        // 主窗口
        // ============================================================
        // ============================================================
        // 重启服务 / 冷启动过渡卡片：替代“旧页面无响应”的假死观感
        // ============================================================
        sealed class RestartOverlay : Control
        {
            internal string Status = "正在重启服务…";
            readonly System.Windows.Forms.Timer _timer;
            readonly Font _titleFont, _statusFont, _elapsedFont, _hintFont;
            readonly float _s = 1f;
            float _angle;
            DateTime _shownAt = DateTime.Now;

            internal RestartOverlay()
            {
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
                try { using (var g = Graphics.FromHwnd(IntPtr.Zero)) _s = Math.Max(1f, Math.Min(2.25f, g.DpiX / 96f)); }
                catch { _s = 1f; }
                _titleFont = new Font(Aurora.UiFont, 15F, FontStyle.Bold);
                _statusFont = new Font(Aurora.UiFont, 10.5F);
                _elapsedFont = new Font(Aurora.UiFont, 9F);
                _hintFont = new Font(Aurora.UiFont, 8.6F);
                _timer = new System.Windows.Forms.Timer();
                _timer.Interval = 33;
                _timer.Tick += delegate { _angle = (_angle + 5f) % 360f; Invalidate(); };
                BackColor = ShellBg;
            }

            int S(float v) { return (int)Math.Round(v * _s); }

            internal void ShowOverlay()
            {
                Visible = true;
                BringToFront();
                _shownAt = DateTime.Now;
                _angle = 0;
                try { _timer.Start(); } catch { }
                Invalidate();
            }

            internal void HideOverlay()
            {
                try { _timer.Stop(); } catch { }
                Visible = false;
            }

            protected override void Dispose(bool disposing)
            {
                if (disposing)
                {
                    try { _timer.Stop(); _timer.Dispose(); } catch { }
                    try { _titleFont.Dispose(); _statusFont.Dispose(); _elapsedFont.Dispose(); _hintFont.Dispose(); } catch { }
                }
                base.Dispose(disposing);
            }

            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;
                int W = Width, H = Height;
                if (W <= 0 || H <= 0) return;
                using (var bg = new LinearGradientBrush(new Rectangle(0, 0, W, H), Color.FromArgb(245, 248, 252), Color.FromArgb(231, 238, 248), LinearGradientMode.Vertical))
                    g.FillRectangle(bg, 0, 0, W, H);
                // 极光氛围装饰
                using (var b1 = new SolidBrush(Color.FromArgb(22, 52, 130, 255)))
                    g.FillEllipse(b1, W - S(260), -S(90), S(340), S(340));
                using (var b2 = new SolidBrush(Color.FromArgb(16, 110, 170, 255)))
                    g.FillEllipse(b2, -S(120), H - S(220), S(300), S(300));

                int cardW = Math.Min(S(540), Math.Max(S(300), W - S(40)));
                int cardH = Math.Min(S(318), Math.Max(S(240), H - S(40)));
                int x = (W - cardW) / 2;
                int y = (H - cardH) / 2;

                // 柔和投影
                for (int i = 3; i >= 1; i--)
                {
                    using (var sp = Aurora.Round(new Rectangle(x, y + S(4 + i * 2), cardW, cardH), S(22)))
                    using (var sb = new SolidBrush(Color.FromArgb(10 + (3 - i) * 4, 30, 60, 120)))
                        g.FillPath(sb, sp);
                }
                Rectangle card = new Rectangle(x, y, cardW, cardH);
                using (var cp = Aurora.Round(card, S(22)))
                {
                    using (var cb = new SolidBrush(Color.White)) g.FillPath(cb, cp);
                    using (var pen = new Pen(Color.FromArgb(226, 233, 243), 1f)) g.DrawPath(pen, cp);
                }

                // 旋转指示环
                int cx = x + cardW / 2;
                int cy = y + S(74);
                int rad = S(24);
                Rectangle ring = new Rectangle(cx - rad, cy - rad, rad * 2, rad * 2);
                using (var track = new Pen(Color.FromArgb(229, 236, 246), S(5))) g.DrawEllipse(track, ring);
                using (var arc = new Pen(Aurora.Accent, S(5)))
                {
                    arc.StartCap = LineCap.Round;
                    arc.EndCap = LineCap.Round;
                    g.DrawArc(arc, ring, _angle, 105f);
                }
                using (var arc2 = new Pen(Color.FromArgb(120, 92, 158, 255), S(5)))
                {
                    arc2.StartCap = LineCap.Round;
                    arc2.EndCap = LineCap.Round;
                    g.DrawArc(arc2, ring, _angle + 150f, 42f);
                }

                // 标题
                Rectangle tr = new Rectangle(x + S(24), y + S(108), cardW - S(48), S(36));
                TextRenderer.DrawText(g, "正在重启 KK Go 服务", _titleFont, tr, Aurora.Text,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);

                // 实时阶段
                string status = string.IsNullOrEmpty(Status) ? "正在重启服务…" : Status;
                Rectangle sr = new Rectangle(x + S(34), y + S(148), cardW - S(68), S(58));
                TextRenderer.DrawText(g, status, _statusFont, sr, Aurora.SubText,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.Top | TextFormatFlags.WordBreak | TextFormatFlags.TextBoxControl | TextFormatFlags.NoPadding);

                // 已等待时间（本地计时，每秒跳动，用户能确认程序没卡死）
                int sec = Math.Max(0, (int)(DateTime.Now - _shownAt).TotalSeconds);
                Rectangle er = new Rectangle(x + S(24), y + S(212), cardW - S(48), S(24));
                TextRenderer.DrawText(g, "已等待 " + sec + " 秒 · 服务就绪后自动进入界面", _elapsedFont, er, Aurora.Muted,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);

                // 底部提示
                Rectangle hr = new Rectangle(x + S(24), y + cardH - S(44), cardW - S(48), S(28));
                TextRenderer.DrawText(g, "首次加载插件可能需要 1–3 分钟，请保持窗口打开，无需任何操作", _hintFont, hr, Aurora.Muted,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding);
            }
        }

        sealed class MainForm : Form
        {
            readonly Control _webHost;
            readonly Panel _webHostPanel;
            readonly Label _banner;
            readonly System.Windows.Forms.Timer _bannerTimer;
            readonly AuroraToolbar _toolbar;
            readonly RestartOverlay _overlay;
            Type _webViewType;
            Control _webCtl;
            CoreWebView2 _core;
            bool _ready;
            int _pad = 4;

            internal MainForm(string url, string title, Icon icon)
            {
                Name = "DshWindow";
                Text = "KK Go";
                Icon = icon;
                // 关键：本窗体所有尺寸（窗体宽高、工具条、内边距、按钮）已经按系统 DPI 手动缩放，
                // 必须关闭 WinForms 的自动 Font/DPI 二次缩放，否则在 125%/150% 缩放的笔记本上
                // 窗体与工具条会被放大两次：窗口超出屏幕、右侧「设置/健康/最小化/关闭」全部被挤出可见区。
                AutoScaleMode = System.Windows.Forms.AutoScaleMode.None;
                FormBorderStyle = FormBorderStyle.None;
                float dpiScale = 1f;
                try { using (var g = Graphics.FromHwnd(IntPtr.Zero)) dpiScale = Math.Max(1f, Math.Min(2.25f, g.DpiX / 96f)); } catch { }
                int pad = (int)Math.Round(4 * dpiScale);
                _pad = pad;
                Padding = new Padding(pad, pad, pad, pad);
                BackColor = ShellBg;
                Rectangle wa = Screen.FromPoint(Cursor.Position).WorkingArea;
                // 计算最终窗口尺寸并把窗口钳制在所在屏幕的工作区内（不超出任务栏/屏幕边缘）
                int winW = Math.Max(Math.Min((int)Math.Round(960 * dpiScale), wa.Width), Math.Min((int)Math.Round(1380 * dpiScale), wa.Width - 40));
                int winH = Math.Max(Math.Min((int)Math.Round(640 * dpiScale), wa.Height), Math.Min((int)Math.Round(880 * dpiScale), wa.Height - 40));
                Width = Math.Min(winW, wa.Width);
                Height = Math.Min(winH, wa.Height);
                StartPosition = FormStartPosition.Manual;
                Location = new Point(wa.Left + Math.Max(0, (wa.Width - Width) / 2), wa.Top + Math.Max(0, (wa.Height - Height) / 2));
                MinimumSize = new Size(Math.Min((int)Math.Round(980 * dpiScale), Math.Max(320, wa.Width - 40)), Math.Min((int)Math.Round(660 * dpiScale), Math.Max(240, wa.Height - 40)));
                MaximizedBounds = wa;
                DoubleBuffered = true;

                _toolbar = new AuroraToolbar();
                _toolbar.Dock = DockStyle.None; // 由 MainForm.LayoutContent 统一精确排版，避免 Dock 与遮挡层互相打架
                _toolbar.AppIcon = icon;
                _toolbar.Online = _serviceOnline;
                _toolbar.StatusText = _serviceText;
                _toolbar.RefreshClicked = delegate { RefreshFromUrl(true); };
                _toolbar.RestartClicked = delegate { if (RestartHandler != null) RestartHandler(); };
                _toolbar.UpdateCenterClicked = delegate { if (OpenUpdateCenterHandler != null) OpenUpdateCenterHandler(); };
                _toolbar.LibraryClicked = delegate { if (ProjectLibraryHandler != null) ProjectLibraryHandler(); };
                _toolbar.HealthClicked = delegate { if (HealthCenterHandler != null) HealthCenterHandler(); };
                _toolbar.SettingsClicked = delegate { OpenNativeSettings(); };
                _toolbar.MinimizeClicked = delegate { WindowState = FormWindowState.Minimized; };
                _toolbar.MaximizeClicked = delegate { ToggleMaximize(); };
                _toolbar.CloseClicked = delegate { Close(); };

                _banner = new Label();
                _banner.Dock = DockStyle.None;
                _banner.Height = 0;
                _banner.Visible = false;
                _banner.BackColor = Aurora.SoftBlue;
                _banner.ForeColor = Aurora.AccentDeep;
                _banner.Font = Aurora.FontBold;
                _banner.TextAlign = ContentAlignment.MiddleLeft;
                _banner.Padding = new Padding(18, 0, 0, 0);
                _bannerTimer = new System.Windows.Forms.Timer();
                _bannerTimer.Interval = 5000;
                _bannerTimer.Tick += delegate { _bannerTimer.Stop(); _banner.Visible = false; LayoutContent(); };

                _webHostPanel = new Panel();
                _webHostPanel.Dock = DockStyle.None;
                _webHostPanel.BackColor = ShellBg;

                _overlay = new RestartOverlay();
                _overlay.Dock = DockStyle.Fill;
                _overlay.Visible = false;
                _webHostPanel.Controls.Add(_overlay);

                Controls.Add(_webHostPanel);
                Controls.Add(_banner);
                Controls.Add(_toolbar);
                _toolbar.BringToFront();
                _webHost = _webHostPanel;
                LayoutContent();

                _lastUrl = url;
                try { Program.Log("[mainform] W=" + Width + " H=" + Height + " Bounds=" + Bounds + " Dpi=" + DeviceDpi + " AutoScale=" + AutoScaleMode + " screen=" + wa); } catch { }
                Load += delegate { LayoutContent(); InitializeWebView(); };
            }

            protected override void OnHandleCreated(EventArgs e)
            {
                base.OnHandleCreated(e);
                Aurora.ApplyHyperChrome(Handle);
                try
                {
                    // 关闭系统原生标题栏的边框与阴影叠加（无边框自绘标题栏）
                    MaximizedBounds = Screen.FromHandle(Handle).WorkingArea;
                }
                catch { }
            }

            protected override void OnResize(EventArgs e)
            {
                base.OnResize(e);
                try { Padding = WindowState == FormWindowState.Maximized ? new Padding(0) : new Padding(_pad, _pad, _pad, _pad); } catch { }
                LayoutContent();
                if (_toolbar != null)
                {
                    _toolbar.IsMaximized = WindowState == FormWindowState.Maximized;
                    _toolbar.Invalidate();
                }
            }

            // 手动精确排版（工具条 → 横幅 → 内容区）。不再依赖 WinForms Dock 的 z-order 顺序：
            // 实测在 125% DPI + 无边框窗体里，覆盖层显示/隐藏会触发 Dock 重新布局，
            // 把整套子控件“停车”到 (25600+ , 25600+) 的屏外坐标，表现为重启完成后整个窗口空白。
            bool _inLayoutContent;
            internal void LayoutContent()
            {
                if (_inLayoutContent || IsDisposed || _toolbar == null || _webHostPanel == null) return;
                _inLayoutContent = true;
                try
                {
                    int pad = WindowState == FormWindowState.Maximized ? 0 : _pad;
                    int x = pad, y = pad;
                    int w = Math.Max(0, ClientSize.Width - pad * 2);
                    int h = Math.Max(0, ClientSize.Height - pad * 2);
                    int toolbarH = 65;
                    _toolbar.Bounds = new Rectangle(x, y, w, toolbarH);
                    y += toolbarH;
                    if (_banner.Visible)
                    {
                        int bh = _banner.Height > 0 ? _banner.Height : 32;
                        _banner.Bounds = new Rectangle(x, y, w, bh);
                        y += bh;
                    }
                    else
                    {
                        _banner.Bounds = new Rectangle(x, y, w, 0);
                    }
                    _webHostPanel.Bounds = new Rectangle(x, y, w, Math.Max(0, pad + h - y));
                }
                finally { _inLayoutContent = false; }
            }

            void ToggleMaximize()
            {
                if (WindowState == FormWindowState.Maximized)
                {
                    WindowState = FormWindowState.Normal;
                }
                else
                {
                    try { MaximizedBounds = Screen.FromHandle(Handle).WorkingArea; } catch { }
                    WindowState = FormWindowState.Maximized;
                }
                _toolbar.IsMaximized = WindowState == FormWindowState.Maximized;
                _toolbar.Invalidate();
            }

            protected override void WndProc(ref Message m)
            {
                const int WM_NCHITTEST = 0x0084;
                if (m.Msg == WM_NCHITTEST && WindowState == FormWindowState.Normal)
                {
                    base.WndProc(ref m);
                    if ((int)m.Result == 1)
                    {
                        long lp = m.LParam.ToInt64();
                        int sx = (short)(lp & 0xFFFF);
                        int sy = (short)((lp >> 16) & 0xFFFF);
                        Point p = PointToClient(new Point(sx, sy));
                        int b = 5;
                        bool left = p.X < b, right = p.X >= ClientSize.Width - b;
                        bool top = p.Y < b, bottom = p.Y >= ClientSize.Height - b;
                        if (left && top) m.Result = (IntPtr)13;
                        else if (right && top) m.Result = (IntPtr)14;
                        else if (left && bottom) m.Result = (IntPtr)16;
                        else if (right && bottom) m.Result = (IntPtr)17;
                        else if (left) m.Result = (IntPtr)10;
                        else if (right) m.Result = (IntPtr)11;
                        else if (top) m.Result = (IntPtr)12;
                        else if (bottom) m.Result = (IntPtr)15;
                    }
                    return;
                }
                base.WndProc(ref m);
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
                            bool completed = task.Wait(30000);
                            if (!completed) throw new TimeoutException("WebView2 初始化超时（30 秒）");
                            if (task.IsFaulted) throw task.Exception.GetBaseException();
                            if (IsDisposed) return;
                            Action navigate = delegate
                            {
                                if (IsDisposed) return;
                                _ready = true;
                                SetupBridge(ctl);
                                if (_restartingLock) ShowRestartOverlay("正在启动本地服务…");
                                else NavigateCore(_lastUrl);
                            };
                            if (ctl.InvokeRequired) ctl.BeginInvoke(navigate);
                            else navigate();
                        }
                        catch (Exception ex)
                        {
                            Exception root = ex is AggregateException && ex.InnerException != null ? ex.InnerException : ex;
                            Program.Log("WebView2 初始化/导航失败，回退默认浏览器: " + root.Message);
                            try
                            {
                                if (!IsDisposed)
                                    BeginInvoke(new Action(delegate
                                    {
                                        try { _ready = false; _webCtl = null; } catch { }
                                    }));
                            }
                            catch { }
                            try { FallbackToBrowser(_lastUrl); } catch { }
                        }
                    });
                }
                catch (Exception ex)
                {
                    Program.Log("WebView2 初始化失败，回退浏览器: " + ex.Message);
                    try { FallbackToBrowser(_lastUrl); } catch { }
                }
            }

            // ============================================================
            // WebView2 核心引用（原生界面：仅用于工具栏「设置」调用页面内脚本）
            // ============================================================
            static readonly JavaScriptSerializer BridgeJson = new JavaScriptSerializer { MaxJsonLength = 16 * 1024 * 1024 };

            void SetupBridge(Control ctl)
            {
                try
                {
                    var prop = ctl.GetType().GetProperty("CoreWebView2");
                    var coreObj = prop != null ? prop.GetValue(ctl, null) : null;
                    _core = coreObj as CoreWebView2;
                    if (_core == null)
                    {
                        Program.Log("WebView2 Core 对象不可用");
                        return;
                    }
                    try { _core.Settings.IsStatusBarEnabled = false; } catch { }
                }
                catch (Exception ex) { Program.Log("SetupBridge 失败: " + ex.Message); }
            }

            void OnWebMessageReceived(object sender, CoreWebView2WebMessageReceivedEventArgs e)
            {
                string raw = null;
                try { raw = e.TryGetWebMessageAsString(); } catch { }
                if (string.IsNullOrEmpty(raw)) return;
                Dictionary<string, object> msg;
                try { msg = BridgeJson.Deserialize<Dictionary<string, object>>(raw); }
                catch { return; }
                if (msg == null) return;
                object id = null; msg.TryGetValue("id", out id);
                string method = StrOf(msg, "method");
                Dictionary<string, object> prm = null;
                object po; if (msg.TryGetValue("params", out po)) prm = po as Dictionary<string, object>;
                if (prm == null) prm = new Dictionary<string, object>();

                try
                {
                    if (method == "pickWorkspace") { ReplyBridge(id, HandlePickWorkspace()); return; }
                    if (method == "setWorkspace")
                    {
                        string p = StrOf(prm, "path");
                        if (string.IsNullOrEmpty(p)) { _workspace = ""; SaveWorkspace(""); ReplyBridge(id, new Dictionary<string, object> { { "ok", true }, { "path", "" } }); return; }
                        if (Directory.Exists(p)) { _workspace = p; SaveWorkspace(p); ReplyBridge(id, new Dictionary<string, object> { { "ok", true }, { "path", p } }); }
                        else ReplyBridge(id, Fail("工作区目录不存在：" + p));
                        return;
                    }
                    if (method == "oauthStart") { StartOAuth(StrOf(prm, "authUrl"), IntOf(prm, "port", 53682)); ReplyBridge(id, Ok()); return; }
                    if (method == "oauthCancel") { CancelOAuth(); ReplyBridge(id, Ok()); return; }
                    if (method == "oauthPoll") { ReplyBridge(id, HandleOAuthPoll()); return; }
                    if (method == "info") { ReplyBridge(id, HandleInfo()); return; }
                    if (method == "openExternal") { string u = StrOf(prm, "url"); if (u.StartsWith("https://") || u.StartsWith("http://")) { try { Process.Start(u); } catch { } } ReplyBridge(id, Ok()); return; }
                    if (method == "dshInfo") { ReplyBridge(id, HandleDshInfo()); return; }
                    if (method == "dshShare") { ReplyBridge(id, HandleDshShare()); return; }
                }
                catch (Exception ex) { ReplyBridgeError(id, ex.Message); return; }

                Task.Run((Action)delegate
                {
                    try
                    {
                        Dictionary<string, object> result = null;
                        if (method == "listDir") result = HandleListDir(StrOf(prm, "path"));
                        else if (method == "readFile") result = HandleReadFile(StrOf(prm, "path"));
                        else if (method == "writeFile") result = HandleWriteFile(StrOf(prm, "path"), StrOf(prm, "content"));
                        // 安全收紧：原生桥即使未来接线，也绝不允许网页侧发起任意本机命令或 SSRF 请求
                        else if (method == "runShell") result = Fail("桌面端已禁用网页桥的 runShell 能力");
                        else if (method == "http") result = Fail("桌面端已禁用网页桥的 http 能力");
                        else result = Fail("未知桥接方法: " + method);
                        ReplyBridge(id, result);
                    }
                    catch (Exception ex) { ReplyBridgeError(id, ex.Message); }
                });
            }

            static Dictionary<string, object> Ok() { return new Dictionary<string, object> { { "ok", true } }; }
            static Dictionary<string, object> Fail(string err) { return new Dictionary<string, object> { { "ok", false }, { "error", err ?? "unknown" } }; }
            static string StrOf(Dictionary<string, object> d, string k)
            {
                object v; if (d != null && d.TryGetValue(k, out v) && v != null) return Convert.ToString(v); return "";
            }
            static int IntOf(Dictionary<string, object> d, string k, int def)
            {
                object v; if (d != null && d.TryGetValue(k, out v) && v != null) { try { return Convert.ToInt32(v); } catch { } } return def;
            }

            void ReplyBridge(object id, Dictionary<string, object> result)
            {
                var env = new Dictionary<string, object> { { "id", id }, { "ok", true }, { "result", result } };
                string json = BridgeJson.Serialize(env);
                PostBridgeJson(json);
            }

            void ReplyBridgeError(object id, string error)
            {
                var env = new Dictionary<string, object> { { "id", id }, { "ok", false }, { "error", error ?? "error" } };
                PostBridgeJson(BridgeJson.Serialize(env));
            }

            void PostBridgeJson(string json)
            {
                try
                {
                    if (IsDisposed) return;
                    if (InvokeRequired) { BeginInvoke(new Action(delegate { PostBridgeJson(json); })); return; }
                    if (_core != null) _core.PostWebMessageAsJson(json);
                }
                catch { }
            }

            Dictionary<string, object> HandlePickWorkspace()
            {
                using (var dlg = new FolderBrowserDialog())
                {
                    dlg.Description = "选择工作区文件夹（Agent 只能在此目录内读写与执行命令）";
                    dlg.ShowNewFolderButton = true;
                    try { if (!string.IsNullOrEmpty(_workspace)) dlg.SelectedPath = _workspace; } catch { }
                    if (dlg.ShowDialog(this) == DialogResult.OK)
                    {
                        _workspace = dlg.SelectedPath;
                        SaveWorkspace(_workspace);
                        return new Dictionary<string, object> { { "ok", true }, { "path", _workspace } };
                    }
                }
                return new Dictionary<string, object> { { "ok", true }, { "path", _workspace }, { "cancelled", true } };
            }

            Dictionary<string, object> HandleInfo()
            {
                return new Dictionary<string, object>
                {
                    { "ok", true }, { "version", Program.AppVersion }, { "appDir", Program.AppDir },
                    { "dataDir", Program.DataDir }, { "workspace", _workspace ?? "" },
                    { "platform", "desktop" }, { "bridge", true }
                };
            }

            static string FindDshProfileDir()
            {
                try
                {
                    string def = Path.Combine(Program.DataDir, "profiles", "web");
                    if (File.Exists(Path.Combine(def, "package.json")) || File.Exists(Path.Combine(def, ".env"))) return def;
                    string root = Path.Combine(Program.DataDir, "profiles");
                    if (Directory.Exists(root))
                    {
                        foreach (var sub in Directory.GetDirectories(root))
                        {
                            if (File.Exists(Path.Combine(sub, "package.json")) || File.Exists(Path.Combine(sub, ".env"))) return sub;
                        }
                    }
                    return def;
                }
                catch { return Path.Combine(Program.DataDir, "profiles", "web"); }
            }

            static Dictionary<string, string> ReadEnvMap(string path)
            {
                var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                try
                {
                    if (!File.Exists(path)) return map;
                    foreach (string raw in File.ReadAllLines(path, Encoding.UTF8))
                    {
                        string line = raw.Trim();
                        if (line.Length == 0 || line.StartsWith("#")) continue;
                        int eq = line.IndexOf('=');
                        if (eq <= 0) continue;
                        string k = line.Substring(0, eq).Trim();
                        string v = line.Substring(eq + 1).Trim();
                        if (v.Length >= 2 && ((v[0] == '"' && v[v.Length - 1] == '"') || (v[0] == '\'' && v[v.Length - 1] == '\'')))
                            v = v.Substring(1, v.Length - 2);
                        map[k] = v;
                    }
                }
                catch { }
                return map;
            }

            static Dictionary<string, object> BuildGatewayInfo(Dictionary<string, string> env)
            {
                string keys = "", host = "127.0.0.1", port = "8787";
                env.TryGetValue("GATEWAY_API_KEYS", out keys);
                string firstKey = "";
                if (!string.IsNullOrEmpty(keys)) firstKey = keys.Split(',')[0].Trim();
                env.TryGetValue("GATEWAY_HOST", out host);
                env.TryGetValue("GATEWAY_PORT", out port);
                if (string.IsNullOrEmpty(host) || host == "0.0.0.0" || host == "::" || host == "localhost") host = "127.0.0.1";
                int pnum; if (!int.TryParse(port, out pnum) || pnum <= 0) pnum = 8787;
                return new Dictionary<string, object>
                {
                    { "found", !string.IsNullOrEmpty(firstKey) },
                    { "url", "http://" + host + ":" + pnum + "/v1" },
                    { "host", host }, { "port", pnum }, { "key", firstKey }
                };
            }

            Dictionary<string, object> HandleDshShare()
            {
                string profile = FindDshProfileDir();
                var pluginNames = new List<string>();
                var details = new List<Dictionary<string, object>>();
                string profilePkg = Path.Combine(profile, "package.json");
                try
                {
                    if (File.Exists(profilePkg))
                    {
                        var root = BridgeJson.Deserialize<Dictionary<string, object>>(File.ReadAllText(profilePkg, Encoding.UTF8));
                        object depsObj; if (root != null && root.TryGetValue("dependencies", out depsObj))
                        {
                            var deps = depsObj as Dictionary<string, object>;
                            if (deps != null)
                            {
                                foreach (var k in deps.Keys)
                                {
                                    pluginNames.Add(k);
                                    string ver = "", desc = "", author = "";
                                    try
                                    {
                                        string pkgJson = Path.Combine(profile, "node_modules", k.Replace("/", "\\"), "package.json");
                                        if (File.Exists(pkgJson))
                                        {
                                            var meta = BridgeJson.Deserialize<Dictionary<string, object>>(File.ReadAllText(pkgJson, Encoding.UTF8));
                                            object v; if (meta != null && meta.TryGetValue("version", out v) && v != null) ver = Convert.ToString(v);
                                            object d; if (meta != null && meta.TryGetValue("description", out d) && d != null) desc = Convert.ToString(d);
                                            object a; if (meta != null && meta.TryGetValue("author", out a) && a != null)
                                            {
                                                var am = a as Dictionary<string, object>;
                                                author = am != null && am.ContainsKey("name") ? Convert.ToString(am["name"]) : Convert.ToString(a);
                                            }
                                        }
                                    }
                                    catch { }
                                    bool own = k.IndexOf("schvinkk", StringComparison.OrdinalIgnoreCase) >= 0 || k.IndexOf("lingxi-tabbit", StringComparison.OrdinalIgnoreCase) >= 0;
                                    bool modelPlugin = false;
                                    string[] modelProv = { "dsh-tokenbank", "dsh-lingxi-tabbit-models", "dsh-xdpool", "dsh-nvidia-models-panel", "dsh-our-free-model", "dsh-connect-workbuddy", "dsh-tabbit", "dsh-vision-router" };
                                    foreach (string mp in modelProv) if (string.Equals(k, mp, StringComparison.OrdinalIgnoreCase) || k.EndsWith("/" + mp, StringComparison.OrdinalIgnoreCase)) modelPlugin = true;
                                    details.Add(new Dictionary<string, object>
                                    {
                                        { "name", k }, { "version", ver }, { "description", desc }, { "author", author },
                                        { "own", own }, { "modelPlugin", modelPlugin }
                                    });
                                }
                            }
                        }
                    }
                }
                catch { }
                var env = ReadEnvMap(Path.Combine(profile, ".env"));
                var gateway = BuildGatewayInfo(env);
                string nativeUrl = _lastUrl ?? "";
                try { if (UrlProvider != null) { string u = UrlProvider(); if (!string.IsNullOrEmpty(u)) { nativeUrl = u; _lastUrl = u; } } } catch { }
                if (string.IsNullOrEmpty(nativeUrl)) nativeUrl = "http://127.0.0.1:18632/";
                return new Dictionary<string, object>
                {
                    { "ok", true }, { "profileDir", profile }, { "plugins", details }, { "pluginNames", pluginNames },
                    { "gateway", gateway }, { "nativeUrl", nativeUrl }
                };
            }

            Dictionary<string, object> HandleDshInfo()
            {
                var share = HandleDshShare();
                var names = share.ContainsKey("pluginNames") ? share["pluginNames"] : new List<string>();
                return new Dictionary<string, object>
                {
                    { "ok", true }, { "plugins", names }, { "profileDir", share.ContainsKey("profileDir") ? share["profileDir"] : "" },
                    { "gateway", share.ContainsKey("gateway") ? share["gateway"] : null }, { "nativeUrl", share.ContainsKey("nativeUrl") ? share["nativeUrl"] : "" }
                };
            }

            static string EnsureInsideWorkspace(string rel)
            {
                if (string.IsNullOrEmpty(_workspace)) throw new Exception("还没有选择工作区，请先点击左上角工作区按钮选择文件夹");
                string root = Path.GetFullPath(_workspace).TrimEnd('\\');
                string full = string.IsNullOrEmpty(rel) ? root : (Path.IsPathRooted(rel) ? Path.GetFullPath(rel) : Path.GetFullPath(Path.Combine(root, rel)));
                if (!(string.Equals(full, root, StringComparison.OrdinalIgnoreCase) || full.StartsWith(root + "\\", StringComparison.OrdinalIgnoreCase)))
                    throw new Exception("路径超出当前工作区范围: " + rel);
                return full;
            }

            Dictionary<string, object> HandleListDir(string rel)
            {
                string dir = EnsureInsideWorkspace(rel);
                if (!Directory.Exists(dir)) throw new Exception("目录不存在: " + rel);
                var entries = new List<Dictionary<string, object>>();
                var di = new DirectoryInfo(dir);
                var items = new List<FileSystemInfo>();
                items.AddRange(di.GetDirectories());
                items.AddRange(di.GetFiles());
                items.Sort(delegate (FileSystemInfo a, FileSystemInfo b)
                {
                    int ad = (a is DirectoryInfo) ? 0 : 1, bd = (b is DirectoryInfo) ? 0 : 1;
                    if (ad != bd) return ad - bd;
                    return string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase);
                });
                int count = 0;
                foreach (var it in items)
                {
                    if (count++ >= 400) break;
                    var f = it as FileInfo;
                    entries.Add(new Dictionary<string, object>
                    {
                        { "name", it.Name }, { "isDir", it is DirectoryInfo },
                        { "size", f != null ? f.Length : 0 },
                        { "mtime", it.LastWriteTime.ToString("yyyy-MM-dd HH:mm") }
                    });
                }
                return new Dictionary<string, object> { { "ok", true }, { "root", _workspace }, { "path", rel ?? "" }, { "entries", entries } };
            }

            Dictionary<string, object> HandleReadFile(string rel)
            {
                string full = EnsureInsideWorkspace(rel);
                if (!File.Exists(full)) throw new Exception("文件不存在: " + rel);
                var fi = new FileInfo(full);
                if (fi.Length > 2000000) throw new Exception("文件过大（>2MB），请用终端查看");
                string text = File.ReadAllText(full, Encoding.UTF8);
                bool truncated = text.Length > 400000;
                if (truncated) text = text.Substring(0, 400000);
                return new Dictionary<string, object> { { "ok", true }, { "content", text }, { "truncated", truncated }, { "size", fi.Length } };
            }

            Dictionary<string, object> HandleWriteFile(string rel, string content)
            {
                string full = EnsureInsideWorkspace(rel);
                string parent = Path.GetDirectoryName(full);
                if (!string.IsNullOrEmpty(parent)) Directory.CreateDirectory(parent);
                File.WriteAllText(full, content ?? "", new UTF8Encoding(false));
                return new Dictionary<string, object> { { "ok", true }, { "path", rel }, { "bytes", Encoding.UTF8.GetByteCount(content ?? "") } };
            }

            Dictionary<string, object> HandleRunShell(string command, string cwdRel)
            {
                if (string.IsNullOrEmpty(command)) return Fail("命令为空");
                string cwd = EnsureInsideWorkspace(cwdRel);
                if (!Directory.Exists(cwd)) cwd = Path.GetFullPath(_workspace);
                var psi = new ProcessStartInfo
                {
                    FileName = "cmd.exe",
                    Arguments = "/d /s /c \"chcp 65001>nul & " + command + "\"",
                    WorkingDirectory = cwd,
                    UseShellExecute = false,
                    CreateNoWindow = true,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true
                };
                var p = Process.Start(psi);
                var outMs = new MemoryStream(); var errMs = new MemoryStream();
                var tOut = p.StandardOutput.BaseStream.CopyToAsync(outMs);
                var tErr = p.StandardError.BaseStream.CopyToAsync(errMs);
                bool exited = p.WaitForExit(90000);
                if (!exited) { try { p.Kill(); } catch { } }
                string stdout = "", stderr = "";
                try { tOut.Wait(2000); stdout = DecodeConsoleBytes(outMs.ToArray()); } catch { }
                try { tErr.Wait(2000); stderr = DecodeConsoleBytes(errMs.ToArray()); } catch { }
                string output = (stdout + (string.IsNullOrEmpty(stderr) ? "" : "\n[stderr]\n" + stderr)).Trim();
                bool truncated = output.Length > 40000;
                if (truncated) output = output.Substring(0, 40000) + "\n…（输出过长已截断）";
                return new Dictionary<string, object> { { "ok", true }, { "exitCode", exited ? p.ExitCode : -1 }, { "output", output }, { "truncated", truncated }, { "cwd", cwd } };
            }

            static string DecodeConsoleBytes(byte[] b)
            {
                if (b == null || b.Length == 0) return "";
                try { return new UTF8Encoding(false, true).GetString(b).TrimStart('\uFEFF'); } catch { }
                try { return Encoding.GetEncoding(936).GetString(b); } catch { }
                return Encoding.UTF8.GetString(b);
            }

            Dictionary<string, object> HandleHttp(Dictionary<string, object> prm)
            {
                string method = StrOf(prm, "method").ToUpperInvariant();
                if (string.IsNullOrEmpty(method)) method = "GET";
                string url = StrOf(prm, "url");
                if (!(url.StartsWith("http://") || url.StartsWith("https://"))) throw new Exception("只允许 http/https 地址");
                int timeoutSec = IntOf(prm, "timeoutSec", 90);
                if (timeoutSec < 5) timeoutSec = 5;
                if (timeoutSec > 600) timeoutSec = 600;
                if (method == "GET" && prm.ContainsKey("query") && prm["query"] is Dictionary<string, object>)
                {
                    var q = new List<string>();
                    foreach (var kv in (Dictionary<string, object>)prm["query"])
                        q.Add(Uri.EscapeDataString(kv.Key) + "=" + Uri.EscapeDataString(Convert.ToString(kv.Value)));
                    if (q.Count > 0) url += (url.Contains("?") ? "&" : "?") + string.Join("&", q.ToArray());
                }
                try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12 | (SecurityProtocolType)12288; } catch { }
                var req = (HttpWebRequest)WebRequest.Create(url);
                req.Method = method;
                req.Timeout = timeoutSec * 1000;
                req.ReadWriteTimeout = timeoutSec * 1000;
                req.AllowAutoRedirect = true;
                req.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
                object hObj; Dictionary<string, object> headers = null;
                if (prm.TryGetValue("headers", out hObj)) headers = hObj as Dictionary<string, object>;
                if (headers != null)
                {
                    foreach (var kv in headers)
                    {
                        string v = Convert.ToString(kv.Value); if (v == null) continue;
                        string k = kv.Key;
                        if (string.Equals(k, "Content-Type", StringComparison.OrdinalIgnoreCase)) req.ContentType = v;
                        else if (string.Equals(k, "Accept", StringComparison.OrdinalIgnoreCase)) req.Accept = v;
                        else if (string.Equals(k, "User-Agent", StringComparison.OrdinalIgnoreCase)) req.UserAgent = v;
                        else if (string.Equals(k, "Referer", StringComparison.OrdinalIgnoreCase) || string.Equals(k, "Origin", StringComparison.OrdinalIgnoreCase)) continue;
                        else { try { req.Headers[k] = v; } catch { } }
                    }
                }
                string body = StrOf(prm, "body");
                if (!string.IsNullOrEmpty(body) && method != "GET" && method != "HEAD")
                {
                    byte[] bytes = Encoding.UTF8.GetBytes(body);
                    req.ContentLength = bytes.Length;
                    using (var s = req.GetRequestStream()) s.Write(bytes, 0, bytes.Length);
                }
                HttpWebResponse resp = null;
                try { resp = (HttpWebResponse)req.GetResponse(); }
                catch (WebException we) { resp = we.Response as HttpWebResponse; if (resp == null) throw new Exception(we.Message); }
                string respBody = "";
                int status = 0;
                var rh = new Dictionary<string, object>();
                // 必须先读状态码与响应头，再释放 HttpWebResponse；否则读取已释放对象直接抛
                // ObjectDisposedException（v3.5/v3.6 的 HTTP 桥接真实请求全部失败的根因）。
                try
                {
                    status = (int)resp.StatusCode;
                    foreach (string key in resp.Headers.AllKeys) rh[key] = resp.Headers[key];
                    using (var rs = resp.GetResponseStream())
                    using (var sr = new StreamReader(rs, Encoding.UTF8))
                        respBody = sr.ReadToEnd();
                }
                finally { try { resp.Close(); } catch { } }
                bool bodyTruncated = respBody.Length > 6000000;
                if (bodyTruncated) respBody = respBody.Substring(0, 6000000);
                return new Dictionary<string, object> { { "ok", true }, { "status", status }, { "headers", rh }, { "body", respBody }, { "truncated", bodyTruncated } };
            }

            static void StartOAuth(string authUrl, int port)
            {
                CancelOAuth();
                lock (_oauthLock) { _oauthResult = ""; }
                var listener = new TcpListener(IPAddress.Loopback, port);
                listener.Start();
                _oauthListener = listener;
                try { Process.Start(authUrl); } catch { }
                Task.Run((Action)delegate
                {
                    try
                    {
                        var deadline = DateTime.UtcNow.AddMinutes(5);
                        while (DateTime.UtcNow < deadline)
                        {
                            if (!listener.Pending()) { Thread.Sleep(60); continue; }
                            using (var client = listener.AcceptTcpClient())
                            {
                                client.ReceiveTimeout = 3000;
                                var stream = client.GetStream();
                                var buf = new byte[8192];
                                int n = 0;
                                try { n = stream.Read(buf, 0, buf.Length); } catch { }
                                string req = Encoding.ASCII.GetString(buf, 0, n);
                                string firstLine = req.Split('\n')[0].Trim();
                                string path = "/";
                                var parts = firstLine.Split(' ');
                                if (parts.Length > 1) path = parts[1];
                                string body = "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>KK Go 授权完成</title><style>body{font-family:system-ui,-apple-system,'Microsoft YaHei',sans-serif;background:#EEF2F7;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0}.c{background:#fff;padding:32px 40px;border-radius:20px;box-shadow:0 12px 40px rgba(15,23,42,.12);text-align:center}h1{font-size:20px;margin:0 0 8px;color:#1d2129}p{color:#64748b;margin:0}</style></head><body><div class='c'><h1>KK Go 授权完成</h1><p>可以关闭此页面并返回 KK Go 融合工作台。</p></div></body></html>";
                                byte[] rb = Encoding.UTF8.GetBytes(body);
                                byte[] head = Encoding.ASCII.GetBytes("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + rb.Length + "\r\nConnection: close\r\n\r\n");
                                try { stream.Write(head, 0, head.Length); stream.Write(rb, 0, rb.Length); } catch { }
                                lock (_oauthLock) { _oauthResult = path; }
                                return;
                            }
                        }
                        lock (_oauthLock) { _oauthResult = "ERROR:timeout"; }
                    }
                    catch (Exception ex)
                    {
                        lock (_oauthLock) { if (string.IsNullOrEmpty(_oauthResult)) _oauthResult = "ERROR:" + ex.Message; }
                    }
                });
            }

            static void CancelOAuth()
            {
                try { if (_oauthListener != null) _oauthListener.Stop(); } catch { }
                _oauthListener = null;
            }

            static Dictionary<string, object> HandleOAuthPoll()
            {
                string r;
                lock (_oauthLock) { r = _oauthResult; }
                if (string.IsNullOrEmpty(r)) return new Dictionary<string, object> { { "ok", true }, { "status", "pending" } };
                if (r.StartsWith("ERROR:")) return new Dictionary<string, object> { { "ok", false }, { "status", "error" }, { "error", r.Substring(6) } };
                return new Dictionary<string, object> { { "ok", true }, { "status", "done" }, { "callbackPath", r } };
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

                    string extraArgs = "--allow-running-insecure-content --disable-features=BlockInsecurePrivateNetworkRequests,PrivateNetworkAccessSendPreflights";
                    string dbgPort = Environment.GetEnvironmentVariable("KKGO_WEBVIEW2_DEBUG_PORT");
                    if (!string.IsNullOrEmpty(dbgPort)) extraArgs += " --remote-debugging-port=" + dbgPort + " --remote-allow-origins=*";
                    CoreWebView2EnvironmentOptions envOpts = new CoreWebView2EnvironmentOptions(extraArgs, null, null, false, null);
                    var created = (System.Threading.Tasks.Task)create.Invoke(null, new object[] { null, dir, envOpts });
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
                if (_restartingLock)
                {
                    // 重启期间旧 token 已失效，直接 Reload 只会看到 Edge 错误页（用户以为卡死）——这里改为保持进度过渡层
                    if (userInitiated) ShowBanner("服务正在重启，完成后会自动进入界面…", 3000);
                    return;
                }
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

            internal void ShowRestartOverlay(string status)
            {
                if (IsDisposed) return;
                if (_overlay != null)
                {
                    _overlay.Status = string.IsNullOrEmpty(status) ? "正在重启服务…" : status;
                    LayoutContent();
                    _overlay.Bounds = _webHostPanel.ClientRectangle;
                    _overlay.ShowOverlay();
                }
                _toolbar.SetState(false, "服务重启中…");
            }

            internal void UpdateRestartOverlay(string status)
            {
                if (IsDisposed) return;
                if (_overlay != null && !string.IsNullOrEmpty(status)) _overlay.Status = status;
            }

            internal void HideRestartOverlay()
            {
                if (IsDisposed) return;
                if (_overlay != null) _overlay.HideOverlay();
                try
                {
                    // 把 WebView 重新提到最前并恢复内容区排版，杜绝隐藏覆盖层后内容区/工具条跑出可视区域
                    if (_webCtl != null)
                    {
                        _webCtl.Visible = true;
                        _webCtl.BringToFront();
                        _webCtl.Invalidate();
                    }
                    LayoutContent();
                    Invalidate(true);
                    Update();
                    BeginInvoke(new Action(delegate
                    {
                        if (IsDisposed) return;
                        LayoutContent();
                        if (_webCtl != null) _webCtl.Invalidate();
                    }));
                }
                catch { }
            }

            /// <summary>在 WebView2 页面里执行一段脚本（用于打开整合后的设置中心等）。</summary>
            internal void RunWebScript(string js)
            {
                try
                {
                    if (_core == null) { Program.Log("RunWebScript 跳过：WebView2 Core 尚未就绪"); return; }
                    var task = _core.ExecuteScriptAsync(js);
                    Program.Log("RunWebScript: " + js);
                    if (task != null)
                    {
                        task.ContinueWith(delegate (Task<string> t)
                        {
                            if (t.IsFaulted) Program.Log("RunWebScript 失败: " + (t.Exception != null ? t.Exception.Message : "unknown"));
                        });
                    }
                }
                catch (Exception ex) { Program.Log("RunWebScript 异常: " + ex.Message); }
            }

            /// <summary>原生工具栏「设置」：调用品牌插件暴露的 window.__kkgoOpenSettings()，打开原生设置弹层。</summary>
            internal void OpenNativeSettings()
            {
                if (!_ready || _core == null) { ShowBanner("界面正在加载，稍后再打开设置…", 3000); return; }
                RunWebScript("(function(){try{return (window.__kkgoOpenSettings && window.__kkgoOpenSettings()) || 'no-hook';}catch(e){return 'err:'+e.message;}})()");
            }

            internal void ShowBanner(string text, int ms)
            {
                if (IsDisposed) return;
                try
                {
                    _banner.Text = "  " + text;
                    _banner.Height = 32;
                    _banner.Visible = true;
                    LayoutContent();
                    _banner.BringToFront();
                    _banner.Invalidate();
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