package com.schvinkk.kkgo.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * KK Go 手机版统一风格弹窗：深色渐变大圆角卡片 + 顶部指示条 + 主按钮渐变胶囊 + 描边次按钮。
 * 替代系统默认 AlertDialog（大白/黑框、按钮挤成一排的“生硬”观感），所有页面共用同一套视觉与动效。
 */
final class KkDialog {

    private static final int CARD_TOP = 0xFF1A2450;
    private static final int CARD_BOTTOM = 0xFF101731;
    private static final int STROKE = 0xFF33427F;
    private static final int TEXT = 0xFFF2F5FF;
    private static final int TEXT_DIM = 0xFFC0CBEF;
    private static final int ACCENT = 0xFF6D6BFF;
    private static final int ACCENT2 = 0xFF8B5CF6;
    private static final int WARN = 0xFFFF6B6B;

    private KkDialog() {
    }

    static void alert(Activity a, String title, String message, String positive, Runnable onPositive) {
        show(a, title, message, 0, positive, onPositive, null, null, null, null);
    }

    static void show(Activity a, String title, String message,
                     String primary, Runnable onPrimary,
                     String secondary, Runnable onSecondary,
                     String neutral, Runnable onNeutral) {
        show(a, title, message, 0, primary, onPrimary, secondary, onSecondary, neutral, onNeutral);
    }

    private static void show(final Activity a, String title, String message, int accentColor,
                             final String primary, final Runnable onPrimary,
                             final String secondary, final Runnable onSecondary,
                             final String neutral, final Runnable onNeutral) {
        if (a == null || a.isFinishing()) return;
        try {
            final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(a);
            root.setPadding(dp(a, 22), dp(a, 24), dp(a, 22), dp(a, 24));

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{CARD_TOP, CARD_BOTTOM});
            bg.setCornerRadius(dp(a, 24));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 20), dp(a, 14), dp(a, 20), dp(a, 18));
            card.setElevation(dp(a, 16));

            // 顶部小指示条
            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(0xFF3D4C9A);
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(a, 14);
            card.addView(handle, hlp);

            if (!TextUtils.isEmpty(title)) {
                TextView tvTitle = new TextView(a);
                tvTitle.setText(title);
                tvTitle.setTextColor(TEXT);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setGravity(Gravity.START);
                card.addView(tvTitle, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            if (!TextUtils.isEmpty(message)) {
                TextView tvMsg = new TextView(a);
                tvMsg.setText(message);
                tvMsg.setTextColor(TEXT_DIM);
                tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvMsg.setLineSpacing(dp(a, 3), 1.12f);
                tvMsg.setTextIsSelectable(true);
                MaxHeightScrollView sv = new MaxHeightScrollView(a, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.46f));
                sv.setFillViewport(true);
                sv.setVerticalScrollBarEnabled(false);
                int sp = dp(a, 14);
                sv.setPadding(0, sp, 0, 0);
                sv.addView(tvMsg, new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                card.addView(sv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            // 主按钮：渐变胶囊
            if (!TextUtils.isEmpty(primary)) {
                TextView btn = new TextView(a);
                btn.setText(primary);
                btn.setTextColor(Color.WHITE);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                btn.setTypeface(Typeface.DEFAULT_BOLD);
                btn.setGravity(Gravity.CENTER);
                btn.setClickable(true);
                btn.setFocusable(true);
                btn.setBackground(ripple(a, gradient(a, dp(a, 16)), 0x33FFFFFF));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48));
                lp.topMargin = dp(a, 20);
                card.addView(btn, lp);
                btn.setOnClickListener(v -> {
                    dismissQuietly(dialog);
                    if (onPrimary != null) onPrimary.run();
                });
            }

            // 次按钮行：中性 + 取消/次操作
            boolean hasSecondary = !TextUtils.isEmpty(secondary);
            boolean hasNeutral = !TextUtils.isEmpty(neutral);
            if (hasSecondary || hasNeutral) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(a, 10);
                card.addView(row, rlp);

                if (hasNeutral) {
                    TextView nb = pillButton(a, neutral, 0xFFB9C3E8, 0xFF141C3E, 0xFF2A3566);
                    nb.setOnClickListener(v -> {
                        dismissQuietly(dialog);
                        if (onNeutral != null) onNeutral.run();
                    });
                    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(a, 44), 1f);
                    if (hasSecondary) nlp.rightMargin = dp(a, 10);
                    row.addView(nb, nlp);
                }
                if (hasSecondary) {
                    TextView sb = pillButton(a, secondary, 0xFFD5DCFF, 0xFF182148, STROKE);
                    sb.setOnClickListener(v -> {
                        dismissQuietly(dialog);
                        if (onSecondary != null) onSecondary.run();
                    });
                    row.addView(sb, new LinearLayout.LayoutParams(0, dp(a, 44), 1f));
                }
            }

            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.CENTER;
            root.addView(card, clp);
            dialog.setContentView(root);

            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setDimAmount(0.72f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                try {
                    w.setWindowAnimations(android.R.style.Animation_Dialog);
                } catch (Exception ignored) {
                }
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            // 弹窗异常不能影响主流程：退化为 Toast 提示
            try {
                Toast.makeText(a, (title == null ? "" : title + "：") + message, Toast.LENGTH_LONG).show();
            } catch (Exception ignored) {
            }
        }
    }

    /** 引擎日志弹窗：等宽字体 + 可选中复制 + 「复制日志」按钮。 */
    static void showLog(final Activity a, String title, String subtitle, final String logText) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(a);
        root.setPadding(dp(a, 22), dp(a, 24), dp(a, 22), dp(a, 24));

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{CARD_TOP, CARD_BOTTOM});
        bg.setCornerRadius(dp(a, 24));
        bg.setStroke(dp(a, 1), STROKE);
        card.setBackground(bg);
        card.setPadding(dp(a, 20), dp(a, 14), dp(a, 20), dp(a, 18));
        card.setElevation(dp(a, 16));

        View handle = new View(a);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(0xFF3D4C9A);
        hb.setCornerRadius(dp(a, 2));
        handle.setBackground(hb);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(a, 14);
        card.addView(handle, hlp);

        TextView tvTitle = new TextView(a);
        tvTitle.setText(title);
        tvTitle.setTextColor(TEXT);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(tvTitle);

        TextView tvSub = new TextView(a);
        tvSub.setText(subtitle == null ? "" : subtitle);
        tvSub.setTextColor(0xFF8C9AD0);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(a, 5);
        card.addView(tvSub, slp);

        // 代码/日志区域
        FrameLayout logBox = new FrameLayout(a);
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(0xFF080D20);
        lbg.setCornerRadius(dp(a, 14));
        lbg.setStroke(dp(a, 1), 0xFF1E2A58);
        logBox.setBackground(lbg);
        int pad = dp(a, 12);

        final String body = TextUtils.isEmpty(logText) ? "暂无日志。启动一次本机引擎后这里会显示解包器 / proot / DSH 的完整输出。" : logText;
        TextView tv = new TextView(a);
        tv.setText(body);
        tv.setTextColor(0xFFD5DCFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setLineSpacing(dp(a, 2), 1.08f);
        tv.setTextIsSelectable(true);
        tv.setPadding(pad, pad, pad, pad);

        MaxHeightScrollView sv = new MaxHeightScrollView(a, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.44f));
        sv.setVerticalScrollBarEnabled(true);
        sv.addView(tv, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logBox.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(a, 14);
        card.addView(logBox, llp);

        TextView copyBtn = new TextView(a);
        copyBtn.setText("复制日志");
        copyBtn.setTextColor(Color.WHITE);
        copyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        copyBtn.setTypeface(Typeface.DEFAULT_BOLD);
        copyBtn.setGravity(Gravity.CENTER);
        copyBtn.setClickable(true);
        copyBtn.setBackground(ripple(a, gradient(a, dp(a, 16)), 0x33FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 48));
        lp.topMargin = dp(a, 18);
        card.addView(copyBtn, lp);
        copyBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("KK Go 引擎日志", body));
                    Toast.makeText(a, "已复制引擎日志", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception ignored) {
            }
        });

        TextView closeBtn = pillButton(a, "关闭", 0xFFD5DCFF, 0xFF182148, STROKE);
        closeBtn.setOnClickListener(v -> dismissQuietly(dialog));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44));
        clp2.topMargin = dp(a, 10);
        card.addView(closeBtn, clp2);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        root.addView(card, clp);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setDimAmount(0.72f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            try {
                w.setWindowAnimations(android.R.style.Animation_Dialog);
            } catch (Exception ignored) {
            }
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
    }

    private static TextView pillButton(Activity a, String text, int fg, int fill, int stroke) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(a, 14));
        g.setStroke(dp(a, 1), stroke);
        b.setBackground(ripple(a, g, 0x22FFFFFF));
        return b;
    }

    private static GradientDrawable gradient(Activity a, int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{ACCENT, ACCENT2});
        g.setCornerRadius(radius);
        return g;
    }

    private static RippleDrawable ripple(Activity a, GradientDrawable base, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, null);
    }

    private static void dismissQuietly(Dialog d) {
        try {
            if (d != null && d.isShowing()) d.dismiss();
        } catch (Exception ignored) {
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxHeight;

        MaxHeightScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int capped = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, capped);
        }
    }
}
