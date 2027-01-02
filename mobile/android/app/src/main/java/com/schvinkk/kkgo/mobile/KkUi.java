package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * KK Go 手机版 HyperOS 浅色设计系统：统一色板、圆角、卡片、按钮、列表行与图标的构建。
 * 与桌面端 3.14 的「冰川蓝 + 白卡片 + #F4F6F9 底」视觉语言保持一致。
 */
final class KkUi {

    static final int BG = 0xFFF4F6FA;
    static final int SURFACE = 0xFFFFFFFF;
    static final int SURFACE_SOFT = 0xFFF7F9FC;
    static final int SURFACE_TINT = 0xFFF1F5FB;
    static final int STROKE = 0xFFE7ECF3;
    static final int STROKE_STRONG = 0xFFDDE4EE;
    static final int TEXT = 0xFF172033;
    static final int TEXT_SUB = 0xFF4F5B70;
    static final int TEXT_DIM = 0xFF8B95A7;
    static final int ACCENT = 0xFF3482FF;
    static final int ACCENT_DEEP = 0xFF1F6FEB;
    static final int ACCENT_SOFT = 0xFFEAF2FF;
    static final int ACCENT_TINT = 0xFFF4F8FF;
    static final int OK = 0xFF12A67F;
    static final int OK_SOFT = 0xFFE7F7F1;
    static final int WARN = 0xFFE5484D;
    static final int WARN_SOFT = 0xFFFDEEEE;
    static final int AMBER = 0xFFD67F12;
    static final int AMBER_SOFT = 0xFFFFF5E5;
    static final int WHITE = 0xFFFFFFFF;

    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private KkUi() {
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static TextView text(Context c, String s, float sp, int color, boolean medium) {
        TextView tv = new TextView(c);
        tv.setText(s == null ? "" : s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (medium) tv.setTypeface(MEDIUM);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    static GradientDrawable round(Context c, int fill, float radiusDp) {
        return round(c, fill, radiusDp, 0, 0);
    }

    static GradientDrawable round(Context c, int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    static GradientDrawable gradient(Context c, int c1, int c2, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static Drawable ripple(GradientDrawable base, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, null);
    }

    static void pressable(View v, Drawable bg) {
        v.setBackground(bg);
        v.setClickable(true);
        v.setFocusable(true);
    }

    // ------------------------------------------------------------------
    // 容器
    // ------------------------------------------------------------------

    /** 标准白卡片：14dp 圆角 + 1dp 浅描边 + 12dp 内边距（紧凑密度，给小屏让出内容区）。 */
    static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(c, SURFACE, 14, STROKE, 1));
        card.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        card.setElevation(dp(c, 0.3f));
        return card;
    }

    /** 无内边距白卡片，用于自定义内部分隔布局。 */
    static LinearLayout plainCard(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(c, SURFACE, 14, STROKE, 1));
        card.setElevation(dp(c, 0.3f));
        return card;
    }

    static LinearLayout softPanel(Context c, int fill, float radiusDp) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(c, fill, radiusDp));
        return box;
    }

    static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    static LinearLayout column(Context c) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    static void addDivider(Context c, LinearLayout parent, int leftMarginDp) {
        View line = new View(c);
        line.setBackgroundColor(0xFFEEF1F6);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.6f)));
        lp.leftMargin = dp(c, leftMarginDp);
        parent.addView(line, lp);
    }

    static LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams lpWrapWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams lpMatch(int heightDp, Context c) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, heightDp));
    }

    static LinearLayout.LayoutParams lpWeight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    static LinearLayout.LayoutParams lpWithTop(Context c, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    // ------------------------------------------------------------------
    // 文本 / 标题 / 徽标
    // ------------------------------------------------------------------

    static TextView pageTitle(Context c, String title, String subtitle) {
        LinearLayout box = null;
        // 返回标题文本本身；调用方通常自行组合副标题。
        TextView tv = text(c, title, 26, TEXT, true);
        tv.setLetterSpacing(0.01f);
        return tv;
    }

    static TextView sectionLabel(Context c, String label) {
        TextView tv = text(c, label, 13, TEXT_DIM, true);
        tv.setLetterSpacing(0.02f);
        return tv;
    }

    static TextView pill(Context c, String label, int fill, int fg) {
        TextView tv = text(c, label, 10.5f, fg, true);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(dp(c, 7), dp(c, 2.5f), dp(c, 7), dp(c, 2.5f));
        tv.setBackground(round(c, fill, 99));
        return tv;
    }

    static FrameLayout iconBadge(Context c, int iconType, int bg, int fg, int sizeDp, int radiusDp) {
        FrameLayout box = new FrameLayout(c);
        box.setBackground(round(c, bg, radiusDp));
        KkIconView iv = new KkIconView(c, iconType, fg);
        int iconSize = Math.round(sizeDp * 0.54f);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(c, iconSize), dp(c, iconSize));
        ilp.gravity = Gravity.CENTER;
        box.addView(iv, ilp);
        return box;
    }

    // ------------------------------------------------------------------
    // 按钮
    // ------------------------------------------------------------------

    static TextView primaryButton(Context c, String label) {
        TextView tv = text(c, label, 14, WHITE, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ripple(round(c, ACCENT, 12), 0x33FFFFFF));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static TextView tonalButton(Context c, String label) {
        TextView tv = text(c, label, 13.5f, ACCENT_DEEP, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ripple(round(c, ACCENT_SOFT, 11), 0x223482FF));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static TextView softButton(Context c, String label) {
        TextView tv = text(c, label, 13.5f, TEXT_SUB, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ripple(round(c, SURFACE_TINT, 11), 0x14000000));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static TextView outlineButton(Context c, String label) {
        TextView tv = text(c, label, 13.5f, TEXT_SUB, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ripple(round(c, SURFACE, 11, STROKE_STRONG, 1), 0x14000000));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static TextView dangerButton(Context c, String label) {
        TextView tv = text(c, label, 13.5f, WARN, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ripple(round(c, WARN_SOFT, 11), 0x18E5484D));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static LinearLayout iconTextButton(Context c, int iconType, String label, int fg, int fill, int strokeColor, float radiusDp, int heightDp) {
        LinearLayout box = row(c);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        box.setBackground(ripple(round(c, fill, radiusDp, strokeColor, strokeColor == 0 ? 0 : 1), 0x16000000));
        box.setClickable(true);
        box.setFocusable(true);
        KkIconView iv = new KkIconView(c, iconType, fg);
        int is = 15;
        box.addView(iv, new LinearLayout.LayoutParams(dp(c, is), dp(c, is)));
        TextView tv = text(c, label, 12.5f, fg, true);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 5);
        box.addView(tv, lp);
        box.setMinimumHeight(dp(c, heightDp));
        return box;
    }

    /** 紧凑快捷磁贴：28dp 图标 + 单行短标签，用于首页 4 列快捷入口。 */
    static LinearLayout compactQuickTile(Context c, int iconType, int iconBg, int iconFg, String label) {
        LinearLayout box = column(c);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(ripple(round(c, SURFACE, 11, STROKE, 1), 0x12000000));
        box.setPadding(dp(c, 4), dp(c, 8), dp(c, 4), dp(c, 7));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        FrameLayout badge = iconBadge(c, iconType, iconBg, iconFg, 28, 9);
        box.addView(badge, new LinearLayout.LayoutParams(dp(c, 28), dp(c, 28)));
        TextView t = text(c, label, 10.5f, TEXT_SUB, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams tlp = lpMatchWrap();
        tlp.topMargin = dp(c, 5);
        box.addView(t, tlp);
        return box;
    }

    static LinearLayout iconAction(Context c, int iconType, int iconBg, int iconFg, String title, String sub) {
        LinearLayout box = column(c);
        box.setBackground(ripple(round(c, SURFACE_SOFT, 12, STROKE, 1), 0x14000000));
        box.setPadding(dp(c, 9), dp(c, 9), dp(c, 9), dp(c, 9));
        box.setClickable(true);
        box.setFocusable(true);
        FrameLayout badge = iconBadge(c, iconType, iconBg, iconFg, 28, 9);
        box.addView(badge, new LinearLayout.LayoutParams(dp(c, 28), dp(c, 28)));
        TextView t = text(c, title, 12.5f, TEXT, true);
        LinearLayout.LayoutParams tlp = lpMatchWrap();
        tlp.topMargin = dp(c, 6);
        box.addView(t, tlp);
        if (!TextUtils.isEmpty(sub)) {
            TextView s = text(c, sub, 10.5f, TEXT_DIM, false);
            s.setMaxLines(2);
            s.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = lpMatchWrap();
            slp.topMargin = dp(c, 2);
            box.addView(s, slp);
        }
        return box;
    }

    // ------------------------------------------------------------------
    // 列表
    // ------------------------------------------------------------------

    /** 带左侧圆角图标、标题/副标题、右侧说明与箭头的可点击行（紧凑 46dp）。 */
    static LinearLayout actionRow(Context c, int iconType, int iconBg, int iconFg,
                                  String title, String subtitle, String trailing, boolean chevron, boolean danger) {
        LinearLayout r = row(c);
        r.setBackground(ripple(round(c, SURFACE, 0), 0x0F000000));
        r.setPadding(dp(c, 12), dp(c, 8.5f), dp(c, 11), dp(c, 8.5f));
        r.setClickable(true);
        r.setFocusable(true);
        r.setMinimumHeight(dp(c, 46));

        FrameLayout badge = iconBadge(c, iconType, iconBg, iconFg, 30, 10);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(c, 30), dp(c, 30));
        blp.rightMargin = dp(c, 10);
        r.addView(badge, blp);

        LinearLayout texts = column(c);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = text(c, title, 13.5f, danger ? WARN : TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView s = text(c, subtitle, 11.5f, TEXT_DIM, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = lpMatchWrap();
            slp.topMargin = dp(c, 2);
            texts.addView(s, slp);
        }
        r.addView(texts);

        if (!TextUtils.isEmpty(trailing)) {
            TextView tv = text(c, trailing, 11.5f, TEXT_DIM, false);
            tv.setSingleLine(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(c, 6);
            r.addView(tv, tlp);
        }
        if (chevron) {
            KkIconView iv = new KkIconView(c, KkIconView.CHEVRON_RIGHT, 0xFFB2BAC8);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16));
            clp.leftMargin = dp(c, 2);
            r.addView(iv, clp);
        }
        return r;
    }

    /** 无图标的信息键值行：左侧标签、右侧值。 */
    static LinearLayout infoRow(Context c, String label, TextView valueView) {
        LinearLayout r = row(c);
        r.setPadding(0, dp(c, 5), 0, dp(c, 5));
        TextView l = text(c, label, 12.5f, TEXT_SUB, false);
        r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(valueView);
        return r;
    }

    static TextView valueText(Context c, String value) {
        TextView tv = text(c, value, 12.5f, TEXT, true);
        tv.setGravity(Gravity.END);
        tv.setSingleLine(false);
        return tv;
    }

    /** 顶部/底部安全区之外统一页面头部：紧凑标题 + 副标题。 */
    static LinearLayout pageHeader(Context c, String title, String subtitle) {
        LinearLayout box = column(c);
        TextView t = text(c, title, 21, TEXT, true);
        t.setLetterSpacing(0.01f);
        box.addView(t);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView s = text(c, subtitle, 11.5f, TEXT_DIM, false);
            LinearLayout.LayoutParams slp = lpMatchWrap();
            slp.topMargin = dp(c, 3);
            box.addView(s, slp);
        }
        return box;
    }
}
