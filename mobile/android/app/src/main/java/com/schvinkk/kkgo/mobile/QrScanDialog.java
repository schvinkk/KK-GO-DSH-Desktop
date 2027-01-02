package com.schvinkk.kkgo.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Camera;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 相机扫一扫：使用 ZXing core 离线解码 QR 二维码，用于快速填入电脑端 / DSH 插件显示的手机连接地址。
 * 不依赖 Google Play 服务，也不请求网络。
 *
 * 2.13.0 修复与增强：
 * - 切后台/锁屏/弹权限对话框时只暂停相机会话，回到前台自动重新打开预览（旧版释放后永久黑屏）；
 * - 横竖屏切换跟随设备方向实时纠正预览方向；
 * - 支持手电筒、周期性自动对焦、中心区域裁剪 + 双二值化器回退，提高拍屏幕/暗光时的识别率；
 * - 「从相册选二维码」由宿主 Activity 解码，相机不可用或被拒绝权限时也能完成连接。
 */
final class QrScanDialog {

    interface Listener {
        void onDecoded(String text);
        void onError(String message);
        void onPickImage();
    }

    private QrScanDialog() {
    }

    static void open(final Activity activity, final Listener listener) {
        if (activity == null || activity.isFinishing()) return;
        try {
            new Session(activity, listener).show();
        } catch (Throwable t) {
            if (listener != null) listener.onError("无法启动扫码：" + t.getClass().getSimpleName());
        }
    }

    private static final class Session implements SurfaceHolder.Callback {
        private final Activity activity;
        private final Listener listener;
        private final Dialog dialog;
        private final SurfaceView surface;
        private final HandlerThread cameraThread;
        private final Handler cameraHandler;
        private final MultiFormatReader reader = new MultiFormatReader();
        private final Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        private final TextView torchBtn;

        private volatile Camera camera;
        private volatile Camera.Size previewSize;
        private volatile boolean surfaceReady;
        private volatile boolean closed;
        private volatile boolean decoding;
        private volatile boolean torchOn;
        private boolean flashSupported;
        private long lastDecodeAt;
        private Camera.CameraInfo cameraInfo;
        private int cameraId = 0;
        private int requestedDisplayOrientation = -1;
        private OrientationEventListener orientationListener;
        private final Runnable autoFocusTask = new Runnable() {
            @Override
            public void run() {
                if (closed || !surfaceReady) return;
                final Camera c = camera;
                if (c == null) return;
                try {
                    Camera.Parameters p = c.getParameters();
                    String mode = p.getFocusMode();
                    if (Camera.Parameters.FOCUS_MODE_AUTO.equals(mode)) {
                        c.autoFocus((success, cam) -> scheduleAutoFocus(2400));
                    } else if (Camera.Parameters.FOCUS_MODE_MACRO.equals(mode)
                            || Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO.equals(mode)) {
                        c.autoFocus((success, cam) -> scheduleAutoFocus(2400));
                    } else {
                        scheduleAutoFocus(3000);
                    }
                } catch (Throwable ignored) {
                    scheduleAutoFocus(3000);
                }
            }
        };

        Session(Activity activity, Listener listener) {
            this.activity = activity;
            this.listener = listener;
            this.dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);

            List<BarcodeFormat> formats = new ArrayList<>();
            formats.add(BarcodeFormat.QR_CODE);
            hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");

            cameraThread = new HandlerThread("kkgo-qr-camera");
            cameraThread.start();
            cameraHandler = new Handler(cameraThread.getLooper());

            FrameLayout root = new FrameLayout(activity);
            root.setBackgroundColor(Color.BLACK);

            surface = new SurfaceView(activity);
            surface.getHolder().addCallback(this);
            root.addView(surface, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            ScanOverlay overlay = new ScanOverlay(activity);
            root.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // 顶部栏：标题 + 手电筒 + 关闭
            final LinearLayout topBar = new LinearLayout(activity);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(16), dp(30), dp(12), dp(8));
            TextView title = new TextView(activity);
            title.setText("扫一扫连接地址");
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            title.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
            topBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            torchBtn = new TextView(activity);
            torchBtn.setText("手电筒");
            torchBtn.setTextColor(Color.WHITE);
            torchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            torchBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            torchBtn.setGravity(Gravity.CENTER);
            torchBtn.setPadding(dp(11), dp(6), dp(11), dp(6));
            torchBtn.setBackground(KkUi.round(activity, 0x66000000, 99));
            torchBtn.setVisibility(View.GONE);
            torchBtn.setOnClickListener(v -> toggleTorch());
            LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tblp.rightMargin = dp(7);
            topBar.addView(torchBtn, tblp);

            TextView close = new TextView(activity);
            close.setText("关闭");
            close.setTextColor(Color.WHITE);
            close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            close.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            close.setGravity(Gravity.CENTER);
            close.setPadding(dp(13), dp(6), dp(13), dp(6));
            close.setBackground(KkUi.round(activity, 0x66000000, 99));
            close.setOnClickListener(v -> dismiss());
            topBar.addView(close, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(topBar, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

            // 底部：提示 + 相册选图（相机不可用/权限被拒时仍可扫码）
            LinearLayout bottomBox = new LinearLayout(activity);
            bottomBox.setOrientation(LinearLayout.VERTICAL);
            bottomBox.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView hint = new TextView(activity);
            hint.setText("将电脑端 DSH「手机连接」插件或 KK Go 电脑版显示的二维码放入取景框内");
            hint.setTextColor(0xFFF2F6FC);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            hint.setLineSpacing(dp(2), 1.08f);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(12), dp(8), dp(12), dp(8));
            hint.setBackground(KkUi.round(activity, 0x99000000, 12));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.leftMargin = dp(22);
            hlp.rightMargin = dp(22);
            bottomBox.addView(hint, hlp);

            TextView galleryBtn = new TextView(activity);
            galleryBtn.setText("从相册选二维码");
            galleryBtn.setTextColor(0xFFEAF3FF);
            galleryBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            galleryBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            galleryBtn.setGravity(Gravity.CENTER);
            galleryBtn.setPadding(dp(16), dp(8), dp(16), dp(8));
            galleryBtn.setBackground(KkUi.round(activity, 0xB3000000, 99));
            galleryBtn.setOnClickListener(v -> {
                dismiss();
                if (listener != null) listener.onPickImage();
            });
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.topMargin = dp(9);
            bottomBox.addView(galleryBtn, glp);

            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            blp.bottomMargin = dp(24);
            root.addView(bottomBox, blp);

            root.setOnApplyWindowInsetsListener((v, insets) -> {
                try {
                    topBar.setPadding(dp(16), dp(10) + insets.getSystemWindowInsetTop(), dp(12), dp(8));
                } catch (Throwable ignored) {
                }
                return insets;
            });

            dialog.setContentView(root);
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnDismissListener(d -> shutdown());
            Window w = dialog.getWindow();
            if (w != null) {
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.BLACK);
            }

            orientationListener = new OrientationEventListener(activity) {
                @Override
                public void onOrientationChanged(int orientation) {
                    if (orientation == ORIENTATION_UNKNOWN || closed || cameraInfo == null) return;
                    final int degrees = ((orientation + 45) / 90 * 90) % 360;
                    try {
                        cameraHandler.post(() -> applyDisplayOrientation(degrees));
                    } catch (Throwable ignored) {
                    }
                }
            };
        }

        void show() {
            dialog.show();
            try {
                surface.requestApplyInsets();
            } catch (Throwable ignored) {
            }
            try {
                if (orientationListener != null && orientationListener.canDetectOrientation()) {
                    orientationListener.enable();
                }
            } catch (Throwable ignored) {
            }
        }

        private int dp(float v) {
            return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                    activity.getResources().getDisplayMetrics()));
        }

        private void dismiss() {
            try {
                if (dialog.isShowing()) dialog.dismiss();
            } catch (Exception ignored) {
            }
        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            if (closed) return;
            surfaceReady = true;
            scheduleStartCamera(holder);
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            if (closed || !surfaceReady) return;
            try {
                cameraHandler.post(() -> applyDisplayOrientation(currentDeviceDegrees()));
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            // 只暂停预览，不关闭整个扫码会话：切后台/锁屏/系统权限弹窗返回后还能继续扫
            surfaceReady = false;
            try {
                cameraHandler.post(() -> {
                    if (!closed) stopCameraLocked();
                });
            } catch (Throwable ignored) {
                stopCameraDirect();
            }
        }

        private void scheduleStartCamera(final SurfaceHolder holder) {
            try {
                cameraHandler.post(() -> startCamera(holder));
            } catch (Throwable ignored) {
            }
        }

        private void startCamera(SurfaceHolder holder) {
            if (closed || !surfaceReady || camera != null) return;
            try {
                if (Camera.getNumberOfCameras() <= 0) {
                    fail("这台设备没有可用的摄像头，可点下方「从相册选二维码」");
                    return;
                }
                cameraId = 0;
                Camera.CameraInfo info = new Camera.CameraInfo();
                boolean foundBack = false;
                for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                    Camera.getCameraInfo(i, info);
                    if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                        cameraId = i;
                        foundBack = true;
                        break;
                    }
                }
                Camera.getCameraInfo(cameraId, info);
                cameraInfo = info;
                Camera c = Camera.open(cameraId);
                if (c == null) {
                    fail("相机被占用，请关闭其他使用相机的应用后重试");
                    return;
                }
                camera = c;
                Camera.Parameters params = c.getParameters();
                Camera.Size best = choosePreviewSize(params.getSupportedPreviewSizes(),
                        surface.getWidth(), surface.getHeight());
                if (best != null) {
                    previewSize = best;
                    params.setPreviewSize(best.width, best.height);
                }
                List<String> focusModes = params.getSupportedFocusModes();
                if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
                List<String> flashModes = params.getSupportedFlashModes();
                flashSupported = flashModes != null && flashModes.contains(Camera.Parameters.FLASH_MODE_TORCH);
                if (flashSupported) {
                    params.setFlashMode(torchOn ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
                }
                try {
                    c.setParameters(params);
                } catch (RuntimeException ignored) {
                }
                requestedDisplayOrientation = calcDisplayOrientation(info, cameraId, currentDeviceDegrees());
                try {
                    c.setDisplayOrientation(requestedDisplayOrientation);
                } catch (Throwable ignored) {
                }
                c.setPreviewDisplay(holder);
                c.setPreviewCallback((data, cam) -> onPreviewFrame(data, cam));
                c.startPreview();
                updateTorchButton();
                scheduleAutoFocus(900);
            } catch (Throwable t) {
                stopCameraLocked();
                fail("无法打开相机：" + t.getClass().getSimpleName()
                        + (TextUtils.isEmpty(t.getMessage()) ? "" : "（" + t.getMessage() + "）")
                        + "；可点下方「从相册选二维码」");
            }
        }

        private void scheduleAutoFocus(long delayMs) {
            if (closed || !surfaceReady) return;
            try {
                cameraHandler.removeCallbacks(autoFocusTask);
                cameraHandler.postDelayed(autoFocusTask, delayMs);
            } catch (Throwable ignored) {
            }
        }

        private int currentDeviceDegrees() {
            int rotation = Surface.ROTATION_0;
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    DisplayManager dm = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
                    if (dm != null) {
                        android.view.Display d = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
                        if (d != null) rotation = d.getRotation();
                    }
                } else {
                    rotation = activity.getWindowManager().getDefaultDisplay().getRotation();
                }
            } catch (Throwable ignored) {
                try {
                    rotation = activity.getWindowManager().getDefaultDisplay().getRotation();
                } catch (Throwable ignored2) {
                }
            }
            switch (rotation) {
                case Surface.ROTATION_90:
                    return 90;
                case Surface.ROTATION_180:
                    return 180;
                case Surface.ROTATION_270:
                    return 270;
                default:
                    return 0;
            }
        }

        private int calcDisplayOrientation(Camera.CameraInfo info, int cameraId, int degrees) {
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                return (360 - ((info.orientation + degrees) % 360)) % 360;
            }
            return (info.orientation - degrees + 360) % 360;
        }

        private void applyDisplayOrientation(int deviceDegrees) {
            if (closed || camera == null || cameraInfo == null) return;
            try {
                int orientation = calcDisplayOrientation(cameraInfo, cameraId, deviceDegrees);
                if (orientation == requestedDisplayOrientation) return;
                requestedDisplayOrientation = orientation;
                camera.setDisplayOrientation(orientation);
            } catch (Throwable ignored) {
            }
        }

        private Camera.Size choosePreviewSize(List<Camera.Size> sizes, int viewW, int viewH) {
            if (sizes == null || sizes.isEmpty()) return null;
            double targetRatio = 4.0 / 3.0;
            if (viewW > 0 && viewH > 0) {
                double surfaceRatio = (double) Math.max(viewW, viewH) / Math.max(1, Math.min(viewW, viewH));
                if (surfaceRatio > 1.55) targetRatio = 16.0 / 9.0;
            }
            Camera.Size best = null;
            long bestScore = Long.MAX_VALUE;
            for (Camera.Size s : sizes) {
                if (s.width > 1920 || s.height > 1080) continue;
                double ratio = (double) Math.max(s.width, s.height) / Math.max(1, Math.min(s.width, s.height));
                long score = Math.round(Math.abs(ratio - targetRatio) * 2000)
                        + Math.abs(s.width * s.height - 1280 * 720) / 2000L;
                if (score < bestScore) {
                    bestScore = score;
                    best = s;
                }
            }
            if (best == null) best = sizes.get(0);
            return best;
        }

        private void onPreviewFrame(byte[] data, Camera cam) {
            if (closed || !surfaceReady || data == null || cam == null) return;
            if (decoding) return;
            long now = System.currentTimeMillis();
            if (now - lastDecodeAt < 160) return;
            lastDecodeAt = now;
            decoding = true;
            try {
                Camera.Size size = previewSize;
                if (size == null) {
                    Camera.Parameters p = cam.getParameters();
                    size = p.getPreviewSize();
                    previewSize = size;
                }
                if (size == null || size.width <= 0 || size.height <= 0) return;
                int w = size.width;
                int h = size.height;
                if (data.length < w * h) return;
                // 相机缓冲可能是旋转后的横向画面：同时尝试 0° 与 90°，并先解全幅再解中心裁剪区域
                String decoded = tryDecodeRobust(data, w, h);
                if (decoded == null) {
                    byte[] rotated = rotateYuv90(data, w, h);
                    if (rotated != null) decoded = tryDecodeRobust(rotated, h, w);
                }
                if (decoded != null) {
                    final String text = decoded;
                    activity.runOnUiThread(() -> {
                        if (closed) return;
                        dismiss();
                        if (listener != null) listener.onDecoded(text);
                    });
                }
            } catch (Throwable ignored) {
            } finally {
                decoding = false;
            }
        }

        /** 全幅 + 中心裁剪（取景框区域约 68%）多重尝试，屏幕反光/二维码偏小时更容易识别。 */
        private String tryDecodeRobust(byte[] data, int w, int h) {
            String s = tryDecode(data, w, h, 0, 0, w, h, true);
            if (s != null) return s;
            int cw = Math.max(64, Math.round(w * 0.72f));
            int ch = Math.max(64, Math.round(h * 0.72f));
            cw = Math.min(cw, w);
            ch = Math.min(ch, h);
            int left = (w - cw) / 2;
            int top = (h - ch) / 2;
            s = tryDecode(data, w, h, left, top, cw, ch, true);
            if (s != null) return s;
            s = tryDecode(data, w, h, 0, 0, w, h, false);
            if (s != null) return s;
            return tryDecode(data, w, h, left, top, cw, ch, false);
        }

        private String tryDecode(byte[] data, int frameW, int frameH, int left, int top, int w, int h, boolean hybrid) {
            try {
                PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                        data, frameW, frameH, left, top, w, h, false);
                BinaryBitmap bitmap = new BinaryBitmap(hybrid
                        ? new HybridBinarizer(source) : new GlobalHistogramBinarizer(source));
                synchronized (reader) {
                    Result result = reader.decode(bitmap, hints);
                    if (result != null && !TextUtils.isEmpty(result.getText())) return result.getText();
                }
            } catch (NotFoundException ignored) {
            } catch (Throwable ignored) {
            }
            return null;
        }

        /** 将 NV21 亮度分量顺时针旋转 90°（只保留 Y 平面即可用于二维码解码）。 */
        private static byte[] rotateYuv90(byte[] src, int w, int h) {
            try {
                byte[] out = new byte[w * h];
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    int dstCol = h - 1 - y;
                    for (int x = 0; x < w; x++) {
                        out[x * h + dstCol] = src[row + x];
                    }
                }
                return out;
            } catch (Throwable t) {
                return null;
            }
        }

        private void toggleTorch() {
            if (closed) return;
            try {
                cameraHandler.post(() -> {
                    final Camera c = camera;
                    if (c == null || closed) return;
                    try {
                        Camera.Parameters p = c.getParameters();
                        List<String> modes = p.getSupportedFlashModes();
                        if (modes == null || !modes.contains(Camera.Parameters.FLASH_MODE_TORCH)) {
                            toastOnUi("这台设备不支持手电筒");
                            return;
                        }
                        torchOn = !torchOn;
                        p.setFlashMode(torchOn ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
                        c.setParameters(p);
                        updateTorchButton();
                    } catch (Throwable t) {
                        torchOn = false;
                        updateTorchButton();
                        toastOnUi("切换手电筒失败");
                    }
                });
            } catch (Throwable ignored) {
            }
        }

        private void toastOnUi(final String msg) {
            activity.runOnUiThread(() -> {
                try {
                    android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            });
        }

        private void updateTorchButton() {
            if (torchBtn == null) return;
            activity.runOnUiThread(() -> {
                try {
                    if (closed) return;
                    torchBtn.setVisibility(flashSupported ? View.VISIBLE : View.GONE);
                    torchBtn.setText(torchOn ? "关手电" : "手电筒");
                    torchBtn.setBackground(KkUi.round(activity, torchOn ? 0xCC3482FF : 0x66000000, 99));
                } catch (Throwable ignored) {
                }
            });
        }

        private void fail(String message) {
            activity.runOnUiThread(() -> {
                if (closed) return;
                dismiss();
                if (listener != null) listener.onError(message);
            });
        }

        /** 只释放相机预览，保留扫码会话（surfaceDestroyed 使用）。必须在相机线程调用。 */
        private void stopCameraLocked() {
            try {
                cameraHandler.removeCallbacks(autoFocusTask);
            } catch (Throwable ignored) {
            }
            Camera c = camera;
            camera = null;
            if (c != null) {
                try {
                    c.setPreviewCallback(null);
                } catch (Throwable ignored) {
                }
                try {
                    c.stopPreview();
                } catch (Throwable ignored) {
                }
                try {
                    c.release();
                } catch (Throwable ignored) {
                }
            }
            if (torchOn) {
                torchOn = false;
                updateTorchButton();
            }
        }

        /** 相机线程不可用时的兜底直接释放。 */
        private void stopCameraDirect() {
            Camera c = camera;
            camera = null;
            if (c != null) {
                try {
                    c.setPreviewCallback(null);
                } catch (Throwable ignored) {
                }
                try {
                    c.stopPreview();
                } catch (Throwable ignored) {
                }
                try {
                    c.release();
                } catch (Throwable ignored) {
                }
            }
        }

        /** 对话框真正关闭（返回键/关闭按钮/识别成功）时才退出相机线程。 */
        private void shutdown() {
            if (closed) return;
            closed = true;
            surfaceReady = false;
            try {
                if (orientationListener != null) orientationListener.disable();
            } catch (Throwable ignored) {
            }
            try {
                cameraHandler.post(() -> {
                    stopCameraLocked();
                    try {
                        cameraThread.quitSafely();
                    } catch (Throwable ignored) {
                    }
                });
            } catch (Throwable ignored) {
                stopCameraDirect();
                try {
                    cameraThread.quitSafely();
                } catch (Throwable ignored2) {
                }
            }
        }
    }

    /** 取景框遮罩：四角压暗 + 圆角框 + 蓝色角标 + 上下扫描线。 */
    private static final class ScanOverlay extends View {
        private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF hole = new RectF();
        private float progress = 0f;
        private android.animation.ValueAnimator animator;

        ScanOverlay(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            dimPaint.setColor(0x99000000);
            dimPaint.setStyle(Paint.Style.FILL);
            framePaint.setColor(0x99FFFFFF);
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setStrokeWidth(dp(context, 1.2f));
            cornerPaint.setColor(0xFF4C9AFF);
            cornerPaint.setStyle(Paint.Style.STROKE);
            cornerPaint.setStrokeWidth(dp(context, 3.4f));
            cornerPaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setColor(0xFF6EB4FF);
            linePaint.setStrokeWidth(dp(context, 1.6f));
            setWillNotDraw(false);
        }

        private static float dp(Context c, float v) {
            return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(1900);
            animator.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            animator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float box = Math.min(w, h) * 0.68f;
            float left = (w - box) / 2f;
            float top = Math.max(dp(getContext(), 84), (h - box) / 2f - dp(getContext(), 34));
            if (top + box > h - dp(getContext(), 96)) top = Math.max(dp(getContext(), 84), h - dp(getContext(), 96) - box);
            hole.set(left, top, left + box, top + box);
            float radius = dp(getContext(), 18);

            // 四块遮罩围出中间透明取景框（不依赖离屏图层清除混合）
            canvas.drawRect(0, 0, w, hole.top, dimPaint);
            canvas.drawRect(0, hole.bottom, w, h, dimPaint);
            canvas.drawRect(0, hole.top, hole.left, hole.bottom, dimPaint);
            canvas.drawRect(hole.right, hole.top, w, hole.bottom, dimPaint);

            canvas.drawRoundRect(hole, radius, radius, framePaint);

            // 四角高亮角标
            float len = dp(getContext(), 22);
            float inset = dp(getContext(), 1f);
            float l = hole.left + inset, t = hole.top + inset, r = hole.right - inset, b = hole.bottom - inset;
            // 左上
            canvas.drawLine(l, t + len, l, t + radius * 0.7f, cornerPaint);
            canvas.drawLine(l, t + len, l + radius * 0.25f, t + len, cornerPaint);
            drawArcCorner(canvas, l + radius, t + radius, radius, 180, 270);
            // 右上
            canvas.drawLine(r, t + len, r, t + radius * 0.7f, cornerPaint);
            canvas.drawLine(r, t + len, r - radius * 0.25f, t + len, cornerPaint);
            drawArcCorner(canvas, r - radius, t + radius, radius, 270, 360);
            // 左下
            canvas.drawLine(l, b - len, l, b - radius * 0.7f, cornerPaint);
            canvas.drawLine(l, b - len, l + radius * 0.25f, b - len, cornerPaint);
            drawArcCorner(canvas, l + radius, b - radius, radius, 90, 180);
            // 右下
            canvas.drawLine(r, b - len, r, b - radius * 0.7f, cornerPaint);
            canvas.drawLine(r, b - len, r - radius * 0.25f, b - len, cornerPaint);
            drawArcCorner(canvas, r - radius, b - radius, radius, 0, 90);

            // 扫描线
            float lineY = hole.top + dp(getContext(), 12) + (hole.height() - dp(getContext(), 24)) * progress;
            float pad = dp(getContext(), 14);
            canvas.drawLine(hole.left + pad, lineY, hole.right - pad, lineY, linePaint);
        }

        private void drawArcCorner(Canvas canvas, float cx, float cy, float radius, float start, float sweep) {
            // 只描边外圆弧，让圆角与角标自然衔接
            RectF oval = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.drawArc(oval, start, sweep, false, cornerPaint);
        }
    }
}
