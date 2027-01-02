package com.schvinkk.kkgo.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * KK Go 手机版统一浅色弹窗：白色大圆角卡片 + 顶部指示条 + 蓝色主按钮 + 浅灰次按钮，
 * 与主界面的 HyperOS 浅色设计系统保持一致。
 */
final class KkDialog {

    private static final int SURFACE = 0xFFFFFFFF;
    private static final int STROKE = 0xFFE7ECF3;
    private static final int TEXT = 0xFF172033;
    private static final int TEXT_DIM = 0xFF5C687C;
    private static final int TEXT_SUB = 0xFF8B95A7;
    private static final int ACCENT = 0xFF3482FF;
    private static final int WARN = 0xFFE5484D;

    interface OnText {
        void onText(String value);
    }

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
            root.setPadding(KkUi.dialogHorizontalPadding(a), dp(a, 14), KkUi.dialogHorizontalPadding(a), dp(a, 14));

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(SURFACE);
            bg.setCornerRadius(dp(a, 16));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 14));
            card.setElevation(dp(a, 10));

            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(0xFFDDE3ED);
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(a, 8);
            card.addView(handle, hlp);

            if (!TextUtils.isEmpty(title)) {
                TextView tvTitle = new TextView(a);
                tvTitle.setText(title);
                tvTitle.setTextColor(TEXT);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tvTitle.setGravity(Gravity.START);
                card.addView(tvTitle, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            if (!TextUtils.isEmpty(message)) {
                TextView tvMsg = new TextView(a);
                tvMsg.setText(message);
                tvMsg.setTextColor(TEXT_DIM);
                tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
                tvMsg.setLineSpacing(dp(a, 2), 1.1f);
                tvMsg.setTextIsSelectable(true);
                MaxHeightScrollView sv = new MaxHeightScrollView(a, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.46f));
                sv.setFillViewport(true);
                sv.setVerticalScrollBarEnabled(false);
                int sp = dp(a, 12);
                sv.setPadding(0, sp, 0, 0);
                sv.addView(tvMsg, new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                card.addView(sv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            if (!TextUtils.isEmpty(primary)) {
                TextView btn = new TextView(a);
                btn.setText(primary);
                btn.setTextColor(Color.WHITE);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                btn.setGravity(Gravity.CENTER);
                btn.setClickable(true);
                btn.setFocusable(true);
                btn.setBackground(ripple(round(a, ACCENT, 12), 0x33FFFFFF));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 42));
                lp.topMargin = dp(a, 14);
                card.addView(btn, lp);
                btn.setOnClickListener(v -> {
                    dismissQuietly(dialog);
                    if (onPrimary != null) onPrimary.run();
                });
            }

            boolean hasSecondary = !TextUtils.isEmpty(secondary);
            boolean hasNeutral = !TextUtils.isEmpty(neutral);
            if (hasSecondary || hasNeutral) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(a, 8);
                card.addView(row, rlp);

                if (hasNeutral) {
                    TextView nb = pillButton(a, neutral, 0xFF3D4A5F, 0xFFF2F4F8);
                    nb.setOnClickListener(v -> {
                        dismissQuietly(dialog);
                        if (onNeutral != null) onNeutral.run();
                    });
                    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(a, 38), 1f);
                    if (hasSecondary) nlp.rightMargin = dp(a, 8);
                    row.addView(nb, nlp);
                }
                if (hasSecondary) {
                    TextView sb = pillButton(a, secondary, 0xFF3D4A5F, 0xFFF2F4F8);
                    sb.setOnClickListener(v -> {
                        dismissQuietly(dialog);
                        if (onSecondary != null) onSecondary.run();
                    });
                    row.addView(sb, new LinearLayout.LayoutParams(0, dp(a, 38), 1f));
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
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                try {
                    w.setWindowAnimations(android.R.style.Animation_Dialog);
                } catch (Exception ignored) {
                }
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            try {
                Toast.makeText(a, (title == null ? "" : title + "：") + message, Toast.LENGTH_LONG).show();
            } catch (Exception ignored) {
            }
        }
    }

    /** 单行输入弹窗（新建文件夹、重命名等）。 */
    static void prompt(final Activity a, String title, String message, String initial, String hint,
                       final String positive, final OnText onPositive) {
        if (a == null || a.isFinishing()) return;
        try {
            final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(a);
            root.setPadding(KkUi.dialogHorizontalPadding(a), dp(a, 14), KkUi.dialogHorizontalPadding(a), dp(a, 14));
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(SURFACE);
            bg.setCornerRadius(dp(a, 16));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 14));
            card.setElevation(dp(a, 10));

            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(0xFFDDE3ED);
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(a, 8);
            card.addView(handle, hlp);

            TextView tvTitle = new TextView(a);
            tvTitle.setText(title);
            tvTitle.setTextColor(TEXT);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
            tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            card.addView(tvTitle);

            if (!TextUtils.isEmpty(message)) {
                TextView tvMsg = new TextView(a);
                tvMsg.setText(message);
                tvMsg.setTextColor(TEXT_SUB);
                tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                tvMsg.setLineSpacing(dp(a, 2), 1.1f);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = dp(a, 7);
                card.addView(tvMsg, mlp);
            }

            final EditText input = new EditText(a);
            input.setText(initial == null ? "" : initial);
            input.setHint(hint == null ? "" : hint);
            input.setHintTextColor(0xFFA7B0BF);
            input.setTextColor(TEXT);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setBackground(round(a, 0xFFF6F8FB, 11, 0xFFE3E9F1, 1));
            input.setPadding(dp(a, 12), dp(a, 9), dp(a, 12), dp(a, 9));
            input.setSelection(input.getText().length());
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ilp.topMargin = dp(a, 12);
            card.addView(input, ilp);

            TextView btn = new TextView(a);
            btn.setText(positive == null ? "确定" : positive);
            btn.setTextColor(Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            btn.setGravity(Gravity.CENTER);
            btn.setClickable(true);
            btn.setBackground(ripple(round(a, ACCENT, 12), 0x33FFFFFF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 42));
            lp.topMargin = dp(a, 14);
            card.addView(btn, lp);

            TextView cancel = pillButton(a, "取消", 0xFF3D4A5F, 0xFFF2F4F8);
            cancel.setOnClickListener(v -> dismissQuietly(dialog));
            LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 38));
            clp2.topMargin = dp(a, 8);
            card.addView(cancel, clp2);

            btn.setOnClickListener(v -> {
                String val = input.getText() == null ? "" : input.getText().toString().trim();
                dismissQuietly(dialog);
                if (onPositive != null) onPositive.onText(val);
            });
            cancel.setOnClickListener(v -> dismissQuietly(dialog));

            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.CENTER;
            root.addView(card, clp);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                try {
                    w.setWindowAnimations(android.R.style.Animation_Dialog);
                } catch (Exception ignored) {
                }
            }
            dialog.setOnShowListener(d -> {
                try {
                    input.requestFocus();
                    InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                } catch (Exception ignored) {
                }
            });
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            try {
                Toast.makeText(a, "无法打开输入框：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
            }
        }
    }

    /** 多行文本弹窗（导入/导出 JSON、长提示词粘贴）。 */
    static void showText(final Activity a, String title, String message, String initial, String hint,
                         final String positive, final OnText onPositive) {
        if (a == null || a.isFinishing()) return;
        try {
            final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(a);
            root.setPadding(KkUi.dialogHorizontalPadding(a), dp(a, 14), KkUi.dialogHorizontalPadding(a), dp(a, 14));
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(SURFACE);
            bg.setCornerRadius(dp(a, 16));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 14));
            card.setElevation(dp(a, 10));

            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(0xFFDDE3ED);
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(a, 8);
            card.addView(handle, hlp);

            TextView tvTitle = new TextView(a);
            tvTitle.setText(title);
            tvTitle.setTextColor(TEXT);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
            tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            card.addView(tvTitle);

            if (!TextUtils.isEmpty(message)) {
                TextView tvMsg = new TextView(a);
                tvMsg.setText(message);
                tvMsg.setTextColor(TEXT_SUB);
                tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                tvMsg.setLineSpacing(dp(a, 2), 1.1f);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = dp(a, 7);
                card.addView(tvMsg, mlp);
            }

            final EditText input = new EditText(a);
            input.setText(initial == null ? "" : initial);
            input.setHint(hint == null ? "" : hint);
            input.setHintTextColor(0xFFA7B0BF);
            input.setTextColor(TEXT);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            input.setMinLines(5);
            input.setMaxLines(9);
            input.setGravity(Gravity.TOP | Gravity.START);
            input.setBackground(round(a, 0xFFF6F8FB, 11, 0xFFE3E9F1, 1));
            input.setPadding(dp(a, 12), dp(a, 9), dp(a, 12), dp(a, 9));
            input.setVerticalScrollBarEnabled(true);
            if (initial != null && !initial.isEmpty()) input.setSelection(input.getText().length());
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ilp.topMargin = dp(a, 12);
            card.addView(input, ilp);

            TextView btn = new TextView(a);
            btn.setText(positive == null ? "确定" : positive);
            btn.setTextColor(Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            btn.setGravity(Gravity.CENTER);
            btn.setClickable(true);
            btn.setBackground(ripple(round(a, ACCENT, 12), 0x33FFFFFF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 42));
            lp.topMargin = dp(a, 14);
            card.addView(btn, lp);

            TextView cancel = pillButton(a, "取消", 0xFF3D4A5F, 0xFFF2F4F8);
            LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 38));
            clp2.topMargin = dp(a, 8);
            card.addView(cancel, clp2);

            btn.setOnClickListener(v -> {
                String val = input.getText() == null ? "" : input.getText().toString().trim();
                dismissQuietly(dialog);
                if (onPositive != null) onPositive.onText(val);
            });
            cancel.setOnClickListener(v -> dismissQuietly(dialog));

            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.CENTER;
            root.addView(card, clp);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                try {
                    w.setWindowAnimations(android.R.style.Animation_Dialog);
                } catch (Exception ignored) {
                }
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            try {
                Toast.makeText(a, "无法打开输入框：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
            }
        }
    }

    /** 引擎日志弹窗：等宽字体 + 可选中复制 + 「复制日志」按钮。 */
    static void showLog(final Activity a, String title, String subtitle, final String logText) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(a);
        root.setPadding(KkUi.dialogWideHorizontalPadding(a), dp(a, 24), KkUi.dialogWideHorizontalPadding(a), dp(a, 24));

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(dp(a, 24));
        bg.setStroke(dp(a, 1), STROKE);
        card.setBackground(bg);
        card.setPadding(dp(a, 20), dp(a, 12), dp(a, 20), dp(a, 18));
        card.setElevation(dp(a, 18));

        View handle = new View(a);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(0xFFDDE3ED);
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
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(tvTitle);

        TextView tvSub = new TextView(a);
        tvSub.setText(subtitle == null ? "" : subtitle);
        tvSub.setTextColor(TEXT_SUB);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(a, 5);
        card.addView(tvSub, slp);

        FrameLayout logBox = new FrameLayout(a);
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(0xFFF6F8FB);
        lbg.setCornerRadius(dp(a, 11));
        lbg.setStroke(dp(a, 1), 0xFFE8ECF3);
        logBox.setBackground(lbg);
        int pad = dp(a, 10);

        final String body = TextUtils.isEmpty(logText) ? "暂无日志。启动一次本机引擎后这里会显示解包器 / proot / DSH 的完整输出。" : logText;
        TextView tv = new TextView(a);
        tv.setText(body);
        tv.setTextColor(0xFF26324A);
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
        llp.topMargin = dp(a, 10);
        card.addView(logBox, llp);

        TextView copyBtn = new TextView(a);
        copyBtn.setText("复制日志");
        copyBtn.setTextColor(Color.WHITE);
        copyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        copyBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copyBtn.setGravity(Gravity.CENTER);
        copyBtn.setClickable(true);
        copyBtn.setBackground(ripple(round(a, ACCENT, 12), 0x33FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 42));
        lp.topMargin = dp(a, 14);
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

        TextView closeBtn = pillButton(a, "关闭", 0xFF3D4A5F, 0xFFF2F4F8);
        closeBtn.setOnClickListener(v -> dismissQuietly(dialog));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 38));
        clp2.topMargin = dp(a, 8);
        card.addView(closeBtn, clp2);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        root.addView(card, clp);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setDimAmount(0.42f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            try {
                w.setWindowAnimations(android.R.style.Animation_Dialog);
            } catch (Exception ignored) {
            }
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
    }

    /** 图片预览弹窗：自适应缩放，点击「关闭」返回文件列表。 */
    static void showImage(final Activity a, String title, String subtitle, final Bitmap bitmap) {
        if (a == null || a.isFinishing() || bitmap == null) return;
        try {
            final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(a);
            root.setPadding(KkUi.dialogWideHorizontalPadding(a), dp(a, 16), KkUi.dialogWideHorizontalPadding(a), dp(a, 16));

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(SURFACE);
            bg.setCornerRadius(dp(a, 16));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 12));
            card.setElevation(dp(a, 10));

            TextView tvTitle = new TextView(a);
            tvTitle.setText(title == null ? "图片预览" : title);
            tvTitle.setTextColor(TEXT);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tvTitle.setSingleLine(true);
            tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            card.addView(tvTitle);

            if (!TextUtils.isEmpty(subtitle)) {
                TextView tvSub = new TextView(a);
                tvSub.setText(subtitle);
                tvSub.setTextColor(TEXT_SUB);
                tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
                tvSub.setPadding(0, dp(a, 4), 0, dp(a, 8));
                card.addView(tvSub);
            }

            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(round(a, 0xFFF6F8FB, 10));
            iv.setImageBitmap(bitmap);
            int screenH = a.getResources().getDisplayMetrics().heightPixels;
            int maxH = Math.max(dp(a, 220), (int) (screenH * 0.52f));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            iv.setMaxHeight(maxH);
            card.addView(iv, ilp);

            TextView closeBtn = pillButton(a, "关闭", 0xFF3D4A5F, 0xFFF2F4F8);
            closeBtn.setOnClickListener(v -> dismissQuietly(dialog));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 38));
            clp.topMargin = dp(a, 10);
            card.addView(closeBtn, clp);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER;
            root.addView(card, lp);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            Toast.makeText(a, "无法预览图片：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /** 紧凑底部操作列表：标题 + 说明 + 若干操作行 + 取消。用于文件管理等多操作场景。 */
    static void showMenu(final Activity a, String title, String info,
                         final String[] labels, final Runnable[] actions, int dangerIndex) {
        if (a == null || a.isFinishing() || labels == null || labels.length == 0) return;
        try {
            final Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            FrameLayout root = new FrameLayout(a);
            root.setPadding(KkUi.dialogHorizontalPadding(a), dp(a, 16), KkUi.dialogHorizontalPadding(a), dp(a, 16));

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(SURFACE);
            bg.setCornerRadius(dp(a, 16));
            bg.setStroke(dp(a, 1), STROKE);
            card.setBackground(bg);
            card.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 12));
            card.setElevation(dp(a, 10));

            if (!TextUtils.isEmpty(title)) {
                TextView tvTitle = new TextView(a);
                tvTitle.setText(title);
                tvTitle.setTextColor(TEXT);
                tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tvTitle.setSingleLine(true);
                tvTitle.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(tvTitle);
            }
            if (!TextUtils.isEmpty(info)) {
                TextView tvInfo = new TextView(a);
                tvInfo.setText(info);
                tvInfo.setTextColor(TEXT_SUB);
                tvInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                tvInfo.setLineSpacing(dp(a, 2), 1.08f);
                tvInfo.setPadding(0, dp(a, 5), 0, dp(a, 6));
                card.addView(tvInfo);
            }

            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                if (i > 0) {
                    View line = new View(a);
                    line.setBackgroundColor(0xFFEEF1F6);
                    card.addView(line, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 0.6f))));
                }
                TextView row = new TextView(a);
                row.setText(labels[i] == null ? "" : labels[i]);
                boolean danger = i == dangerIndex;
                row.setTextColor(danger ? WARN : TEXT);
                row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
                row.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setSingleLine(true);
                row.setClickable(true);
                row.setFocusable(true);
                row.setBackground(ripple(round(a, 0xFFF7F9FC, 9), 0x14000000));
                row.setPadding(dp(a, 10), 0, dp(a, 10), 0);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 40));
                if (i == 0) rlp.topMargin = dp(a, 2);
                if (i == labels.length - 1) rlp.bottomMargin = dp(a, 6);
                card.addView(row, rlp);
                row.setOnClickListener(v -> {
                    dismissQuietly(dialog);
                    if (actions != null && idx < actions.length && actions[idx] != null) actions[idx].run();
                });
            }

            TextView cancel = pillButton(a, "取消", 0xFF3D4A5F, 0xFFF2F4F8);
            cancel.setOnClickListener(v -> dismissQuietly(dialog));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 38));
            clp.topMargin = dp(a, 6);
            card.addView(cancel, clp);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            root.addView(card, lp);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawableResource(android.R.color.transparent);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                w.setDimAmount(0.42f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                try {
                    w.setWindowAnimations(android.R.style.Animation_Dialog);
                } catch (Exception ignored) {
                }
            }
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
        } catch (Exception e) {
            try {
                Toast.makeText(a, "无法打开操作列表：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
            }
        }
    }

    private static TextView pillButton(Activity a, String text, int fg, int fill) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(ripple(round(a, fill, 11), 0x16000000));
        return b;
    }

    private static GradientDrawable round(Context c, int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    private static GradientDrawable round(Context c, int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = round(c, fill, radiusDp);
        g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    private static RippleDrawable ripple(GradientDrawable base, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, null);
    }

    private static void dismissQuietly(Dialog d) {
        try {
            if (d != null && d.isShowing()) d.dismiss();
        } catch (Exception ignored) {
        }
    }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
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
