// KK Go Aurora —— 原生界面绘制工具箱
// 供 WebView2 窗口顶部工具条、更新中心窗口、托盘菜单共用：
// 统一配色、圆角卡片、渐变按钮、深色菜单渲染、HTTP 小工具。C# 5 语法（csc 4.0）。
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
        internal static readonly Color BgDeep = Color.FromArgb(9, 13, 30);
        internal static readonly Color BgPanel = Color.FromArgb(15, 22, 48);
        internal static readonly Color BgPanel2 = Color.FromArgb(20, 29, 61);
        internal static readonly Color BgCard = Color.FromArgb(24, 34, 70);
        internal static readonly Color BgCardHover = Color.FromArgb(31, 44, 88);
        internal static readonly Color Line = Color.FromArgb(46, 60, 108);
        internal static readonly Color Text = Color.FromArgb(241, 245, 255);
        internal static readonly Color SubText = Color.FromArgb(168, 181, 224);
        internal static readonly Color Muted = Color.FromArgb(108, 123, 176);
        internal static readonly Color Indigo = Color.FromArgb(99, 102, 241);
        internal static readonly Color IndigoLight = Color.FromArgb(129, 140, 248);
        internal static readonly Color Violet = Color.FromArgb(139, 92, 246);
        internal static readonly Color Cyan = Color.FromArgb(34, 211, 238);
        internal static readonly Color Green = Color.FromArgb(52, 211, 153);
        internal static readonly Color Amber = Color.FromArgb(251, 191, 36);
        internal static readonly Color Red = Color.FromArgb(248, 113, 113);

        internal const string UiFont = "Microsoft YaHei UI";
        internal static readonly Font FontBase = new Font(UiFont, 9.2F);
        internal static readonly Font FontBold = new Font(UiFont, 9.2F, FontStyle.Bold);
        internal static readonly Font FontSmall = new Font(UiFont, 8.4F);
        internal static readonly Font FontTiny = new Font(UiFont, 7.6F);
        internal static readonly Font FontH1 = new Font(UiFont, 13F, FontStyle.Bold);
        internal static readonly Font FontTitle = new Font(UiFont, 18F, FontStyle.Bold);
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
            tb.BackColor = BgDeep;
            tb.ForeColor = Text;
            tb.BorderStyle = BorderStyle.FixedSingle;
            tb.Font = FontBase;
        }

        internal static void StyleListBox(ListBox lb)
        {
            lb.BackColor = BgDeep;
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

        /// <summary>HTTP GET：自动解 gzip、带 UA，返回 UTF-8 文本。失败抛异常由调用方处理。</summary>
        internal static string HttpGet(string url, int timeoutMs, string accept, string bearer)
        {
            var req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = "GET";
            req.Timeout = timeoutMs;
            req.ReadWriteTimeout = timeoutMs;
            req.UserAgent = "KKGo-Aurora/3.2";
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
    }

    /// <summary>自绘圆角渐变按钮。Kind: primary / secondary / ghost / danger / accent。</summary>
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
            Size = new Size(112, 32);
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
            Color c1, c2, textColor = Color.White, border = Color.Transparent;
            if (Kind == "primary")
            {
                c1 = _down ? Color.FromArgb(49, 46, 129) : (_hover ? Color.FromArgb(109, 112, 255) : Color.FromArgb(79, 70, 229));
                c2 = _down ? Color.FromArgb(67, 56, 202) : (_hover ? Color.FromArgb(139, 92, 246) : Color.FromArgb(109, 64, 230));
                textColor = Color.White;
            }
            else if (Kind == "accent")
            {
                c1 = _down ? Color.FromArgb(8, 110, 140) : (_hover ? Color.FromArgb(14, 165, 233) : Color.FromArgb(8, 145, 178));
                c2 = _down ? Color.FromArgb(67, 56, 202) : (_hover ? Color.FromArgb(34, 211, 238) : Color.FromArgb(34, 170, 210));
                textColor = Color.White;
            }
            else if (Kind == "danger")
            {
                c1 = _down ? Color.FromArgb(127, 29, 29) : (_hover ? Color.FromArgb(185, 28, 28) : Color.FromArgb(127, 40, 48));
                c2 = c1; textColor = Color.FromArgb(254, 226, 226);
            }
            else if (Kind == "ghost")
            {
                c1 = _hover ? Color.FromArgb(44, 58, 104) : Color.Transparent;
                c2 = c1; textColor = _hover ? Color.White : Aurora.SubText;
            }
            else
            {
                c1 = _down ? Color.FromArgb(38, 51, 96) : (_hover ? Aurora.BgCardHover : Aurora.BgCard);
                c2 = c1; textColor = Aurora.Text; border = _hover ? Aurora.IndigoLight : Aurora.Line;
            }
            if (!Enabled)
            {
                c1 = Color.FromArgb(26, 34, 62); c2 = c1; textColor = Aurora.Muted; border = Aurora.Line;
            }
            if (c1 != Color.Transparent)
            {
                if (c1 == c2) Aurora.FillRound(g, r, 9, c1);
                else Aurora.FillRoundGradient(g, r, 9, c1, c2, 0f);
            }
            if (border != Color.Transparent) Aurora.DrawRound(g, r, 9, border, 1f);
            Aurora.DrawText(g, Text, Font, textColor, new Rectangle(6, 0, Width - 12, Height), StringAlignment.Center, StringAlignment.Center);
        }
    }

    /// <summary>深色托盘菜单渲染器（Aurora 配色）。</summary>
    internal sealed class AuroraMenuRenderer : ToolStripProfessionalRenderer
    {
        internal AuroraMenuRenderer() : base(new AuroraColorTable()) { RoundedEdges = false; }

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
            var r = new Rectangle(3, 0, e.Item.Width - 6, e.Item.Height - 1);
            if (item.Selected && item.Enabled)
            {
                using (var path = Aurora.Round(r, 7))
                using (var b = new LinearGradientBrush(new Rectangle(r.X - 1, r.Y - 1, r.Width + 2, r.Height + 2),
                    Color.FromArgb(79, 70, 229), Color.FromArgb(109, 64, 230), 0f))
                    e.Graphics.FillPath(b, path);
            }
            else if (item.Pressed)
                Aurora.FillRound(e.Graphics, r, 7, Color.FromArgb(38, 51, 96));
        }

        protected override void OnRenderItemText(ToolStripItemTextRenderEventArgs e)
        {
            e.TextColor = !e.Item.Enabled ? Aurora.Muted : (e.Item.Selected ? Color.White : Aurora.Text);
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
        public override Color MenuItemSelected { get { return Aurora.Indigo; } }
        public override Color MenuItemBorder { get { return Aurora.Indigo; } }
        public override Color ToolStripDropDownBackground { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientBegin { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientMiddle { get { return Aurora.BgPanel; } }
        public override Color ImageMarginGradientEnd { get { return Aurora.BgPanel; } }
        public override Color MenuBorder { get { return Aurora.Line; } }
    }
}