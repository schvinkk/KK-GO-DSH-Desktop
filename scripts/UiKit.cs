// KK Go 桌面版 —— 原生界面绘制工具箱（HyperOS × Codex 融合风格 v3.4.0）
// 供 WebView2 窗口顶部工具条、更新中心 / 健康中心窗口、托盘菜单共用：
// 统一浅色 HyperOS 配色、大圆角卡片、胶囊按钮、柔和描边。C# 5 语法（csc 4.0）。
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Text;
using System.Windows.Forms;

namespace DshGo
{
    internal static class Aurora
    {
        // HyperOS 清爽浅色体系：云灰底 + 纯白卡片 + 晴空蓝主色 + 少量状态色
        internal static readonly Color BgDeep = Color.FromArgb(244, 246, 249);
        internal static readonly Color BgPanel = Color.FromArgb(255, 255, 255);
        internal static readonly Color BgPanel2 = Color.FromArgb(247, 249, 252);
        internal static readonly Color BgCard = Color.FromArgb(255, 255, 255);
        internal static readonly Color BgCardHover = Color.FromArgb(242, 247, 255);
        internal static readonly Color SoftBlue = Color.FromArgb(234, 243, 255);
        internal static readonly Color SoftGreen = Color.FromArgb(230, 248, 238);
        internal static readonly Color SoftAmber = Color.FromArgb(255, 245, 224);
        internal static readonly Color SoftRed = Color.FromArgb(255, 235, 233);
        internal static readonly Color Line = Color.FromArgb(231, 234, 240);
        internal static readonly Color LineStrong = Color.FromArgb(214, 219, 228);
        internal static readonly Color Text = Color.FromArgb(29, 33, 41);
        internal static readonly Color SubText = Color.FromArgb(94, 103, 118);
        internal static readonly Color Muted = Color.FromArgb(148, 157, 172);
        internal static readonly Color Accent = Color.FromArgb(52, 130, 255);
        internal static readonly Color AccentHover = Color.FromArgb(31, 111, 235);
        internal static readonly Color AccentDeep = Color.FromArgb(25, 88, 200);
        // 兼容旧字段名（UpdateCenter 等旧代码还在引用）
        internal static readonly Color Indigo = Accent;
        internal static readonly Color IndigoLight = Color.FromArgb(92, 158, 255);
        internal static readonly Color Violet = Color.FromArgb(70, 120, 230);
        internal static readonly Color Cyan = Color.FromArgb(0, 168, 196);
        internal static readonly Color Green = Color.FromArgb(32, 178, 92);
        internal static readonly Color Amber = Color.FromArgb(245, 146, 0);
        internal static readonly Color Red = Color.FromArgb(228, 62, 52);

        internal const string UiFont = "Microsoft YaHei UI";
        internal static readonly Font FontBase = new Font(UiFont, 9.2F);
        internal static readonly Font FontBold = new Font(UiFont, 9.2F, FontStyle.Bold);
        internal static readonly Font FontSmall = new Font(UiFont, 8.4F);
        internal static readonly Font FontTiny = new Font(UiFont, 7.6F);
        internal static readonly Font FontH1 = new Font(UiFont, 14F, FontStyle.Bold);
        internal static readonly Font FontTitle = new Font(UiFont, 17F, FontStyle.Bold);
        internal static readonly Font FontMono = new Font("Consolas", 9F);

        internal static GraphicsPath Round(Rectangle r, int radius)
        {
            var p = new GraphicsPath();
            if (r.Width <= 0 || r.Height <= 0) return p;
            int d = Math.Max(1, Math.Min(radius * 2, Math.Min(r.Width, r.Height)));
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure();
            return p;
        }

        internal static void FillRound(Graphics g, Rectangle r, int radius, Color fill)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            using (var path = Round(r, radius))
            using (var b = new SolidBrush(fill)) g.FillPath(b, path);
        }

        internal static void FillRoundGradient(Graphics g, Rectangle r, int radius, Color c1, Color c2, float angle)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            using (var path = Round(r, radius))
            using (var b = new LinearGradientBrush(new Rectangle(r.X - 1, r.Y - 1, r.Width + 2, r.Height + 2), c1, c2, angle))
                g.FillPath(b, path);
        }

        internal static void DrawRound(Graphics g, Rectangle r, int radius, Color color, float width)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            using (var path = Round(r, radius))
            using (var pen = new Pen(color, width)) g.DrawPath(pen, path);
        }

        internal static void DrawCard(Graphics g, Rectangle r, int radius)
        {
            FillRound(g, r, radius, BgCard);
            DrawRound(g, new Rectangle(r.X, r.Y, Math.Max(1, r.Width - 1), Math.Max(1, r.Height - 1)), radius, Line, 1f);
        }

        internal static void DrawText(Graphics g, string text, Font f, Color color, Rectangle r, StringAlignment h, StringAlignment v)
        {
            using (var b = new SolidBrush(color))
            using (var sf = new StringFormat(StringFormatFlags.NoWrap))
            {
                sf.Alignment = h; sf.LineAlignment = v; sf.Trimming = StringTrimming.EllipsisCharacter;
                g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
                g.DrawString(text ?? string.Empty, f, b, r, sf);
            }
        }

        internal static void DrawWrapped(Graphics g, string text, Font f, Color color, Rectangle r)
        {
            using (var b = new SolidBrush(color))
            using (var sf = new StringFormat())
            {
                sf.Alignment = StringAlignment.Near; sf.LineAlignment = StringAlignment.Near;
                sf.Trimming = StringTrimming.EllipsisWord;
                g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
                g.DrawString(text ?? string.Empty, f, b, r, sf);
            }
        }

        internal static void StyleTextBox(TextBox tb, bool multiline)
        {
            tb.BackColor = BgPanel;
            tb.ForeColor = Text;
            tb.BorderStyle = BorderStyle.FixedSingle;
            tb.Font = FontBase;
        }

        internal static void StyleListBox(ListBox lb)
        {
            lb.BackColor = BgPanel;
            lb.ForeColor = Text;
            lb.BorderStyle = BorderStyle.None;
            lb.Font = FontBase;
            lb.DrawMode = DrawMode.OwnerDrawFixed;
            lb.ItemHeight = 30;
        }

        internal static Icon LoadAppIcon()
        {
            try
            {
                string ico = Path.Combine(Program.AppDir, "whale.ico");
                if (File.Exists(ico)) return new Icon(ico);
            }
            catch { }
            try { return Icon.ExtractAssociatedIcon(Application.ExecutablePath); }
            catch { return SystemIcons.Application; }
        }

        // 清晰的二次元半身品牌徽标（由 scripts/make-icon.py 生成 brand-mark.png）。
        // 直接绘制 256 源图再高质量缩放到目标尺寸，避免 ico 小帧放大产生噪点。
        internal static Bitmap LoadBrandBitmap(int size)
        {
            try
            {
                string p = Path.Combine(Program.AppDir, "brand", "brand-mark.png");
                if (!File.Exists(p))
                {
                    string ico = Path.Combine(Program.AppDir, "whale.ico");
                    if (File.Exists(ico)) return new Icon(ico).ToBitmap();
                    return null;
                }
                using (var src = Image.FromFile(p))
                {
                    var bmp = new Bitmap(size, size);
                    using (var g = Graphics.FromImage(bmp))
                    {
                        g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                        g.SmoothingMode = SmoothingMode.AntiAlias;
                        g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                        g.Clear(Color.Transparent);
                        using (var path = Round(new Rectangle(0, 0, size, size), Math.Max(4, size / 5)))
                        {
                            g.SetClip(path);
                            g.DrawImage(src, new Rectangle(0, 0, size, size));
                        }
                    }
                    return bmp;
                }
            }
            catch { return null; }
        }

        /// <summary>HTTP GET：自动解 gzip、带 UA，返回 UTF-8 文本。失败抛异常由调用方处理。</summary>
        internal static string HttpGet(string url, int timeoutMs, string accept, string bearer)
        {
            // .NET Framework 4.x 默认可能不启用 TLS 1.2，直连 api.github.com 会报
            // “未能创建 SSL/TLS 安全通道”。这里强制启用 TLS 1.2/1.3。
            try
            {
                ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
                ServicePointManager.SecurityProtocol |= (SecurityProtocolType)12288; // Tls13
            }
            catch { }
            var req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = "GET";
            req.Timeout = timeoutMs;
            req.ReadWriteTimeout = timeoutMs;
            req.UserAgent = "KKGo-HyperOS/" + Program.AppVersion;
            req.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
            if (!string.IsNullOrEmpty(accept)) req.Accept = accept;
            if (!string.IsNullOrEmpty(bearer)) req.Headers["Authorization"] = "Bearer " + bearer;
            using (var resp = (HttpWebResponse)req.GetResponse())
            using (var s = resp.GetResponseStream())
            using (var sr = new StreamReader(s, Encoding.UTF8))
                return sr.ReadToEnd();
        }

        internal static string FormatTime(string iso)
        {
            if (string.IsNullOrEmpty(iso)) return "";
            DateTime dt;
            if (DateTime.TryParse(iso, System.Globalization.CultureInfo.InvariantCulture,
                System.Globalization.DateTimeStyles.AdjustToUniversal | System.Globalization.DateTimeStyles.AssumeUniversal, out dt))
                return dt.ToLocalTime().ToString("yyyy-MM-dd HH:mm");
            return iso;
        }

        internal static void OpenUrl(string url)
        {
            try { System.Diagnostics.Process.Start(url); } catch { }
        }

        // Windows 11 圆角 + 浅色标题栏（Win10 自动忽略）；修复旧代码把标题栏强制成深色的问题
        [System.Runtime.InteropServices.DllImport("dwmapi.dll")]
        static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int value, int size);

        internal static void ApplyHyperChrome(IntPtr hwnd)
        {
            try
            {
                int zero = 0;
                DwmSetWindowAttribute(hwnd, 20, ref zero, 4);            // 关闭深色标题栏
                int round = 2;
                DwmSetWindowAttribute(hwnd, 33, ref round, 4);           // 圆角窗口
                int cap = 0x00FAF8F7;                                    // 标题栏 #F7F8FA (BGR)
                DwmSetWindowAttribute(hwnd, 35, ref cap, 4);
                int txt = 0x0029211D;                                    // 标题文字 #1D2129 (BGR)
                DwmSetWindowAttribute(hwnd, 36, ref txt, 4);
            }
            catch { }
        }
    }

    /// <summary>KK Go 自绘线性图标（HyperOS / Codex 风格，圆角描边，无字体依赖）。</summary>
    internal static class KKIcons
    {
        internal static void Draw(Graphics g, string kind, RectangleF r, Color color, float stroke)
        {
            var old = g.SmoothingMode;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            using (var pen = new Pen(color, stroke))
            {
                pen.StartCap = LineCap.Round; pen.EndCap = LineCap.Round; pen.LineJoin = LineJoin.Round;
                float cx = r.X + r.Width / 2f, cy = r.Y + r.Height / 2f;
                float s = Math.Min(r.Width, r.Height);
                if (kind == "update" || kind == "refresh")
                {
                    var arc = new RectangleF(cx - s * .36f, cy - s * .36f, s * .72f, s * .72f);
                    g.DrawArc(pen, arc, kind == "refresh" ? -70 : -50, 300);
                    float ax = cx + s * .34f, ay = cy - s * .24f;
                    g.DrawLines(pen, new PointF[] { new PointF(ax - s * .18f, ay - s * .02f), new PointF(ax, ay), new PointF(ax - s * .02f, ay + s * .18f) });
                }
                else if (kind == "kernel")
                {
                    var chip = new RectangleF(cx - s * .26f, cy - s * .26f, s * .52f, s * .52f);
                    g.DrawRectangle(pen, chip.X, chip.Y, chip.Width, chip.Height);
                    g.DrawRectangle(pen, cx - s * .10f, cy - s * .10f, s * .20f, s * .20f);
                    for (int i = -1; i <= 1; i++)
                    {
                        float off = i * s * .15f;
                        g.DrawLine(pen, cx + off, cy - s * .40f, cx + off, cy - s * .26f);
                        g.DrawLine(pen, cx + off, cy + s * .26f, cx + off, cy + s * .40f);
                        g.DrawLine(pen, cx - s * .40f, cy + off, cx - s * .26f, cy + off);
                        g.DrawLine(pen, cx + s * .26f, cy + off, cx + s * .40f, cy + off);
                    }
                }
                else if (kind == "projects")
                {
                    var p = new GraphicsPath();
                    float l = cx - s * .38f, t = cy - s * .29f, rr = cx + s * .38f, b = cy + s * .31f;
                    p.AddLines(new PointF[] {
                        new PointF(l, t + s * .08f), new PointF(cx - s * .06f, t + s * .08f),
                        new PointF(cx + s * .02f, t - s * .02f), new PointF(rr - s * .06f, t - s * .02f),
                        new PointF(rr, t + s * .08f), new PointF(rr, b), new PointF(l, b) });
                    p.CloseFigure(); g.DrawPath(pen, p); p.Dispose();
                }
                else if (kind == "plugins")
                {
                    float q = s * .24f, gap = s * .10f;
                    g.DrawRectangle(pen, cx - q - gap / 2, cy - q - gap / 2, q, q);
                    g.DrawRectangle(pen, cx + gap / 2, cy - q - gap / 2, q, q);
                    g.DrawRectangle(pen, cx - q - gap / 2, cy + gap / 2, q, q);
                    g.DrawRectangle(pen, cx + gap / 2, cy + gap / 2, q, q);
                }
                else if (kind == "health")
                {
                    g.DrawEllipse(pen, cx - s * .37f, cy - s * .37f, s * .74f, s * .74f);
                    g.DrawLines(pen, new PointF[] {
                        new PointF(cx - s * .24f, cy + s * .02f), new PointF(cx - s * .09f, cy + s * .02f),
                        new PointF(cx - s * .02f, cy - s * .13f), new PointF(cx + s * .06f, cy + s * .14f),
                        new PointF(cx + s * .12f, cy + s * .02f), new PointF(cx + s * .25f, cy + s * .02f) });
                }
                else if (kind == "changelog")
                {
                    float l = cx - s * .27f, t = cy - s * .36f, rr = cx + s * .27f, b = cy + s * .36f;
                    g.DrawLines(pen, new PointF[] { new PointF(l, t), new PointF(rr - s * .12f, t), new PointF(rr, t + s * .12f), new PointF(rr, b), new PointF(l, b), new PointF(l, t) });
                    g.DrawLine(pen, cx - s * .14f, cy - s * .10f, cx + s * .14f, cy - s * .10f);
                    g.DrawLine(pen, cx - s * .14f, cy + s * .04f, cx + s * .14f, cy + s * .04f);
                    g.DrawLine(pen, cx - s * .14f, cy + s * .18f, cx + s * .06f, cy + s * .18f);
                }
                else if (kind == "restart")
                {
                    g.DrawArc(pen, cx - s * .34f, cy - s * .34f, s * .68f, s * .68f, -55, 290);
                    g.DrawLine(pen, cx, cy - s * .42f, cx, cy - s * .04f);
                }
                else if (kind == "settings")
                {
                    float l = cx - s * .34f, rr = cx + s * .34f;
                    for (int i = 0; i < 3; i++)
                    {
                        float y = cy + (i - 1) * s * .24f;
                        g.DrawLine(pen, l, y, rr, y);
                        float kx = cx + (i == 0 ? -s * .13f : (i == 1 ? s * .12f : -s * .02f));
                        g.FillEllipse(new SolidBrush(Color.White), kx - s * .085f, y - s * .085f, s * .17f, s * .17f);
                        g.DrawEllipse(pen, kx - s * .075f, y - s * .075f, s * .15f, s * .15f);
                    }
                }
                else if (kind == "spark")
                {
                    float a = s * .36f, b = s * .10f;
                    g.DrawLines(pen, new PointF[] { new PointF(cx, cy - a), new PointF(cx + b, cy - b), new PointF(cx + a, cy), new PointF(cx + b, cy + b), new PointF(cx, cy + a), new PointF(cx - b, cy + b), new PointF(cx - a, cy), new PointF(cx - b, cy - b), new PointF(cx, cy - a) });
                }
                else if (kind == "check")
                {
                    g.DrawLines(pen, new PointF[] { new PointF(cx - s * .30f, cy + s * .02f), new PointF(cx - s * .08f, cy + s * .24f), new PointF(cx + s * .32f, cy - s * .22f) });
                }
                else if (kind == "warn")
                {
                    g.DrawLines(pen, new PointF[] { new PointF(cx, cy - s * .34f), new PointF(cx + s * .36f, cy + s * .30f), new PointF(cx - s * .36f, cy + s * .30f), new PointF(cx, cy - s * .34f) });
                    g.DrawLine(pen, cx, cy - s * .10f, cx, cy + s * .10f);
                    g.FillEllipse(new SolidBrush(color), cx - s * .045f, cy + s * .17f, s * .09f, s * .09f);
                }
                else if (kind == "close")
                {
                    g.DrawLine(pen, cx - s * .25f, cy - s * .25f, cx + s * .25f, cy + s * .25f);
                    g.DrawLine(pen, cx + s * .25f, cy - s * .25f, cx - s * .25f, cy + s * .25f);
                }
                else
                {
                    g.DrawEllipse(pen, cx - s * .26f, cy - s * .26f, s * .52f, s * .52f);
                }
            }
            g.SmoothingMode = old;
        }
    }

    /// <summary>自绘胶囊按钮（HyperOS）。Kind: primary / secondary / ghost / danger / accent / soft。</summary>
    internal sealed class AuroraButton : Control
    {
        internal string Kind = "secondary";
        bool _hover;
        bool _down;

        internal AuroraButton()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer
                | ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor | ControlStyles.Selectable, true);
            BackColor = Color.Transparent;
            Cursor = Cursors.Hand;
            Font = Aurora.FontBold;
            TabStop = false;
            Size = new Size(112, 34);
        }

        protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { _hover = false; _down = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnMouseDown(MouseEventArgs e) { if (e.Button == MouseButtons.Left) { _down = true; Invalidate(); } base.OnMouseDown(e); }
        protected override void OnMouseUp(MouseEventArgs e) { _down = false; Invalidate(); base.OnMouseUp(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics;
            var r = new Rectangle(0, 0, Width - 1, Height - 1);
            Color c1, c2, textColor = Aurora.Text, border = Color.Transparent;
            if (Kind == "primary")
            {
                c1 = _down ? Aurora.AccentDeep : (_hover ? Aurora.IndigoLight : Aurora.Accent);
                c2 = _down ? Color.FromArgb(21, 78, 182) : (_hover ? Color.FromArgb(58, 138, 255) : Aurora.AccentHover);
                textColor = Color.White;
            }
            else if (Kind == "accent")
            {
                c1 = _down ? Color.FromArgb(0, 128, 152) : (_hover ? Color.FromArgb(0, 180, 210) : Aurora.Cyan);
                c2 = c1;
                textColor = Color.White;
            }
            else if (Kind == "danger")
            {
                c1 = _down ? Color.FromArgb(190, 44, 36) : (_hover ? Color.FromArgb(228, 62, 52) : Color.FromArgb(214, 54, 44));
                c2 = c1; textColor = Color.White;
            }
            else if (Kind == "ghost")
            {
                c1 = _hover ? Aurora.SoftBlue : Color.Transparent;
                c2 = c1; textColor = _hover ? Aurora.Accent : Aurora.SubText;
            }
            else if (Kind == "soft")
            {
                c1 = _down ? Color.FromArgb(218, 232, 255) : (_hover ? Color.FromArgb(225, 238, 255) : Aurora.SoftBlue);
                c2 = c1; textColor = Aurora.AccentDeep;
            }
            else
            {
                c1 = _down ? Color.FromArgb(232, 237, 245) : (_hover ? Aurora.BgCardHover : Aurora.BgPanel);
                c2 = c1; textColor = Aurora.Text;
                border = _hover ? Color.FromArgb(170, 200, 250) : Aurora.LineStrong;
            }
            if (!Enabled)
            {
                c1 = Color.FromArgb(243, 245, 248); c2 = c1; textColor = Aurora.Muted; border = Aurora.Line;
            }
            if (c1 != Color.Transparent)
            {
                if (c1 == c2) Aurora.FillRound(g, r, 11, c1);
                else Aurora.FillRoundGradient(g, r, 11, c1, c2, 0f);
            }
            if (border != Color.Transparent) Aurora.DrawRound(g, r, 11, border, 1f);
            Aurora.DrawText(g, Text, Font, textColor, new Rectangle(6, 0, Width - 12, Height), StringAlignment.Center, StringAlignment.Center);
        }
    }

    /// <summary>浅色 HyperOS 风格托盘菜单渲染器。</summary>
    internal sealed class AuroraMenuRenderer : ToolStripProfessionalRenderer
    {
        internal AuroraMenuRenderer() : base(new AuroraColorTable()) { RoundedEdges = true; }

        protected override void OnRenderToolStripBackground(ToolStripRenderEventArgs e)
        {
            using (var b = new SolidBrush(Aurora.BgPanel))
            using (var pen = new Pen(Aurora.Line))
            {
                var r = new Rectangle(0, 0, e.ToolStrip.Width - 1, e.ToolStrip.Height - 1);
                e.Graphics.FillRectangle(b, r);
                e.Graphics.DrawRectangle(pen, r);
            }
        }

        protected override void OnRenderToolStripBorder(ToolStripRenderEventArgs e) { }

        protected override void OnRenderMenuItemBackground(ToolStripItemRenderEventArgs e)
        {
            var item = e.Item as ToolStripMenuItem;
            if (item == null) return;
            var r = new Rectangle(3, 1, Math.Max(1, e.Item.Width - 6), Math.Max(1, e.Item.Height - 2));
            if (item.Selected && item.Enabled)
                Aurora.FillRound(e.Graphics, r, 8, Aurora.SoftBlue);
            else if (item.Pressed)
                Aurora.FillRound(e.Graphics, r, 8, Color.FromArgb(222, 236, 255));
        }

        protected override void OnRenderItemText(ToolStripItemTextRenderEventArgs e)
        {
            e.TextColor = !e.Item.Enabled ? Aurora.Muted : (e.Item.Selected ? Aurora.AccentDeep : Aurora.Text);
            e.TextFont = e.Item.Font;
            base.OnRenderItemText(e);
        }

        protected override void OnRenderSeparator(ToolStripSeparatorRenderEventArgs e)
        {
            int y = e.Item.Height / 2;
            using (var pen = new Pen(Aurora.Line))
                e.Graphics.DrawLine(pen, 14, y, e.Item.Width - 14, y);
        }

        protected override void OnRenderImageMargin(ToolStripRenderEventArgs e) { }
    }

    internal sealed class AuroraColorTable : ProfessionalColorTable
    {
        public override Color MenuItemSelected { get { return Aurora.SoftBlue; } }
        public override Color MenuItemBorder { get { return Aurora.SoftBlue; } }
        public override Color ToolStripDropDownBackground { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientBegin { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientMiddle { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientEnd { get { return Aurora.BgPanel; } }
        public override Color MenuBorder { get { return Aurora.Line; } }
    }

    /// <summary>通知 Windows 资源管理器刷新快捷方式/开始菜单/任务栏图标缓存。</summary>
    internal static class ShellRefresh
    {
        [System.Runtime.InteropServices.DllImport("shell32.dll")]
        static extern void SHChangeNotify(int wEventId, int uFlags, IntPtr dwItem1, IntPtr dwItem2);

        internal static void Notify()
        {
            try { SHChangeNotify(0x08000000, 0x0000, IntPtr.Zero, IntPtr.Zero); } catch { }
            try
            {
                var psi = new System.Diagnostics.ProcessStartInfo("ie4uinit.exe", "-show");
                psi.CreateNoWindow = true; psi.UseShellExecute = false;
                psi.WindowStyle = System.Diagnostics.ProcessWindowStyle.Hidden;
                System.Diagnostics.Process.Start(psi);
            }
            catch { }
        }
    }
}