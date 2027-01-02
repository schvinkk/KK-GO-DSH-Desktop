package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * KK Go 轻量线性图标：用 Canvas 直接绘制 24×24 网格描边图标，
 * 风格对齐桌面端 HyperOS 的细线条图标，不依赖 emoji 或第三方图标库。
 */
final class KkIconView extends View {

    static final int CHAT = 1;
    static final int CPU = 2;
    static final int FOLDER = 3;
    static final int SETTINGS = 4;
    static final int REFRESH = 5;
    static final int PLUS = 6;
    static final int PLAY = 7;
    static final int STOP = 8;
    static final int DOWNLOAD = 9;
    static final int UPLOAD = 10;
    static final int TERMINAL = 11;
    static final int SHIELD = 12;
    static final int BATTERY = 13;
    static final int TRASH = 14;
    static final int CHEVRON_LEFT = 15;
    static final int CHEVRON_RIGHT = 16;
    static final int CHECK = 17;
    static final int WARN = 18;
    static final int CLOSE = 19;
    static final int COPY = 20;
    static final int FILE = 21;
    static final int FILE_TEXT = 22;
    static final int MORE = 23;
    static final int STORAGE = 24;
    static final int DEVICE = 25;
    static final int INFO = 26;
    static final int CLOCK = 27;
    static final int PAPERCLIP = 28;
    static final int FOLDER_PLUS = 29;
    static final int SWAP = 30;
    static final int DELETE_FILE = 31;
    static final int SHARE = 32;
    static final int BACKUP = 33;
    static final int LAN = 34;
    static final int DIAG = 35;
    static final int GLOBE = 36;
    static final int STAR = 37;
    static final int EDIT = 38;
    static final int IMPORT = 39;
    static final int EXPORT = 40;
    static final int BOLT = 41;
    static final int STAR_FILLED = 42;
    static final int CAMERA = 43;

    private int icon;
    private int color;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    KkIconView(Context context, int icon, int color) {
        super(context);
        this.icon = icon;
        this.color = color;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        setWillNotDraw(false);
    }

    void setIcon(int icon) {
        if (this.icon != icon) {
            this.icon = icon;
            invalidate();
        }
    }

    void setIconColor(int color) {
        if (this.color != color) {
            this.color = color;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int def = Math.round(24 * getResources().getDisplayMetrics().density);
        int w = resolveSize(def, widthMeasureSpec);
        int h = resolveSize(def, heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h) / 24f;
        if (s <= 0) return;
        canvas.save();
        canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f);
        canvas.scale(s, s);
        paint.setColor(color);
        paint.setStrokeWidth(1.75f);
        paint.setStyle(Paint.Style.STROKE);
        path.reset();
        rect.setEmpty();

        switch (icon) {
            case CHAT:
                rect.set(3.8f, 4.8f, 20.2f, 16.2f);
                canvas.drawRoundRect(rect, 4.2f, 4.2f, paint);
                path.moveTo(8.2f, 16.4f);
                path.lineTo(8.2f, 20.2f);
                path.lineTo(12.8f, 16.4f);
                canvas.drawPath(path, paint);
                canvas.drawLine(8f, 9.2f, 16f, 9.2f, paint);
                canvas.drawLine(8f, 12.4f, 13.2f, 12.4f, paint);
                break;
            case CPU:
                rect.set(6.8f, 6.8f, 17.2f, 17.2f);
                canvas.drawRoundRect(rect, 2.5f, 2.5f, paint);
                rect.set(10.1f, 10.1f, 13.9f, 13.9f);
                canvas.drawRoundRect(rect, 1.0f, 1.0f, paint);
                for (float p = 9f; p <= 15.1f; p += 3f) {
                    canvas.drawLine(p, 3.8f, p, 6.8f, paint);
                    canvas.drawLine(p, 17.2f, p, 20.2f, paint);
                    canvas.drawLine(3.8f, p, 6.8f, p, paint);
                    canvas.drawLine(17.2f, p, 20.2f, p, paint);
                }
                break;
            case FOLDER:
                path.moveTo(3.5f, 8.2f);
                path.quadTo(3.5f, 6.4f, 5.3f, 6.4f);
                path.lineTo(9.0f, 6.4f);
                path.lineTo(11.0f, 8.4f);
                path.lineTo(18.7f, 8.4f);
                path.quadTo(20.5f, 8.4f, 20.5f, 10.2f);
                path.lineTo(20.5f, 17.3f);
                path.quadTo(20.5f, 19.1f, 18.7f, 19.1f);
                path.lineTo(5.3f, 19.1f);
                path.quadTo(3.5f, 19.1f, 3.5f, 17.3f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            case SETTINGS:
                canvas.drawLine(4f, 7f, 20f, 7f, paint);
                canvas.drawLine(4f, 12f, 20f, 12f, paint);
                canvas.drawLine(4f, 17f, 20f, 17f, paint);
                canvas.drawCircle(9f, 7f, 2.1f, paint);
                canvas.drawCircle(15f, 12f, 2.1f, paint);
                canvas.drawCircle(7.5f, 17f, 2.1f, paint);
                break;
            case REFRESH:
                rect.set(4.6f, 4.6f, 19.4f, 19.4f);
                canvas.drawArc(rect, -48f, 286f, false, paint);
                path.moveTo(19.3f, 4.6f);
                path.lineTo(19.4f, 9.0f);
                path.lineTo(15.0f, 8.9f);
                canvas.drawPath(path, paint);
                break;
            case PLUS:
                canvas.drawLine(12f, 5f, 12f, 19f, paint);
                canvas.drawLine(5f, 12f, 19f, 12f, paint);
                break;
            case PLAY:
                paint.setStyle(Paint.Style.FILL);
                path.moveTo(8.2f, 5.4f);
                path.lineTo(19.0f, 12f);
                path.lineTo(8.2f, 18.6f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            case STOP:
                paint.setStyle(Paint.Style.FILL);
                rect.set(6.8f, 6.8f, 17.2f, 17.2f);
                canvas.drawRoundRect(rect, 2.6f, 2.6f, paint);
                break;
            case DOWNLOAD:
                canvas.drawLine(12f, 4f, 12f, 15f, paint);
                path.moveTo(7.2f, 10.4f);
                path.lineTo(12f, 15.2f);
                path.lineTo(16.8f, 10.4f);
                canvas.drawPath(path, paint);
                canvas.drawLine(5f, 19.5f, 19f, 19.5f, paint);
                break;
            case UPLOAD:
                canvas.drawLine(12f, 15.5f, 12f, 4.6f, paint);
                path.moveTo(7.2f, 9.4f);
                path.lineTo(12f, 4.6f);
                path.lineTo(16.8f, 9.4f);
                canvas.drawPath(path, paint);
                canvas.drawLine(5f, 19.5f, 19f, 19.5f, paint);
                break;
            case TERMINAL:
                rect.set(3.2f, 4.8f, 20.8f, 19.2f);
                canvas.drawRoundRect(rect, 3.2f, 3.2f, paint);
                path.moveTo(7.2f, 9.4f);
                path.lineTo(10.4f, 12f);
                path.lineTo(7.2f, 14.6f);
                canvas.drawPath(path, paint);
                canvas.drawLine(12.8f, 15f, 16.8f, 15f, paint);
                break;
            case SHIELD:
                path.moveTo(12f, 3.2f);
                path.lineTo(19.2f, 6f);
                path.lineTo(19.2f, 12.2f);
                path.cubicTo(19.2f, 16.2f, 15.8f, 19.4f, 12f, 20.8f);
                path.cubicTo(8.2f, 19.4f, 4.8f, 16.2f, 4.8f, 12.2f);
                path.lineTo(4.8f, 6f);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(8.7f, 11.9f);
                path.lineTo(11f, 14.2f);
                path.lineTo(15.4f, 9.5f);
                canvas.drawPath(path, paint);
                break;
            case BATTERY:
                rect.set(2.8f, 7.6f, 18.6f, 16.4f);
                canvas.drawRoundRect(rect, 2.6f, 2.6f, paint);
                canvas.drawLine(21.2f, 10.5f, 21.2f, 13.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                rect.set(5.8f, 10.2f, 9.4f, 13.8f);
                canvas.drawRoundRect(rect, 0.9f, 0.9f, paint);
                rect.set(10.6f, 10.2f, 14.2f, 13.8f);
                canvas.drawRoundRect(rect, 0.9f, 0.9f, paint);
                break;
            case TRASH:
                canvas.drawLine(4f, 7f, 20f, 7f, paint);
                path.moveTo(9.2f, 7f);
                path.lineTo(9.2f, 4.6f);
                path.lineTo(14.8f, 4.6f);
                path.lineTo(14.8f, 7f);
                canvas.drawPath(path, paint);
                path.moveTo(6.2f, 7.2f);
                path.lineTo(7.2f, 19.8f);
                path.lineTo(16.8f, 19.8f);
                path.lineTo(17.8f, 7.2f);
                canvas.drawPath(path, paint);
                canvas.drawLine(10f, 10.7f, 10.5f, 16.4f, paint);
                canvas.drawLine(14f, 10.7f, 13.5f, 16.4f, paint);
                break;
            case CHEVRON_LEFT:
                path.moveTo(14.6f, 5.8f);
                path.lineTo(8.4f, 12f);
                path.lineTo(14.6f, 18.2f);
                canvas.drawPath(path, paint);
                break;
            case CHEVRON_RIGHT:
                path.moveTo(9.4f, 5.8f);
                path.lineTo(15.6f, 12f);
                path.lineTo(9.4f, 18.2f);
                canvas.drawPath(path, paint);
                break;
            case CHECK:
                path.moveTo(4.8f, 12.4f);
                path.lineTo(9.8f, 17.5f);
                path.lineTo(19.4f, 6.8f);
                canvas.drawPath(path, paint);
                break;
            case WARN:
                path.moveTo(12f, 3.8f);
                path.lineTo(21.6f, 19.6f);
                path.lineTo(2.4f, 19.6f);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(12f, 9.3f, 12f, 14.2f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12f, 17f, 1.0f, paint);
                break;
            case CLOSE:
                canvas.drawLine(6f, 6f, 18f, 18f, paint);
                canvas.drawLine(18f, 6f, 6f, 18f, paint);
                break;
            case COPY:
                rect.set(8.8f, 8.8f, 19.6f, 19.6f);
                canvas.drawRoundRect(rect, 2.4f, 2.4f, paint);
                path.moveTo(15.2f, 6.2f);
                path.lineTo(15.2f, 4.4f);
                path.lineTo(4.4f, 4.4f);
                path.lineTo(4.4f, 15.2f);
                path.lineTo(6.2f, 15.2f);
                canvas.drawPath(path, paint);
                break;
            case FILE:
            case FILE_TEXT:
                path.moveTo(6.4f, 3.4f);
                path.lineTo(13.4f, 3.4f);
                path.lineTo(18.6f, 8.6f);
                path.lineTo(18.6f, 19.2f);
                path.quadTo(18.6f, 20.5f, 17.3f, 20.5f);
                path.lineTo(6.4f, 20.5f);
                path.quadTo(5.1f, 20.5f, 5.1f, 19.2f);
                path.lineTo(5.1f, 4.7f);
                path.quadTo(5.1f, 3.4f, 6.4f, 3.4f);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(13.4f, 3.4f);
                path.lineTo(13.4f, 8.6f);
                path.lineTo(18.6f, 8.6f);
                canvas.drawPath(path, paint);
                if (icon == FILE_TEXT) {
                    canvas.drawLine(8.2f, 12.6f, 15.4f, 12.6f, paint);
                    canvas.drawLine(8.2f, 15.8f, 15.4f, 15.8f, paint);
                }
                break;
            case MORE:
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12f, 5.5f, 1.5f, paint);
                canvas.drawCircle(12f, 12f, 1.5f, paint);
                canvas.drawCircle(12f, 18.5f, 1.5f, paint);
                break;
            case STORAGE:
                rect.set(4.8f, 4f, 19.2f, 8.2f);
                canvas.drawOval(rect, paint);
                path.moveTo(4.8f, 6.1f);
                path.lineTo(4.8f, 17.9f);
                path.quadTo(4.8f, 20f, 12f, 20f);
                path.quadTo(19.2f, 20f, 19.2f, 17.9f);
                path.lineTo(19.2f, 6.1f);
                canvas.drawPath(path, paint);
                rect.set(4.8f, 9.8f, 19.2f, 14.0f);
                canvas.drawArc(rect, 0f, 180f, false, paint);
                break;
            case DEVICE:
                rect.set(6.8f, 2.6f, 17.2f, 21.4f);
                canvas.drawRoundRect(rect, 2.6f, 2.6f, paint);
                canvas.drawLine(10.2f, 18.4f, 13.8f, 18.4f, paint);
                break;
            case INFO:
                canvas.drawCircle(12f, 12f, 8.6f, paint);
                canvas.drawLine(12f, 10.8f, 12f, 16.4f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12f, 7.7f, 1.05f, paint);
                break;
            case CLOCK:
                canvas.drawCircle(12f, 12f, 8.4f, paint);
                path.moveTo(12f, 7.2f);
                path.lineTo(12f, 12f);
                path.lineTo(15.5f, 14f);
                canvas.drawPath(path, paint);
                break;
            case PAPERCLIP:
                path.moveTo(16.8f, 7.2f);
                path.lineTo(9.1f, 14.9f);
                path.cubicTo(7.8f, 16.2f, 9.7f, 18.1f, 11f, 16.8f);
                path.lineTo(17.6f, 10.2f);
                path.cubicTo(19.5f, 8.3f, 16.8f, 5.6f, 14.9f, 7.5f);
                path.lineTo(7.7f, 14.7f);
                path.cubicTo(5.1f, 17.3f, 9.2f, 21.4f, 11.8f, 18.8f);
                path.lineTo(17.6f, 13f);
                canvas.drawPath(path, paint);
                break;
            case FOLDER_PLUS:
                path.moveTo(3.5f, 8.2f);
                path.quadTo(3.5f, 6.4f, 5.3f, 6.4f);
                path.lineTo(9.0f, 6.4f);
                path.lineTo(11.0f, 8.4f);
                path.lineTo(18.7f, 8.4f);
                path.quadTo(20.5f, 8.4f, 20.5f, 10.2f);
                path.lineTo(20.5f, 17.3f);
                path.quadTo(20.5f, 19.1f, 18.7f, 19.1f);
                path.lineTo(5.3f, 19.1f);
                path.quadTo(3.5f, 19.1f, 3.5f, 17.3f);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(12f, 11.8f, 12f, 16.4f, paint);
                canvas.drawLine(9.7f, 14.1f, 14.3f, 14.1f, paint);
                break;
            case SWAP:
                canvas.drawLine(4f, 8f, 19f, 8f, paint);
                path.moveTo(16f, 5f);
                path.lineTo(19f, 8f);
                path.lineTo(16f, 11f);
                canvas.drawPath(path, paint);
                canvas.drawLine(20f, 16f, 5f, 16f, paint);
                path.reset();
                path.moveTo(8f, 13f);
                path.lineTo(5f, 16f);
                path.lineTo(8f, 19f);
                canvas.drawPath(path, paint);
                break;
            case DELETE_FILE:
                canvas.drawLine(5f, 7f, 19f, 7f, paint);
                path.moveTo(9f, 7f);
                path.lineTo(9f, 4.6f);
                path.lineTo(15f, 4.6f);
                path.lineTo(15f, 7f);
                canvas.drawPath(path, paint);
                path.moveTo(6.6f, 7.2f);
                path.lineTo(7.6f, 19.8f);
                path.lineTo(16.4f, 19.8f);
                path.lineTo(17.4f, 7.2f);
                canvas.drawPath(path, paint);
                break;
            case SHARE:
                canvas.drawCircle(6.2f, 12f, 2.4f, paint);
                canvas.drawCircle(17.2f, 5.8f, 2.4f, paint);
                canvas.drawCircle(17.2f, 18.2f, 2.4f, paint);
                canvas.drawLine(8.4f, 10.9f, 15.0f, 6.9f, paint);
                canvas.drawLine(8.4f, 13.1f, 15.0f, 17.1f, paint);
                break;
            case BACKUP:
                rect.set(3.2f, 8.2f, 20.8f, 19.6f);
                canvas.drawRoundRect(rect, 2.4f, 2.4f, paint);
                rect.set(4.6f, 4f, 19.4f, 7.8f);
                canvas.drawRoundRect(rect, 1.8f, 1.8f, paint);
                canvas.drawLine(12f, 16.4f, 12f, 10.8f, paint);
                path.moveTo(9.4f, 13.2f);
                path.lineTo(12f, 10.6f);
                path.lineTo(14.6f, 13.2f);
                canvas.drawPath(path, paint);
                break;
            case LAN:
                rect.set(8.4f, 3.2f, 15.6f, 8.2f);
                canvas.drawRoundRect(rect, 1.8f, 1.8f, paint);
                canvas.drawCircle(5f, 18f, 2.0f, paint);
                canvas.drawCircle(12f, 18f, 2.0f, paint);
                canvas.drawCircle(19f, 18f, 2.0f, paint);
                path.moveTo(12f, 8.4f);
                path.lineTo(12f, 12.2f);
                path.moveTo(5.4f, 15.8f);
                path.lineTo(5.4f, 12.2f);
                path.lineTo(18.6f, 12.2f);
                path.lineTo(18.6f, 15.8f);
                canvas.drawPath(path, paint);
                break;
            case DIAG:
                rect.set(3.4f, 4.4f, 20.6f, 19.6f);
                canvas.drawRoundRect(rect, 3.2f, 3.2f, paint);
                path.moveTo(6.4f, 12.4f);
                path.lineTo(9.4f, 12.4f);
                path.lineTo(11f, 8.8f);
                path.lineTo(13.2f, 15.4f);
                path.lineTo(14.8f, 12.4f);
                path.lineTo(17.6f, 12.4f);
                canvas.drawPath(path, paint);
                break;
            case GLOBE:
                canvas.drawCircle(12f, 12f, 8.6f, paint);
                rect.set(7.6f, 3.4f, 16.4f, 20.6f);
                canvas.drawOval(rect, paint);
                canvas.drawLine(3.6f, 12f, 20.4f, 12f, paint);
                break;
            case STAR:
            case STAR_FILLED:
                path.moveTo(12f, 3.6f);
                path.lineTo(14.7f, 9.2f);
                path.lineTo(20.9f, 10.1f);
                path.lineTo(16.4f, 14.4f);
                path.lineTo(17.5f, 20.5f);
                path.lineTo(12f, 17.6f);
                path.lineTo(6.5f, 20.5f);
                path.lineTo(7.6f, 14.4f);
                path.lineTo(3.1f, 10.1f);
                path.lineTo(9.3f, 9.2f);
                path.close();
                if (icon == STAR_FILLED) paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, paint);
                break;
            case EDIT:
                path.moveTo(4.2f, 19.8f);
                path.lineTo(5.4f, 14.6f);
                path.lineTo(15.6f, 4.4f);
                path.lineTo(19.6f, 8.4f);
                path.lineTo(9.4f, 18.6f);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(13.4f, 6.6f, 17.4f, 10.6f, paint);
                canvas.drawLine(5.4f, 14.6f, 9.4f, 18.6f, paint);
                break;
            case IMPORT:
                canvas.drawLine(12f, 4.2f, 12f, 14.4f, paint);
                path.moveTo(8.2f, 10.6f);
                path.lineTo(12f, 14.6f);
                path.lineTo(15.8f, 10.6f);
                canvas.drawPath(path, paint);
                path.moveTo(4.6f, 15.6f);
                path.lineTo(4.6f, 19.4f);
                path.lineTo(19.4f, 19.4f);
                path.lineTo(19.4f, 15.6f);
                canvas.drawPath(path, paint);
                break;
            case EXPORT:
                canvas.drawLine(12f, 14.8f, 12f, 4.6f, paint);
                path.moveTo(8.2f, 8.4f);
                path.lineTo(12f, 4.4f);
                path.lineTo(15.8f, 8.4f);
                canvas.drawPath(path, paint);
                path.moveTo(4.6f, 15.6f);
                path.lineTo(4.6f, 19.4f);
                path.lineTo(19.4f, 19.4f);
                path.lineTo(19.4f, 15.6f);
                canvas.drawPath(path, paint);
                break;
            case BOLT:
                path.moveTo(13.2f, 2.8f);
                path.lineTo(5.4f, 13.4f);
                path.lineTo(11.2f, 13.4f);
                path.lineTo(10.2f, 21.2f);
                path.lineTo(18.6f, 10.2f);
                path.lineTo(12.6f, 10.2f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            case CAMERA:
                // 相机机身 + 顶部取景凸起 + 镜头
                rect.set(3.4f, 7.2f, 20.6f, 19.2f);
                canvas.drawRoundRect(rect, 3.2f, 3.2f, paint);
                path.moveTo(8.2f, 7.2f);
                path.lineTo(9.6f, 4.8f);
                path.lineTo(14.4f, 4.8f);
                path.lineTo(15.8f, 7.2f);
                canvas.drawPath(path, paint);
                canvas.drawCircle(12f, 13.2f, 3.5f, paint);
                canvas.drawCircle(17.2f, 10.1f, 0.7f, paint);
                break;
            default:
                canvas.drawCircle(12f, 12f, 8f, paint);
                break;
        }
        canvas.restore();
    }
}
