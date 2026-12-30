// KK Go 桌面版 —— 统一原生弹窗（HyperOS / Aurora 风格，替代系统 MessageBox）
// C# 5 语法（csc 4.0）。特点：
//   · 无边框大圆角卡片 + 柔和投影，浅色云灰底、纯白卡片、晴空蓝主按钮，与主窗口 / 更新中心同一套视觉；
//   · 标题 + 图标徽章 + 可滚动/可选中复制的正文（长日志自动放进深色等宽代码区）；
//   · 自绘胶囊按钮（渐变主按钮 + 描边次按钮），支持 Enter / Esc 快捷键，悬停/按下反馈；
//   · 任意线程可调用：内部自动切回 UI 线程弹窗，不会像 MessageBox 一样在后台线程卡死或弹到屏幕外。
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

namespace DshGo
{
    internal enum KkKind { Info, Question, Warning, Error, Success }

    internal static class KkDialog
    {
        internal static DialogResult Show(IWin32Window owner, string title, string message, string primaryText, string secondaryText, KkKind kind, string detail)
        {
            return RunOnUi(owner, delegate
            {
                using (var f = new KkDialogForm(title, message, primaryText, secondaryText, kind, detail))
                {
                    return f.ShowDialog(owner);
                }
            });
        }

        internal static DialogResult Confirm(IWin32Window owner, string title, string message)
        {
            return Show(owner, title, message, "确定", "取消", KkKind.Question, null);
        }

        internal static DialogResult ConfirmDanger(IWin32Window owner, string title, string message, string okText)
        {
            return Show(owner, title, message, okText ?? "确定", "取消", KkKind.Warning, null);
        }

        internal static void Info(IWin32Window owner, string title, string message)
        {
            Show(owner, title, message, "知道了", null, KkKind.Info, null);
        }

        internal static void Error(IWin32Window owner, string title, string message, string detail)
        {
            Show(owner, title, message, "知道了", null, KkKind.Error, detail);
        }

        static DialogResult RunOnUi(IWin32Window owner, Func<DialogResult> fn)
        {
            try
            {
                Control anchor = owner as Control;
                if (anchor == null && Program.Tray != null) anchor = Program.Tray.UiAnchor;
                if (anchor != null && anchor.IsHandleCreated && anchor.InvokeRequired)
                {
                    return (DialogResult)anchor.Invoke(fn);
                }
                return fn();
            }
            catch (Exception ex)
            {
                try { Program.Log("KkDialog 异常: " + ex.Message); } catch { }
                return DialogResult.Cancel;
            }
        }
    }

    internal sealed class KkDialogForm : Form
    {
        readonly string _title, _message, _primaryText, _secondaryText, _detail;
        readonly KkKind _kind;
        readonly float _s = 1f;
        readonly Font _titleFont, _msgFont, _btnFont, _monoFont, _glyphFont;
        readonly Color _accent, _soft;

        int S(float v) { return (int)Math.Round(v * _s); }

        internal KkDialogForm(string title, string message, string primaryText, string secondaryText, KkKind kind, string detail)
        {
            _title = string.IsNullOrEmpty(title) ? "KK Go" : title;
            _message = message ?? "";
            _primaryText = string.IsNullOrEmpty(primaryText) ? "确定" : primaryText;
            _secondaryText = secondaryText ?? "";
            _kind = kind;
            _detail = detail ?? "";
            try { using (var g = Graphics.FromHwnd(IntPtr.Zero)) { _s = Math.Max(1f, Math.Min(2.25f, g.DpiX / 96f)); } }
            catch { _s = 1f; }

            switch (kind)
            {
                case KkKind.Warning: _accent = Aurora.Amber; _soft = Aurora.SoftAmber; break;
                case KkKind.Error: _accent = Aurora.Red; _soft = Aurora.SoftRed; break;
                case KkKind.Success: _accent = Aurora.Green; _soft = Aurora.SoftGreen; break;
                case KkKind.Question: _accent = Aurora.Accent; _soft = Aurora.SoftBlue; break;
                default: _accent = Aurora.Accent; _soft = Aurora.SoftBlue; break;
            }

            _titleFont = new Font(Aurora.UiFont, 14F, FontStyle.Bold);
            _msgFont = new Font(Aurora.UiFont, 10F);
            _btnFont = new Font(Aurora.UiFont, 9.8F, FontStyle.Bold);
            _monoFont = new Font("Consolas", 8.6F);
            _glyphFont = new Font("Segoe UI Symbol", 13F, FontStyle.Bold);

            Text = _title;
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            StartPosition = FormStartPosition.Manual;
            AutoScaleMode = AutoScaleMode.None;
            BackColor = Aurora.BgCard;
            DoubleBuffered = true;
            KeyPreview = true;
            try { Icon = Aurora.LoadAppIcon(); } catch { }

            BuildUi();
            UpdateRegion();
            PlaceOverOwner(null);
        }

        protected override CreateParams CreateParams
        {
            get
            {
                CreateParams cp = base.CreateParams;
                cp.ClassStyle |= 0x20000; // CS_DROPSHADOW：无边框窗口也有柔和阴影
                return cp;
            }
        }

        protected override void OnResize(EventArgs e)
        {
            base.OnResize(e);
            UpdateRegion();
        }

        void UpdateRegion()
        {
            try
            {
                if (Width <= 0 || Height <= 0) return;
                using (var path = Aurora.Round(new Rectangle(0, 0, Width, Height), S(18)))
                    Region = new Region(path);
            }
            catch { }
        }

        void PlaceOverOwner(Form owner)
        {
            try
            {
                if (owner == null && ActiveForm != null && ActiveForm != this) owner = ActiveForm;
                Rectangle wa = Screen.FromPoint(Cursor.Position).WorkingArea;
                Rectangle area = wa;
                if (owner != null && owner.Visible && owner.WindowState != FormWindowState.Minimized && owner.Width > 100)
                    area = owner.Bounds;
                int x = area.Left + (area.Width - Width) / 2;
                int y = area.Top + (area.Height - Height) / 2;
                if (x < wa.Left) x = wa.Left;
                if (y < wa.Top) y = wa.Top;
                if (x + Width > wa.Right) x = wa.Right - Width;
                if (y + Height > wa.Bottom) y = wa.Bottom - Height;
                Location = new Point(Math.Max(wa.Left, x), Math.Max(wa.Top, y));
            }
            catch { }
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            Form of = Owner;
            if (of != null) PlaceOverOwner(of);
            try { Activate(); } catch { }
        }

        void BuildUi()
        {
            int width = S(472);
            int pad = S(24);
            int innerW = width - pad * 2;

            // ---------- 标题行：图标徽章 + 标题 + 关闭 ----------
            int headerTop = pad;
            int headerH = S(40);
            var badge = new BadgeControl(S(40), _soft, _accent, _kind, _glyphFont);
            badge.Location = new Point(pad, headerTop);
            Controls.Add(badge);

            var lblTitle = new Label();
            lblTitle.Text = _title;
            lblTitle.Font = _titleFont;
            lblTitle.ForeColor = Aurora.Text;
            lblTitle.BackColor = Color.Transparent;
            lblTitle.AutoEllipsis = true;
            lblTitle.TextAlign = ContentAlignment.MiddleLeft;
            lblTitle.Location = new Point(pad + S(40) + S(12), headerTop);
            lblTitle.Size = new Size(innerW - S(40) - S(12) - S(36), headerH);
            Controls.Add(lblTitle);

            var close = new CloseControl(S(30));
            close.Location = new Point(width - pad - S(30), headerTop + (headerH - S(30)) / 2);
            close.Click += delegate { Result(DialogResult.Cancel); };
            Controls.Add(close);

            int y = headerTop + headerH + S(10);

            // ---------- 正文卡片 ----------
            if (_message.Length > 0)
            {
                int msgPad = S(12);
                int textW = innerW - msgPad * 2 - S(4);
                Size measured = TextRenderer.MeasureText(_message, _msgFont, new Size(textW, int.MaxValue),
                    TextFormatFlags.WordBreak | TextFormatFlags.TextBoxControl | TextFormatFlags.NoPadding);
                int maxH = S(250);
                int textH = measured.Height + S(8);
                bool scroll = textH > maxH;
                if (scroll) textH = maxH;

                var panel = new RoundPanel(S(12), Aurora.BgPanel2, Aurora.Line, S(1));
                panel.Location = new Point(pad, y);
                panel.Size = new Size(innerW, textH + msgPad * 2);

                var tb = new TextBox();
                tb.Text = _message;
                tb.Font = _msgFont;
                tb.ForeColor = Aurora.SubText;
                tb.BackColor = Aurora.BgPanel2;
                tb.BorderStyle = BorderStyle.None;
                tb.Multiline = true;
                tb.ReadOnly = true;
                tb.TabStop = false;
                tb.WordWrap = true;
                tb.ScrollBars = scroll ? ScrollBars.Vertical : ScrollBars.None;
                tb.Location = new Point(msgPad, msgPad);
                tb.Size = new Size(innerW - msgPad * 2, textH);
                tb.Select(0, 0);
                panel.Controls.Add(tb);
                Controls.Add(panel);
                y += panel.Height + S(12);
            }

            // ---------- 详情（深色等宽代码区，可滚动复制） ----------
            if (_detail.Length > 0)
            {
                int dPad = S(10);
                int dW = innerW - dPad * 2 - S(18);
                Size dm = TextRenderer.MeasureText(_detail, _monoFont, new Size(dW, int.MaxValue),
                    TextFormatFlags.WordBreak | TextFormatFlags.TextBoxControl | TextFormatFlags.NoPadding);
                int maxDetail = S(190);
                int dH = Math.Min(dm.Height + S(8), maxDetail);
                var dpanel = new RoundPanel(S(12), Color.FromArgb(15, 23, 42), Color.FromArgb(30, 41, 59), S(1));
                dpanel.Location = new Point(pad, y);
                dpanel.Size = new Size(innerW, dH + dPad * 2);

                var dtb = new TextBox();
                dtb.Text = _detail;
                dtb.Font = _monoFont;
                dtb.ForeColor = Color.FromArgb(203, 213, 225);
                dtb.BackColor = Color.FromArgb(15, 23, 42);
                dtb.BorderStyle = BorderStyle.None;
                dtb.Multiline = true;
                dtb.ReadOnly = true;
                dtb.TabStop = false;
                dtb.WordWrap = true;
                dtb.ScrollBars = ScrollBars.Vertical;
                dtb.Location = new Point(dPad, dPad);
                dtb.Size = new Size(innerW - dPad * 2, dH);
                dtb.Select(0, 0);
                dpanel.Controls.Add(dtb);
                Controls.Add(dpanel);
                y += dpanel.Height + S(12);
            }

            // ---------- 按钮行（右对齐：次按钮在左，主按钮在最右） ----------
            y += S(6);
            int btnH = S(42);
            Size pSize = TextRenderer.MeasureText(_primaryText, _btnFont);
            int pW = Math.Max(S(108), pSize.Width + S(44));
            var primary = new PillButton(_primaryText, _btnFont, true, _kind == KkKind.Error || _kind == KkKind.Warning, _accent);
            primary.Size = new Size(pW, btnH);
            primary.Location = new Point(width - pad - pW, y);
            primary.Click += delegate { Result(DialogResult.Yes); };
            Controls.Add(primary);

            if (_secondaryText.Length > 0)
            {
                Size sSize = TextRenderer.MeasureText(_secondaryText, _btnFont);
                int sW = Math.Max(S(96), sSize.Width + S(40));
                var secondary = new PillButton(_secondaryText, _btnFont, false, false, _accent);
                secondary.Size = new Size(sW, btnH);
                secondary.Location = new Point(width - pad - pW - S(10) - sW, y);
                secondary.Click += delegate { Result(DialogResult.No); };
                Controls.Add(secondary);
            }

            int totalH = y + btnH + pad;
            ClientSize = new Size(width, totalH);
            _defaultButton = primary;
        }

        PillButton _defaultButton;

        void Result(DialogResult r)
        {
            try { DialogResult = r; } catch { }
            Close();
        }

        protected override void OnKeyDown(KeyEventArgs e)
        {
            if (e.KeyCode == Keys.Escape)
            {
                Result(_secondaryText.Length > 0 ? DialogResult.No : DialogResult.Cancel);
                e.Handled = true;
                return;
            }
            if (e.KeyCode == Keys.Enter && _defaultButton != null)
            {
                Result(DialogResult.Yes);
                e.Handled = true;
                return;
            }
            base.OnKeyDown(e);
        }

        // ============================================================
        // 自绘控件
        // ============================================================

        sealed class RoundPanel : Panel
        {
            readonly int _radius;
            readonly Color _fill, _border;
            readonly int _borderW;
            internal RoundPanel(int radius, Color fill, Color border, int borderW)
            {
                _radius = radius; _fill = fill; _border = border; _borderW = borderW;
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
                BackColor = Aurora.BgCard;
            }
            protected override void OnPaint(PaintEventArgs e)
            {
                e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
                using (var path = Aurora.Round(new Rectangle(0, 0, Width - 1, Height - 1), _radius))
                {
                    using (var b = new SolidBrush(_fill)) e.Graphics.FillPath(b, path);
                    if (_borderW > 0)
                        using (var p = new Pen(_border, _borderW)) e.Graphics.DrawPath(p, path);
                }
                base.OnPaint(e);
            }
        }

        sealed class BadgeControl : Control
        {
            readonly Color _soft, _accent;
            readonly KkKind _kind;
            readonly Font _font;
            internal BadgeControl(int size, Color soft, Color accent, KkKind kind, Font font)
            {
                Size = new Size(size, size);
                _soft = soft; _accent = accent; _kind = kind; _font = font;
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.SupportsTransparentBackColor, true);
                BackColor = Color.Transparent;
            }
            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                using (var b = new SolidBrush(_soft)) g.FillEllipse(b, 0, 0, Width - 1, Height - 1);
                string glyph = _kind == KkKind.Question ? "?" : _kind == KkKind.Warning ? "!" : _kind == KkKind.Error ? "×" : _kind == KkKind.Success ? "✓" : "i";
                using (var b = new SolidBrush(_accent))
                using (var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
                    g.DrawString(glyph, _font, b, new RectangleF(0, _kind == KkKind.Warning || _kind == KkKind.Error ? 0 : 1, Width, Height), sf);
            }
        }

        sealed class CloseControl : Control
        {
            bool _hover;
            internal CloseControl(int size)
            {
                Size = new Size(size, size);
                Cursor = Cursors.Hand;
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.SupportsTransparentBackColor, true);
                BackColor = Color.Transparent;
            }
            protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
            protected override void OnMouseLeave(EventArgs e) { _hover = false; Invalidate(); base.OnMouseLeave(e); }
            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                if (_hover)
                {
                    using (var b = new SolidBrush(Color.FromArgb(255, 235, 233))) g.FillEllipse(b, 0, 0, Width - 1, Height - 1);
                }
                Color c = _hover ? Aurora.Red : Aurora.Muted;
                float m = Width * 0.32f;
                using (var p = new Pen(c, Math.Max(1.6f, Width / 13f)))
                {
                    p.StartCap = LineCap.Round; p.EndCap = LineCap.Round;
                    g.DrawLine(p, m, m, Width - m, Height - m);
                    g.DrawLine(p, Width - m, m, m, Height - m);
                }
            }
        }

        sealed class PillButton : Control
        {
            readonly string _text;
            readonly Font _font;
            readonly bool _primary, _danger;
            readonly Color _accent;
            bool _hover, _down;
            internal PillButton(string text, Font font, bool primary, bool danger, Color accent)
            {
                _text = text; _font = font; _primary = primary; _danger = danger; _accent = accent;
                Cursor = Cursors.Hand;
                SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.SupportsTransparentBackColor, true);
                BackColor = Color.Transparent;
            }
            protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
            protected override void OnMouseLeave(EventArgs e) { _hover = false; _down = false; Invalidate(); base.OnMouseLeave(e); }
            protected override void OnMouseDown(MouseEventArgs e) { if (e.Button == MouseButtons.Left) { _down = true; Invalidate(); } base.OnMouseDown(e); }
            protected override void OnMouseUp(MouseEventArgs e) { _down = false; Invalidate(); base.OnMouseUp(e); }
            protected override void OnPaint(PaintEventArgs e)
            {
                var g = e.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                Rectangle r = new Rectangle(0, 0, Width - 1, Height - 1);
                int rad = Height / 2;
                using (var path = Aurora.Round(r, rad))
                {
                    if (_primary)
                    {
                        Color c1 = _danger ? Color.FromArgb(255, 92, 92) : (_hover ? Aurora.AccentHover : Aurora.Accent);
                        Color c2 = _danger ? Color.FromArgb(228, 62, 52) : (_hover ? Aurora.Accent : Color.FromArgb(86, 150, 255));
                        if (_down) { c1 = ControlPaint.Dark(c1, 0.08f); c2 = ControlPaint.Dark(c2, 0.08f); }
                        using (var b = new LinearGradientBrush(new Rectangle(0, 0, Math.Max(1, Width), Math.Max(1, Height)), c1, c2, LinearGradientMode.Horizontal))
                            g.FillPath(b, path);
                        if (_down)
                            using (var b2 = new SolidBrush(Color.FromArgb(26, 0, 0, 0))) g.FillPath(b2, path);
                    }
                    else
                    {
                        using (var b = new SolidBrush(_hover ? Aurora.BgCardHover : Color.White)) g.FillPath(b, path);
                        using (var p = new Pen(_hover ? Color.FromArgb(180, 200, 235) : Aurora.LineStrong, 1f)) g.DrawPath(p, path);
                    }
                }
                Color fg = _primary ? Color.White : Aurora.Text;
                TextRenderer.DrawText(g, _text, _font, r, fg,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding);
            }
        }
    }
}
